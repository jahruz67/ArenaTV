package com.example

import android.content.Context
import androidx.core.content.FileProvider
import androidx.test.core.app.ApplicationProvider
import com.example.updates.ApkDownloads
import com.example.updates.AppRelease
import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], packageName = BuildConfig.APPLICATION_ID)
class ApkDownloadsTest {
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private val release = AppRelease("9.0.0", 9_000_000, "https://github.com/owner/repo/releases/download/v9.0.0/ppvst-tv-v9.0.0.apk", 1024)

    @After fun cleanUp() { ApkDownloads(context).discard() }

    @Test fun `queued download survives recreation of the updater`() {
        val queued = ApkDownloads(context).begin(release)
        assertEquals(queued, ApkDownloads(context).restore())
        assertEquals(release, ApkDownloads(context).restore()?.release)
    }

    @Test fun `consuming an install prompt persists and prevents reopening a cancelled installer`() {
        ApkDownloads(context).requestPrompt(true)
        assertTrue(ApkDownloads(context).promptRequested())
        ApkDownloads(context).requestPrompt(false)
        assertFalse(ApkDownloads(context).promptRequested())
    }

    @Test fun `return from unknown sources settings is handled only once`() {
        ApkDownloads(context).awaitPermission(true)
        assertTrue(ApkDownloads(context).consumePermissionWait())
        assertFalse(ApkDownloads(context).consumePermissionWait())
    }

    @Test fun `installer receives a content URI for a private update file`() {
        val downloads = ApkDownloads(context)
        val queued = downloads.begin(release)
        downloads.file(queued).apply { parentFile?.mkdirs(); writeText("fixture") }
        val intent = downloads.installIntent(queued)
        assertEquals(BuildConfig.APPLICATION_ID, context.packageName)
        assertEquals("content", intent.data?.scheme)
        assertEquals("${context.packageName}.updates", intent.data?.authority)
        assertEquals(ApkDownloads.APK_TYPE, intent.type)
        assertNotNull(intent.clipData)
        assertTrue(intent.flags and android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `update provider cannot expose other private app files`() {
        FileProvider.getUriForFile(context, "${context.packageName}.updates", File(context.filesDir, "unrelated-private-file"))
    }
}
