package com.example.updates

import java.net.URI
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull

@Serializable
data class AppRelease(
    val version: String,
    val versionCode: Long,
    val url: String,
    val size: Long,
    val sha256: String? = null,
)

object ReleasePolicy {
    fun versionCode(tag: String): Long? {
        if (!Regex("v(0|[1-9][0-9]{0,2})\\.(0|[1-9][0-9]{0,2})\\.(0|[1-9][0-9]{0,2})").matches(tag)) return null
        val parts = tag.drop(1).split('.').map(String::toLong)
        return (parts[0] * 1_000_000 + parts[1] * 1_000 + parts[2]).takeIf { it > 0 }
    }

    fun parse(body: String, repository: String, installedCode: Long): AppRelease? {
        val release = Json.parseToJsonElement(body).jsonObject
        if (release["draft"]?.jsonPrimitive?.booleanOrNull != false ||
            release["prerelease"]?.jsonPrimitive?.booleanOrNull != false) return null
        val tag = release["tag_name"]?.jsonPrimitive?.contentOrNull ?: return null
        val code = versionCode(tag)?.takeIf { it > installedCode } ?: return null
        val assetName = "ppvst-tv-$tag.apk"
        val asset = release["assets"]?.jsonArray?.firstOrNull {
            it.jsonObject["name"]?.jsonPrimitive?.contentOrNull == assetName
        }?.jsonObject ?: return null
        if (asset["state"]?.jsonPrimitive?.contentOrNull != "uploaded") return null
        val url = asset["browser_download_url"]?.jsonPrimitive?.contentOrNull ?: return null
        val expectedPath = "/$repository/releases/download/$tag/$assetName"
        val location = URI(url)
        if (location.scheme != "https" || location.host != "github.com" || location.port != -1 ||
            location.rawUserInfo != null || location.rawPath != expectedPath ||
            location.rawQuery != null || location.rawFragment != null) return null
        val size = asset["size"]?.jsonPrimitive?.longOrNull?.takeIf { it in 1..536_870_912L } ?: return null
        val digest = asset["digest"]?.jsonPrimitive?.contentOrNull
        if (digest != null && !Regex("sha256:[a-fA-F0-9]{64}").matches(digest)) return null
        return AppRelease(tag.drop(1), code, url, size, digest?.substringAfter(':')?.lowercase())
    }
}
