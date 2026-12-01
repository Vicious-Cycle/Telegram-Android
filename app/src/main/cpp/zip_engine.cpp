#include "zip_engine.h"
#include "miniz.h"

#include <algorithm>
#include <cctype>
#include <cstring>
#include <filesystem>
#include <fstream>
#include <sstream>
#include <vector>

namespace fs = std::filesystem;

namespace pyxelor {

namespace {

constexpr uint64_t MAX_TOTAL_UNCOMPRESSED_BYTES = 150ULL * 1024ULL * 1024ULL;
constexpr uint64_t MAX_SINGLE_FILE_BYTES = 25ULL * 1024ULL * 1024ULL;
constexpr mz_uint MAX_FILE_COUNT = 5000;

std::string json_escape(const std::string& s) {
    std::string out;
    out.reserve(s.size() + 8);
    for (char c : s) {
        switch (c) {
            case '"': out += "\\\""; break;
            case '\\': out += "\\\\"; break;
            case '\n': out += "\\n"; break;
            case '\r': out += "\\r"; break;
            case '\t': out += "\\t"; break;
            default: out += c; break;
        }
    }
    return out;
}

std::string make_error_json(const std::string& message) {
    return std::string("{\"ok\":false,\"error\":\"") + json_escape(message) + "\"}";
}

bool is_safe_relative_path(const std::string& raw, std::string& normalized_out) {
    if (raw.empty()) return false;
    std::string p = raw;
    std::replace(p.begin(), p.end(), '\\', '/');
    if (p.front() == '/') return false;

    std::vector<std::string> parts;
    std::stringstream ss(p);
    std::string seg;
    while (std::getline(ss, seg, '/')) {
        if (seg.empty() || seg == ".") continue;
        if (seg == "..") return false;
        parts.push_back(seg);
    }
    if (parts.empty()) return false;

    std::string joined;
    for (size_t i = 0; i < parts.size(); ++i) {
        if (i > 0) joined += '/';
        joined += parts[i];
    }
    normalized_out = joined;
    return true;
}

bool should_ignore_path(const std::string& rel_path) {
    static const char* kIgnoredPrefixes[] = {
        ".git/", "__MACOSX/", "node_modules/", ".gradle/", "build/", ".cxx/"
    };
    for (const char* prefix : kIgnoredPrefixes) {
        if (rel_path.rfind(prefix, 0) == 0) return true;
        if (rel_path.find(std::string("/") + prefix) != std::string::npos) return true;
    }
    if (rel_path == ".DS_Store" || rel_path.rfind("/.DS_Store") != std::string::npos) {
        return true;
    }
    return false;
}

bool is_sensitive_filename(const std::string& rel_path) {
    std::string lower = rel_path;
    std::transform(lower.begin(), lower.end(), lower.begin(),
                   [](unsigned char c) { return static_cast<char>(std::tolower(c)); });

    if (lower == ".env" || lower.rfind("/.env") != std::string::npos) return true;
    if (lower == "id_rsa" || lower == "id_ed25519" ||
        lower.rfind("/id_rsa") != std::string::npos ||
        lower.rfind("/id_ed25519") != std::string::npos) return true;
    if (lower.size() >= 4 && lower.compare(lower.size() - 4, 4, ".jks") == 0) return true;
    if (lower.size() >= 9 && lower.compare(lower.size() - 9, 9, ".keystore") == 0) return true;
    if (lower.size() >= 4 && lower.compare(lower.size() - 4, 4, ".pem") == 0) return true;
    if (lower.size() >= 4 && lower.compare(lower.size() - 4, 4, ".p12") == 0) return true;
    return false;
}

bool contains_secret_pattern(const void* data, size_t size) {
    if (size == 0 || size > 1024 * 1024) return false;
    std::string text(static_cast<const char*>(data), size);
    return text.find("-----BEGIN PRIVATE KEY-----") != std::string::npos ||
           text.find("-----BEGIN RSA PRIVATE KEY-----") != std::string::npos ||
           text.find("-----BEGIN OPENSSH PRIVATE KEY-----") != std::string::npos ||
           text.find("ghp_") != std::string::npos ||
           text.find("github_pat_") != std::string::npos ||
           text.find("AKIA") != std::string::npos ||
           text.find("sk_live_") != std::string::npos ||
           text.find("AIza") != std::string::npos;
}

bool is_symlink_entry(const mz_zip_archive_file_stat& stat) {
    mz_uint32 unix_mode = (stat.m_external_attr >> 16) & 0xF000;
    return unix_mode == 0120000;
}

} // namespace

std::string extract_and_inspect_zip(
    const std::string& zip_path,
    const std::string& dest_dir,
    bool strip_single_root
) {
    mz_zip_archive zip{};
    if (!mz_zip_reader_init_file(&zip, zip_path.c_str(), 0)) {
        return make_error_json("Failed to open zip archive.");
    }

    struct ZipGuard {
        mz_zip_archive* z;
        ~ZipGuard() { mz_zip_reader_end(z); }
    } guard{&zip};

    mz_uint num_entries = mz_zip_reader_get_num_files(&zip);
    if (num_entries > MAX_FILE_COUNT) {
        return make_error_json("Zip exceeds maximum allowed file count.");
    }

    std::string common_root;
    bool can_strip_root = strip_single_root;
    if (can_strip_root) {
        for (mz_uint i = 0; i < num_entries; ++i) {
            mz_zip_archive_file_stat st{};
            if (!mz_zip_reader_file_stat(&zip, i, &st)) continue;
            std::string norm;
            if (!is_safe_relative_path(st.m_filename, norm)) continue;
            if (should_ignore_path(norm)) continue;

            auto slash = norm.find('/');
            if (slash == std::string::npos) {
                can_strip_root = false;
                break;
            }
            std::string first = norm.substr(0, slash);
            if (common_root.empty()) {
                common_root = first;
            } else if (common_root != first) {
                can_strip_root = false;
                break;
            }
        }
        if (common_root.empty()) can_strip_root = false;
    }

    std::error_code ec;
    fs::create_directories(dest_dir, ec);
    if (ec) {
        return make_error_json("Failed to prepare extraction directory.");
    }
    fs::path canonical_dest = fs::weakly_canonical(dest_dir, ec);
    std::string dest_prefix = canonical_dest.string();
    if (!dest_prefix.empty() && dest_prefix.back() != '/') {
        dest_prefix += '/';
    }

    uint64_t total_bytes = 0;
    std::vector<std::string> extracted_files;
    std::vector<std::string> ignored_files;
    std::vector<std::string> secret_warnings;

    for (mz_uint i = 0; i < num_entries; ++i) {
        mz_zip_archive_file_stat st{};
        if (!mz_zip_reader_file_stat(&zip, i, &st)) {
            return make_error_json("Corrupted zip entry metadata.");
        }

        if (mz_zip_reader_is_file_a_directory(&zip, i)) continue;
        if (is_symlink_entry(st)) {
            return make_error_json("Blocked suspicious symlink entry in zip.");
        }

        std::string rel;
        if (!is_safe_relative_path(st.m_filename, rel)) {
            return make_error_json("Blocked unsafe path traversal (Zip Slip) entry.");
        }

        if (can_strip_root && rel.rfind(common_root + "/", 0) == 0) {
            rel = rel.substr(common_root.size() + 1);
            if (rel.empty()) continue;
        }

        if (should_ignore_path(rel)) {
            ignored_files.push_back(rel);
            continue;
        }

        if (st.m_uncomp_size > MAX_SINGLE_FILE_BYTES) {
            return make_error_json("Single file in zip exceeds 25 MB limit.");
        }
        total_bytes += st.m_uncomp_size;
        if (total_bytes > MAX_TOTAL_UNCOMPRESSED_BYTES) {
            return make_error_json("Zip exceeds 150 MB uncompressed limit (Zip Bomb protection).");
        }

        fs::path out_path = fs::weakly_canonical(canonical_dest / rel, ec);
        std::string out_str = out_path.string();
        if (out_str.rfind(dest_prefix, 0) != 0) {
            return make_error_json("Blocked out-of-bounds extraction path.");
        }

        size_t extracted_size = 0;
        void* buf = mz_zip_reader_extract_to_heap(&zip, i, &extracted_size, 0);
        if (!buf) {
            return make_error_json("Failed to extract entry: " + rel);
        }

        if (is_sensitive_filename(rel) || contains_secret_pattern(buf, extracted_size)) {
            secret_warnings.push_back(rel);
        }

        fs::create_directories(out_path.parent_path(), ec);
        std::ofstream ofs(out_path, std::ios::binary | std::ios::trunc);
        if (!ofs) {
            mz_free(buf);
            return make_error_json("Failed to write extracted file: " + rel);
        }
        if (extracted_size > 0) {
            ofs.write(static_cast<const char*>(buf), static_cast<std::streamsize>(extracted_size));
        }
        ofs.close();

        if (extracted_size > 0) {
            volatile unsigned char* p = static_cast<volatile unsigned char*>(buf);
            for (size_t k = 0; k < extracted_size; ++k) p[k] = 0;
        }
        mz_free(buf);

        extracted_files.push_back(rel);
    }

    std::ostringstream json;
    json << "{\"ok\":true,\"strippedRoot\":" << (can_strip_root ? "true" : "false")
         << ",\"totalBytes\":" << total_bytes
         << ",\"files\":[";
    for (size_t i = 0; i < extracted_files.size(); ++i) {
        if (i > 0) json << ',';
        json << '"' << json_escape(extracted_files[i]) << '"';
    }
    json << "],\"ignoredCount\":" << ignored_files.size() << ",\"secretWarnings\":[";
    for (size_t i = 0; i < secret_warnings.size(); ++i) {
        if (i > 0) json << ',';
        json << '"' << json_escape(secret_warnings[i]) << '"';
    }
    json << "]}";
    return json.str();
}

} // namespace pyxelor
