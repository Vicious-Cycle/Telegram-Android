#pragma once
#include <string>

namespace pyxelor {

std::string extract_and_inspect_zip(
    const std::string& zip_path,
    const std::string& dest_dir,
    bool strip_single_root
);

} // namespace pyxelor
