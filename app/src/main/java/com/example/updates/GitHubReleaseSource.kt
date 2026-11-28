package com.example.updates

import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

class GitHubReleaseSource(private val repository: String) {
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .callTimeout(30, TimeUnit.SECONDS)
        .build()

    suspend fun latest(installedCode: Long): AppRelease? = withContext(Dispatchers.IO) {
        if (repository.isBlank()) return@withContext null
        val request = Request.Builder()
            .url("https://api.github.com/repos/$repository/releases/latest")
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", "PPVst-TV-Updater")
            .build()
        client.newCall(request).execute().use { response ->
            check(response.isSuccessful) { "Release check failed (${response.code})" }
            val body = response.body ?: return@withContext null
            require(body.contentLength() <= 2 * 1024 * 1024) { "Release response is too large" }
            ReleasePolicy.parse(body.string(), repository, installedCode)
        }
    }
}
