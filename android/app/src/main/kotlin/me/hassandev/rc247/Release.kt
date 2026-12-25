package me.hassandev.rc247

import org.json.JSONObject

/** A published version of this app. [sha256] is null if GitHub didn't list a checksum. */
data class Release(val version: String, val apkUrl: String, val size: Long, val sha256: String?)

/** Reads GitHub's "latest release" answer. Null if it has no version number or no APK. */
fun parseRelease(json: JSONObject): Release? {
    val version = json.getString("tag_name").removePrefix("v")
    if (versionParts(version) == null) return null
    val assets = json.getJSONArray("assets")
    val apk = List(assets.length()) { assets.getJSONObject(it) }
        .find { it.getString("name").endsWith(".apk") } ?: return null
    val url = apk.getString("browser_download_url")
    if (!url.startsWith("https://")) return null
    val digest = if (apk.isNull("digest")) null else apk.getString("digest")
    return Release(
        version, url, apk.getLong("size"),
        digest?.takeIf { it.startsWith("sha256:") }?.removePrefix("sha256:")?.lowercase(),
    )
}

/** True if version [a] is higher than [b]. Missing parts count as 0, so 1.1 equals 1.1.0. */
fun isNewer(a: String, b: String): Boolean {
    val left = versionParts(a) ?: return false
    val right = versionParts(b) ?: return false
    for (i in 0 until maxOf(left.size, right.size)) {
        val difference = left.getOrElse(i) { 0 }.compareTo(right.getOrElse(i) { 0 })
        if (difference != 0) return difference > 0
    }
    return false
}

private fun versionParts(version: String): List<Int>? =
    version.split('.').map { it.toIntOrNull()?.takeIf { part -> part >= 0 } ?: return null }
