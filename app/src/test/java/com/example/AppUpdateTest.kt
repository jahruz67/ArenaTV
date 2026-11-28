package com.example

import com.example.updates.ApkIdentity
import com.example.updates.ApkPolicy
import com.example.updates.AppRelease
import com.example.updates.ReleasePolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppUpdateTest {
    private val repository = "owner/repo"
    private val release = AppRelease("1.3.0", 1_003_000, "https://github.com/owner/repo/releases/download/v1.3.0/ppvst-tv-v1.3.0.apk", 1024)
    private val installed = ApkIdentity("com.example.app", 1_002_000, 24, setOf("certificate-A"))
    private val candidate = installed.copy(versionCode = release.versionCode)

    private fun metadata(
        tag: String = "v1.3.0",
        url: String = "https://github.com/owner/repo/releases/download/$tag/ppvst-tv-$tag.apk",
        assetName: String = "ppvst-tv-$tag.apk",
        draft: Boolean = false,
        prerelease: Boolean = false,
        digest: String? = null,
    ): String {
        return """{
          "tag_name":"$tag", "draft":$draft, "prerelease":$prerelease,
          "assets":[{"name":"$assetName", "state":"uploaded", "size":1024,
            "browser_download_url":"$url", "digest":${digest?.let { "\"$it\"" } ?: "null"}}]
        }"""
    }

    @Test fun `new release selects the exact APK published by our workflow`() {
        val result = ReleasePolicy.parse(metadata(), repository, installed.versionCode)
        assertEquals(release, result)
    }

    @Test fun `current and older releases do not show an update`() {
        assertNull(ReleasePolicy.parse(metadata(), repository, release.versionCode))
        assertNull(ReleasePolicy.parse(metadata(tag = "v1.1.0"), repository, installed.versionCode))
    }

    @Test fun `version codes match the shared release scheme numerically`() {
        assertEquals(1_010_000L, ReleasePolicy.versionCode("v1.10.0"))
        assertEquals(999_999_999L, ReleasePolicy.versionCode("v999.999.999"))
        for (tag in listOf("1.3.0", "v1.3", "v01.3.0", "v1.3.0-beta", "v1000.0.0", "v0.0.0")) {
            assertNull(tag, ReleasePolicy.versionCode(tag))
        }
    }

    @Test fun `draft prerelease and unrelated APK assets are ignored`() {
        assertNull(ReleasePolicy.parse(metadata(draft = true), repository, 1))
        assertNull(ReleasePolicy.parse(metadata(prerelease = true), repository, 1))
        assertNull(ReleasePolicy.parse(metadata(assetName = "another-app.apk"), repository, 1))
    }

    @Test fun `asset downloads stay on the configured release repository`() {
        for (url in listOf(
            "http://github.com/owner/repo/releases/download/v1.3.0/ppvst-tv-v1.3.0.apk",
            "https://example.com/owner/repo/releases/download/v1.3.0/ppvst-tv-v1.3.0.apk",
            "https://github.com/other/repo/releases/download/v1.3.0/ppvst-tv-v1.3.0.apk",
            release.url + "?token=unexpected",
            release.url.replace("github.com", "user@github.com"),
        )) {
            assertNull(url, ReleasePolicy.parse(metadata(url = url), repository, 1))
        }
    }

    @Test fun `checksum is validated when GitHub provides one`() {
        val digest = "AB".repeat(32)
        assertEquals(digest.lowercase(), ReleasePolicy.parse(metadata(digest = "sha256:$digest"), repository, 1)?.sha256)
        assertNull(ReleasePolicy.parse(metadata(digest = "sha256:invalid"), repository, 1))
        assertNotNull(ReleasePolicy.parse(metadata(digest = null), repository, 1))
    }

    @Test fun `unfinished or excessive release assets are ignored`() {
        for (size in listOf(0, -1, 536_870_913)) {
            val invalid = metadata().replace("\"size\":1024", "\"size\":$size")
            assertNull(ReleasePolicy.parse(invalid, repository, 1))
        }
        assertNull(ReleasePolicy.parse(metadata().replace("uploaded", "new"), repository, 1))
    }

    @Test fun `installer accepts a newer APK for this app with the same signing key`() {
        assertTrue(ApkPolicy.isUpdate(candidate, installed, release, 36))
    }

    @Test fun `installer rejects other apps keys versions and unsupported TVs`() {
        val invalid = listOf(
            candidate.copy(packageName = "another.app"),
            candidate.copy(signers = setOf("certificate-B")),
            candidate.copy(signers = emptySet()),
            candidate.copy(versionCode = installed.versionCode),
            candidate.copy(versionCode = release.versionCode + 1),
            candidate.copy(minSdk = 37),
        )
        for (apk in invalid) assertFalse(ApkPolicy.isUpdate(apk, installed, release, 36))
    }

}
