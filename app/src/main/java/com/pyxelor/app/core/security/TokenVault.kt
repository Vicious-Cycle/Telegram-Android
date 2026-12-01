package com.pyxelor.app.core.security

import android.content.Context
import androidx.compose.runtime.Immutable
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.pyxelor.app.ui.i18n.AppLanguage
import com.pyxelor.app.ui.i18n.AppThemeMode
import org.json.JSONArray
import org.json.JSONObject

@Immutable
data class SavedAccount(
    val username: String,
    val avatarUrl: String,
    val token: String,
    val hasPushAccess: Boolean,
    val orgs: List<String>
)

class TokenVault(context: Context) {

    private val masterKey = MasterKey.Builder(context.applicationContext)
        .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
        .build()

    private val prefs = EncryptedSharedPreferences.create(
        context.applicationContext,
        "pyxelor_secure_vault",
        masterKey,
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
    )

    fun isBiometricLockEnabled(): Boolean = prefs.getBoolean(KEY_BIOMETRIC_LOCK, false)

    fun setBiometricLockEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_BIOMETRIC_LOCK, enabled).apply()
    }

    fun isMirrorDefault(): Boolean = prefs.getBoolean(KEY_DEFAULT_MIRROR, false)

    fun setMirrorDefault(mirror: Boolean) {
        prefs.edit().putBoolean(KEY_DEFAULT_MIRROR, mirror).apply()
    }

    fun getLanguage(): AppLanguage = AppLanguage.fromCode(prefs.getString(KEY_LANGUAGE, AppLanguage.ENGLISH.code))

    fun setLanguage(language: AppLanguage) {
        prefs.edit().putString(KEY_LANGUAGE, language.code).apply()
    }

    fun getThemeMode(): AppThemeMode = AppThemeMode.fromCode(prefs.getString(KEY_THEME_MODE, AppThemeMode.SYSTEM.code))

    fun setThemeMode(mode: AppThemeMode) {
        prefs.edit().putString(KEY_THEME_MODE, mode.code).apply()
    }

    fun getAiBaseUrl(): String = prefs.getString(KEY_AI_BASE_URL, "https://api.openai.com/v1") ?: "https://api.openai.com/v1"
    fun setAiBaseUrl(url: String) { prefs.edit().putString(KEY_AI_BASE_URL, url.trim()).apply() }

    fun getAiApiKey(): String = prefs.getString(KEY_AI_API_KEY, "") ?: ""
    fun setAiApiKey(key: String) { prefs.edit().putString(KEY_AI_API_KEY, key.trim()).apply() }

    fun getAiModel(): String = prefs.getString(KEY_AI_MODEL, "gpt-4o-mini") ?: "gpt-4o-mini"
    fun setAiModel(model: String) { prefs.edit().putString(KEY_AI_MODEL, model.trim()).apply() }

    fun isMcpServerEnabled(): Boolean = prefs.getBoolean(KEY_MCP_SERVER_ENABLED, false)
    fun setMcpServerEnabled(enabled: Boolean) { prefs.edit().putBoolean(KEY_MCP_SERVER_ENABLED, enabled).apply() }

    fun saveAccount(account: SavedAccount) {
        val accounts = getAccounts().filterNot { it.username.equals(account.username, ignoreCase = true) }.toMutableList()
        accounts.add(0, account)
        persistAccounts(accounts)
    }

    fun getAccounts(): List<SavedAccount> {
        val raw = prefs.getString(KEY_ACCOUNTS, null) ?: return emptyList()
        val array = JSONArray(raw)
        return buildList {
            for (i in 0 until array.length()) {
                val obj = array.getJSONObject(i)
                val orgsJson = obj.optJSONArray("orgs") ?: JSONArray()
                val orgs = buildList {
                    for (j in 0 until orgsJson.length()) add(orgsJson.getString(j))
                }
                add(
                    SavedAccount(
                        username = obj.getString("username"),
                        avatarUrl = obj.optString("avatarUrl", ""),
                        token = obj.getString("token"),
                        hasPushAccess = obj.optBoolean("hasPushAccess", false),
                        orgs = orgs
                    )
                )
            }
        }
    }

    fun removeAccount(username: String) {
        val remaining = getAccounts().filterNot { it.username.equals(username, ignoreCase = true) }
        persistAccounts(remaining)
    }

    private fun persistAccounts(accounts: List<SavedAccount>) {
        val array = JSONArray()
        accounts.forEach { acc ->
            array.put(
                JSONObject().apply {
                    put("username", acc.username)
                    put("avatarUrl", acc.avatarUrl)
                    put("token", acc.token)
                    put("hasPushAccess", acc.hasPushAccess)
                    put("orgs", JSONArray(acc.orgs))
                }
            )
        }
        prefs.edit().putString(KEY_ACCOUNTS, array.toString()).apply()
    }

    companion object {
        private const val KEY_ACCOUNTS = "accounts_json"
        private const val KEY_BIOMETRIC_LOCK = "biometric_lock"
        private const val KEY_DEFAULT_MIRROR = "default_mirror"
        private const val KEY_LANGUAGE = "app_language"
        private const val KEY_THEME_MODE = "app_theme_mode"
        private const val KEY_AI_BASE_URL = "ai_base_url"
        private const val KEY_AI_API_KEY = "ai_api_key"
        private const val KEY_AI_MODEL = "ai_model"
        private const val KEY_MCP_SERVER_ENABLED = "mcp_server_enabled"
    }
}
