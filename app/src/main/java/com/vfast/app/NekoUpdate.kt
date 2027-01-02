package com.vfast.app

import org.json.JSONObject
import java.io.File
import java.security.MessageDigest

data class Release(val version: String = "", val notes: String = "", val url: String = "", val size: Long = 0, val sha256: String = "")

/** A newer build on GitHub, checked the way Neko checks its own releases (release.go). */
object NekoUpdate {
    private val versionIn = Regex("\\d+(\\.\\d+)+")
    private val heading = Regex("(?m)^[ \\t]*#+[ \\t]*")
    private val bullet = Regex("(?m)^([ \\t]*)[-*+][ \\t]+")
    private val mdLink = Regex("!?\\[([^\\]]*)]\\([^)]*\\)")
    private val emphasis = Regex("\\*\\*|__|`")
    private val gap = Regex("\\n{3,}")

    private fun notesOf(body: String): String {
        var notes = body.replace("\r\n", "\n")
        notes = heading.replace(notes, "")
        notes = bullet.replace(notes) { it.groupValues[1] + " " }
        notes = mdLink.replace(notes, "$1")
        notes = emphasis.replace(notes, "")
        notes = gap.replace(notes, "\n\n")
        return notes.trim()
    }

    /** Reads GitHub's answer. The APK for this phone's ABI is picked by its name. */
    fun parseRelease(raw: String, abi: String): Release? {
        val answer = try { JSONObject(raw) } catch (_: Throwable) { return null }
        val version = versionIn.find(answer.str("tag_name"))?.value
            ?: versionIn.find(answer.str("name"))?.value ?: return null
        val suffix = if (abi.startsWith("arm64")) "-arm64-v8a.apk" else "-armeabi-v7a.apk"
        var rel = Release(version = version, notes = notesOf(answer.str("body")))
        val assets = answer.optJSONArray("assets") ?: return rel
        for (i in 0 until assets.length()) {
            val a = assets.optJSONObject(i) ?: continue
            val name = a.str("name").lowercase()
            val digest = a.str("digest")
            val url = a.str("browser_download_url")
            if (digest.startsWith("sha256:") && digest.length == 7 + 64 &&
                name.endsWith(suffix) && url.startsWith("https://github.com/")
            ) {
                rel = rel.copy(url = url, size = a.longOf("size"), sha256 = digest.removePrefix("sha256:"))
            }
        }
        return rel
    }

    fun fetchLatest(abi: String): Release? {
        val out = NekoHttp.get(Neko.RELEASE_API, "NekoV2ray-Android", 20_000, 1L shl 20,
            headers = mapOf("Accept" to "application/vnd.github+json"))
        if (out.failure != null || out.bytes == null || out.status != 200) return null
        return parseRelease(String(out.bytes, Charsets.UTF_8), abi)
    }

    fun sha256(file: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                md.update(buf, 0, n)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    /** Downloads the APK and checks its SHA-256. Returns the file or an error text. */
    fun download(rel: Release, dest: File, onProgress: (Int) -> Unit): String? {
        var conn: java.net.HttpURLConnection? = null
        try {
            conn = (java.net.URL(rel.url).openConnection() as java.net.HttpURLConnection).apply {
                connectTimeout = 20_000
                readTimeout = 60_000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "NekoV2ray-Android")
            }
            if (conn.responseCode != 200) return Neko.ERR_UPDATE
            val total = if (rel.size > 0) rel.size else conn.contentLengthLong
            val tmp = File(dest.parentFile, dest.name + ".part")
            var seen = 0L
            var lastPct = -1
            conn.inputStream.use { input ->
                tmp.outputStream().use { output ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        output.write(buf, 0, n)
                        seen += n
                        if (total > 0) {
                            val pct = ((seen * 100) / total).toInt().coerceIn(0, 100)
                            if (pct != lastPct) { lastPct = pct; onProgress(pct) }
                        }
                    }
                }
            }
            if (rel.sha256.isNotEmpty() && !sha256(tmp).equals(rel.sha256, ignoreCase = true)) {
                tmp.delete()
                return Neko.ERR_UPDATE
            }
            if (dest.exists()) dest.delete()
            if (!tmp.renameTo(dest)) return Neko.ERR_UPDATE
            onProgress(100)
            return null
        } catch (_: Throwable) {
            return Neko.ERR_UPDATE
        } finally {
            runCatching { conn?.disconnect() }
        }
    }
}
