package com.pyxelor.app.core.workers

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.pyxelor.app.core.git.GitHubSyncEngine
import com.pyxelor.app.core.git.ZipSyncMode
import com.pyxelor.app.core.security.TokenVault
import java.io.File

class ZipPushWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val username = inputData.getString(KEY_USERNAME) ?: return Result.failure()
        val repoFullName = inputData.getString(KEY_REPO) ?: return Result.failure()
        val branch = inputData.getString(KEY_BRANCH) ?: "main"
        val extractDirPath = inputData.getString(KEY_DIR) ?: return Result.failure()
        val commitMessage = inputData.getString(KEY_MESSAGE) ?: "update via Pyxelor"
        val modeName = inputData.getString(KEY_MODE) ?: ZipSyncMode.OVERLAY.name
        val files = inputData.getStringArray(KEY_FILES)?.toList() ?: return Result.failure()

        // Read token securely from Android Keystore-backed TokenVault (never stored in WorkManager DB)
        val token = TokenVault(applicationContext)
            .getAccounts()
            .firstOrNull { it.username.equals(username, ignoreCase = true) }
            ?.token ?: return Result.failure()

        val mode = runCatching { ZipSyncMode.valueOf(modeName) }.getOrDefault(ZipSyncMode.OVERLAY)
        val dir = File(extractDirPath)
        val engine = GitHubSyncEngine()

        val result = engine.pushExtractedFiles(
            token = token,
            repoFullName = repoFullName,
            branch = branch,
            extractedDir = dir,
            relativePaths = files,
            commitMessage = commitMessage,
            mode = mode
        )

        return result.fold(
            onSuccess = { sha ->
                dir.deleteRecursively()
                notifyUser("Push Complete", "$repoFullName updated (${sha.take(7)})")
                Result.success()
            },
            onFailure = { err ->
                if (runAttemptCount < 3) Result.retry() else {
                    notifyUser("Push Failed", err.message ?: "Could not push $repoFullName")
                    Result.failure()
                }
            }
        )
    }

    private fun notifyUser(title: String, message: String) {
        val manager = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Pyxelor Sync",
                NotificationManager.IMPORTANCE_DEFAULT
            )
            manager.createNotificationChannel(channel)
        }
        val notification = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_upload_done)
            .setContentTitle(title)
            .setContentText(message)
            .setAutoCancel(true)
            .build()
        manager.notify(1001, notification)
    }

    companion object {
        private const val CHANNEL_ID = "pyxelor_sync_channel"
        private const val KEY_USERNAME = "username"
        private const val KEY_REPO = "repo"
        private const val KEY_BRANCH = "branch"
        private const val KEY_DIR = "dir"
        private const val KEY_MESSAGE = "message"
        private const val KEY_MODE = "mode"
        private const val KEY_FILES = "files"

        fun enqueue(
            context: Context,
            username: String,
            repoFullName: String,
            branch: String,
            extractDir: File,
            files: List<String>,
            commitMessage: String,
            mode: ZipSyncMode
        ) {
            val data = Data.Builder()
                .putString(KEY_USERNAME, username)
                .putString(KEY_REPO, repoFullName)
                .putString(KEY_BRANCH, branch)
                .putString(KEY_DIR, extractDir.absolutePath)
                .putString(KEY_MESSAGE, commitMessage)
                .putString(KEY_MODE, mode.name)
                .putStringArray(KEY_FILES, files.toTypedArray())
                .build()

            val request = OneTimeWorkRequestBuilder<ZipPushWorker>()
                .setConstraints(
                    Constraints.Builder()
                        .setRequiredNetworkType(NetworkType.CONNECTED)
                        .build()
                )
                .setInputData(data)
                .build()

            WorkManager.getInstance(context).enqueue(request)
        }
    }
}
