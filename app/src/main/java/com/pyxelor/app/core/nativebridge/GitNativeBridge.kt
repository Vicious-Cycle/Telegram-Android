package com.pyxelor.app.core.nativebridge

import androidx.compose.runtime.Immutable
import org.json.JSONObject

@Immutable
data class ZipExtractionReport(
    val ok: Boolean,
    val error: String? = null,
    val strippedRoot: Boolean = false,
    val totalBytes: Long = 0L,
    val files: List<String> = emptyList(),
    val ignoredCount: Int = 0,
    val secretWarnings: List<String> = emptyList()
)

object GitNativeBridge {
    private val nativeAvailable: Boolean = runCatching {
        System.loadLibrary("pyxelor_native")
        true
    }.getOrDefault(false)

    external fun getEngineVersion(): String

    private external fun extractAndInspectZipBytes(
        zipPath: String,
        destDir: String,
        stripSingleRoot: Boolean
    ): ByteArray?

    fun safeEngineVersion(): String =
        if (nativeAvailable) runCatching { getEngineVersion() }.getOrDefault("Pyxelor Native Engine")
        else "Pyxelor Native Engine (unavailable)"

    fun extractZipSafely(
        zipPath: String,
        destDir: String,
        stripSingleRoot: Boolean = true
    ): ZipExtractionReport {
        if (!nativeAvailable) {
            return ZipExtractionReport(ok = false, error = "Native zip library failed to load on this device.")
        }
        return runCatching {
            val bytes = extractAndInspectZipBytes(zipPath, destDir, stripSingleRoot)
                ?: return ZipExtractionReport(ok = false, error = "Native zip engine returned empty result.")
            val raw = bytes.toString(Charsets.UTF_8)
            val json = JSONObject(raw)
            if (!json.optBoolean("ok", false)) {
                return ZipExtractionReport(
                    ok = false,
                    error = json.optString("error", "Unknown native zip error")
                )
            }
            val filesArr = json.optJSONArray("files")
            val files = buildList {
                if (filesArr != null) {
                    for (i in 0 until filesArr.length()) add(filesArr.getString(i))
                }
            }
            val secretsArr = json.optJSONArray("secretWarnings")
            val secrets = buildList {
                if (secretsArr != null) {
                    for (i in 0 until secretsArr.length()) add(secretsArr.getString(i))
                }
            }
            ZipExtractionReport(
                ok = true,
                strippedRoot = json.optBoolean("strippedRoot", false),
                totalBytes = json.optLong("totalBytes", 0L),
                files = files,
                ignoredCount = json.optInt("ignoredCount", 0),
                secretWarnings = secrets
            )
        }.getOrElse { err ->
            ZipExtractionReport(ok = false, error = err.message ?: "Failed to inspect zip archive.")
        }
    }
}
