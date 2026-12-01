package com.pyxelor.app.core.storage

import android.content.Context
import androidx.compose.runtime.Immutable
import com.pyxelor.app.core.network.DiscoveredRepo
import org.json.JSONArray
import org.json.JSONObject

@Immutable
data class SavedRepo(
    val id: Long,
    val fullName: String,
    val name: String,
    val owner: String,
    val cloneUrl: String,
    val defaultBranch: String,
    val isPrivate: Boolean,
    val language: String?,
    val isPinned: Boolean = false
)

class RepoStore(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences("pyxelor_repos", Context.MODE_PRIVATE)

    fun getSavedRepos(): List<SavedRepo> {
        val raw = prefs.getString(KEY_REPOS, null) ?: return emptyList()
        val array = JSONArray(raw)
        return buildList {
            for (i in 0 until array.length()) {
                val obj = array.getJSONObject(i)
                add(
                    SavedRepo(
                        id = obj.getLong("id"),
                        fullName = obj.getString("fullName"),
                        name = obj.getString("name"),
                        owner = obj.getString("owner"),
                        cloneUrl = obj.getString("cloneUrl"),
                        defaultBranch = obj.optString("defaultBranch", "main"),
                        isPrivate = obj.optBoolean("isPrivate", false),
                        language = obj.optString("language").takeIf { it.isNotBlank() && it != "null" },
                        isPinned = obj.optBoolean("isPinned", false)
                    )
                )
            }
        }.sortedByDescending { it.isPinned }
    }

    fun saveDiscoveredRepos(repos: List<DiscoveredRepo>) {
        val existingById = getSavedRepos().associateBy { it.id }
        val merged = repos.map { d ->
            SavedRepo(
                id = d.id,
                fullName = d.fullName,
                name = d.name,
                owner = d.owner,
                cloneUrl = d.cloneUrl,
                defaultBranch = d.defaultBranch,
                isPrivate = d.isPrivate,
                language = d.language,
                isPinned = existingById[d.id]?.isPinned ?: false
            )
        }
        persist(merged)
    }

    fun togglePin(repoId: Long): List<SavedRepo> {
        val updated = getSavedRepos().map {
            if (it.id == repoId) it.copy(isPinned = !it.isPinned) else it
        }
        persist(updated)
        return updated.sortedByDescending { it.isPinned }
    }

    private fun persist(repos: List<SavedRepo>) {
        val array = JSONArray()
        repos.forEach { r ->
            array.put(
                JSONObject().apply {
                    put("id", r.id)
                    put("fullName", r.fullName)
                    put("name", r.name)
                    put("owner", r.owner)
                    put("cloneUrl", r.cloneUrl)
                    put("defaultBranch", r.defaultBranch)
                    put("isPrivate", r.isPrivate)
                    put("language", r.language ?: "")
                    put("isPinned", r.isPinned)
                }
            )
        }
        prefs.edit().putString(KEY_REPOS, array.toString()).apply()
    }

    companion object {
        private const val KEY_REPOS = "saved_repos_json"
    }
}
