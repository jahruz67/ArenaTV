package com.example.updates

data class ApkIdentity(
    val packageName: String,
    val versionCode: Long,
    val minSdk: Int,
    val signers: Set<String>,
)

object ApkPolicy {
    fun isUpdate(candidate: ApkIdentity, installed: ApkIdentity, release: AppRelease, sdk: Int): Boolean =
        candidate.packageName == installed.packageName &&
            candidate.versionCode == release.versionCode &&
            candidate.versionCode > installed.versionCode &&
            candidate.minSdk <= sdk &&
            candidate.signers.isNotEmpty() && candidate.signers == installed.signers
}
