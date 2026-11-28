package com.example.updates

import android.app.DownloadManager
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import androidx.core.content.FileProvider
import java.io.File
import java.security.MessageDigest
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
data class UpdateDownload(val id: Long, val release: AppRelease, val ready: Boolean = false)

sealed interface DownloadStatus {
    data class Running(val progress: Int?) : DownloadStatus
    data object Complete : DownloadStatus
}

@Suppress("DEPRECATION")
class ApkDownloads(private val context: Context) {
    private val manager = context.getSystemService(DownloadManager::class.java)
    private val preferences = context.getSharedPreferences("app_updates", Context.MODE_PRIVATE)
    private val directory get() = File(context.filesDir, "updates")

    fun restore(): UpdateDownload? = runCatching {
        preferences.getString("download", null)?.let { Json.decodeFromString<UpdateDownload>(it) }
    }.getOrNull()

    private fun save(download: UpdateDownload) {
        check(preferences.edit().putString("download", Json.encodeToString(download)).commit()) {
            "Could not save the update download."
        }
    }

    fun promptRequested() = preferences.getBoolean("prompt", false)
    fun requestPrompt(value: Boolean) { preferences.edit().putBoolean("prompt", value).apply() }
    fun awaitPermission(value: Boolean) { preferences.edit().putBoolean("permission", value).apply() }
    fun consumePermissionWait(): Boolean {
        val waiting = preferences.getBoolean("permission", false)
        awaitPermission(false)
        return waiting
    }

    fun begin(release: AppRelease): UpdateDownload {
        discard()
        val request = DownloadManager.Request(Uri.parse(release.url))
            .setTitle("${release.version} app update")
            .setDescription("Downloading an update for ${context.applicationInfo.loadLabel(context.packageManager)}")
            .setMimeType(APK_TYPE)
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE)
            .setDestinationInExternalFilesDir(context, Environment.DIRECTORY_DOWNLOADS, "updates/update-${release.versionCode}.apk")
        val download = UpdateDownload(checkNotNull(manager) { "The download service is unavailable on this TV." }.enqueue(request), release)
        save(download)
        return download
    }

    fun status(download: UpdateDownload): DownloadStatus {
        if (download.ready) return DownloadStatus.Complete
        val service = checkNotNull(manager) { "The download service is unavailable on this TV." }
        service.query(DownloadManager.Query().setFilterById(download.id)).use { cursor ->
            check(cursor != null && cursor.moveToFirst()) { "The download was removed. Please try again." }
            when (cursor.getInt(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))) {
                DownloadManager.STATUS_SUCCESSFUL -> return DownloadStatus.Complete
                DownloadManager.STATUS_FAILED -> {
                    val reason = cursor.getInt(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_REASON))
                    error(if (reason == DownloadManager.ERROR_INSUFFICIENT_SPACE) "Free up space on your TV, then retry the update." else "The update download failed. Check your connection and try again.")
                }
                else -> {
                    val total = cursor.getLong(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES))
                    val current = cursor.getLong(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR))
                    return DownloadStatus.Running(if (total > 0) ((current * 100) / total).toInt().coerceIn(0, 100) else null)
                }
            }
        }
    }

    fun prepare(download: UpdateDownload): UpdateDownload {
        directory.mkdirs()
        val apk = file(download)
        if (!download.ready) {
            val external = checkNotNull(context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)) {
                "The update storage is unavailable."
            }.resolve("updates/update-${download.release.versionCode}.apk")
            val partial = File(directory, "update.part")
            // Only the verified private copy is ever shared with Android's installer.
            try {
                external.copyTo(partial, overwrite = true)
                verify(partial, download.release)
                if (apk.exists()) check(apk.delete())
                check(partial.renameTo(apk)) { "Could not save the downloaded update." }
            } finally {
                partial.delete()
            }
            val ready = download.copy(ready = true)
            save(ready)
            requestPrompt(true)
            manager?.remove(download.id)
            return ready
        }
        verify(apk, download.release)
        return download
    }

    private fun verify(apk: File, release: AppRelease) {
        check(apk.isFile && apk.length() == release.size) { "The downloaded update is incomplete. Please retry." }
        release.sha256?.let { expected ->
            val digest = MessageDigest.getInstance("SHA-256")
            apk.inputStream().use { input ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    digest.update(buffer, 0, count)
                }
            }
            val actual = digest.digest().joinToString("") { "%02x".format(it) }
            check(actual == expected) { "The downloaded update could not be verified. Please retry." }
        }
        val pm = context.packageManager
        val candidate = pm.getPackageArchiveInfo(apk.absolutePath, PackageManager.GET_SIGNATURES)
        val installed = pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNATURES)
        check(candidate != null && ApkPolicy.isUpdate(identity(candidate), identity(installed), release, Build.VERSION.SDK_INT)) {
            "This download does not match this app or is not compatible with your TV."
        }
    }

    private fun identity(info: PackageInfo) = ApkIdentity(
        info.packageName,
        if (Build.VERSION.SDK_INT >= 28) info.longVersionCode else info.versionCode.toLong(),
        info.applicationInfo?.minSdkVersion ?: 24,
        info.signatures.orEmpty().map { it.toCharsString() }.toSet(),
    )

    fun file(download: UpdateDownload) = File(directory, "update-${download.release.versionCode}.apk")

    fun installIntent(download: UpdateDownload): Intent {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.updates", file(download))
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, APK_TYPE)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            clipData = ClipData.newRawUri("App update", uri)
        }
    }

    fun discard() {
        restore()?.let { runCatching { manager?.remove(it.id) } }
        preferences.edit().clear().commit()
        directory.deleteRecursively()
        context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)?.resolve("updates")?.deleteRecursively()
    }

    companion object { const val APK_TYPE = "application/vnd.android.package-archive" }
}
