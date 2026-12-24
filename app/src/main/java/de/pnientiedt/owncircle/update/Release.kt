package de.pnientiedt.owncircle.update

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** A published version of the app that can be loaded. */
@Serializable
data class Release(val version: String, val url: String, val size: Long, val sha256: String?) {
    val code: Int get() = versionCodeOf(version) ?: 0
}

/** "1.2.3" becomes 10203, as versionCodeOf in build.gradle.kts counts it; null if unreadable. */
fun versionCodeOf(version: String): Int? {
    val parts = version.split(".").map { it.toIntOrNull() }
    if (parts.size != 3 || parts.any { it == null || it !in 0..99 }) return null
    return maxOf(1, parts[0]!! * 10_000 + parts[1]!! * 100 + parts[2]!!)
}

@Serializable
private data class GitHubRelease(
    @SerialName("tag_name") val tag: String,
    val draft: Boolean = false,
    val prerelease: Boolean = false,
    val assets: List<GitHubAsset> = emptyList(),
)

@Serializable
private data class GitHubAsset(
    val name: String,
    val state: String = "uploaded",
    val size: Long = 0,
    val digest: String? = null,
    @SerialName("browser_download_url") val url: String,
)

private val json = Json { ignoreUnknownKeys = true }

/** What GitHub's "latest release" [answer] offers to the version code [installed], if anything. */
fun updateIn(answer: String, installed: Int): Release? {
    val release = runCatching { json.decodeFromString<GitHubRelease>(answer) }.getOrNull() ?: return null
    if (release.draft || release.prerelease || !release.tag.startsWith("v")) return null
    val version = release.tag.removePrefix("v")
    if ((versionCodeOf(version) ?: return null) <= installed) return null
    val apk = release.assets.firstOrNull { it.name == "owncircle.apk" } ?: return null
    if (apk.state != "uploaded" || apk.size <= 0 || !apk.url.startsWith("https://")) return null
    val sha256 = apk.digest?.takeIf { it.startsWith("sha256:") }?.removePrefix("sha256:")
    return Release(version, apk.url, apk.size, sha256)
}
