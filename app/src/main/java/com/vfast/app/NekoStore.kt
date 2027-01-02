package com.vfast.app

import android.content.Context
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

object NekoHttp {
    class Outcome(val bytes: ByteArray?, val status: Int, val headers: Map<String, List<String>>, val failure: String?)

    /**
     * GET with a size cap. [follow] mirrors Go's default client; the portal turns it off because a
     * redirect could carry the password or the token elsewhere.
     */
    fun get(url: String, agent: String, timeoutMs: Int, limit: Long, follow: Boolean = true, headers: Map<String, String> = emptyMap()): Outcome {
        var current = url
        var hops = 0
        while (true) {
            val conn = try {
                (URL(current).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = timeoutMs
                    readTimeout = timeoutMs
                    instanceFollowRedirects = false
                    setRequestProperty("User-Agent", agent)
                    for ((k, v) in headers) setRequestProperty(k, v)
                }
            } catch (_: Throwable) {
                return Outcome(null, 0, emptyMap(), Neko.ERR_DOWNLOAD)
            }
            try {
                val status = conn.responseCode
                if (follow && status in 301..308 && hops < 8) {
                    val loc = conn.getHeaderField("Location")
                    conn.disconnect()
                    if (loc.isNullOrEmpty()) return Outcome(null, status, emptyMap(), Neko.ERR_DOWNLOAD)
                    current = URL(URL(current), loc).toString()
                    hops++
                    continue
                }
                val stream = if (status in 200..299) conn.inputStream else conn.errorStream
                val raw = stream?.use { input ->
                    val buf = java.io.ByteArrayOutputStream()
                    val chunk = ByteArray(16 * 1024)
                    var total = 0L
                    while (true) {
                        val n = input.read(chunk)
                        if (n < 0) break
                        total += n
                        if (total > limit) return@use null
                        buf.write(chunk, 0, n)
                    }
                    buf.toByteArray()
                }
                val headerMap = LinkedHashMap<String, List<String>>()
                for ((k, v) in conn.headerFields) if (k != null && v != null) headerMap[k] = v
                if (raw == null) {
                    return Outcome(null, status, headerMap, Neko.ERR_TOO_LARGE)
                }
                return Outcome(raw, status, headerMap, null)
            } catch (_: Throwable) {
                return Outcome(null, 0, emptyMap(), Neko.ERR_DOWNLOAD)
            } finally {
                conn.disconnect()
            }
        }
    }
}

object NekoStore {
    private const val DATA_FILE = "neko.json"
    private const val LIMIT = 10L shl 20
    val agents = listOf("v2rayNG/2.4.8 NekoV2ray-Windows", "v2rayN/7.16", "Shadowrocket/2615")

    fun loadData(ctx: Context): Data {
        val file = File(ctx.filesDir, DATA_FILE)
        if (!file.exists()) return Data()
        return try {
            Data.fromJson(JSONObject(file.readText(Charsets.UTF_8)))
        } catch (_: Throwable) {
            // Kept aside, so that a damaged file is not overwritten.
            runCatching { file.renameTo(File(ctx.filesDir, DATA_FILE + ".damaged")) }
            Data()
        }
    }

    fun saveData(ctx: Context, data: Data) {
        val file = File(ctx.filesDir, DATA_FILE)
        val tmp = File(ctx.filesDir, DATA_FILE + ".new")
        tmp.writeText(data.toJson().toString(1), Charsets.UTF_8)
        if (file.exists()) file.delete()
        if (!tmp.renameTo(file)) {
            file.writeText(tmp.readText(Charsets.UTF_8), Charsets.UTF_8)
            tmp.delete()
        }
    }

    private fun headerValue(headers: Map<String, List<String>>, name: String): String {
        for ((k, v) in headers) if (k.equals(name, ignoreCase = true)) return v.firstOrNull() ?: ""
        return ""
    }

    class DownloadResult(val servers: List<Server>?, val error: String?)

    /** Gets the servers of a subscription and fills in what the panel says about its use. */
    fun download(sub: Subscription): DownloadResult {
        var failure: String? = null
        for (agent in agents) {
            val out = NekoHttp.get(sub.url, agent, 25_000, LIMIT)
            if (out.failure == null && out.bytes != null) {
                val found = NekoLink.parseLinks(String(out.bytes, Charsets.UTF_8))
                if (found.isNotEmpty()) {
                    readUsage(sub, headerValue(out.headers, "Subscription-Userinfo"))
                    sub.updated = Neko.rfc3339(System.currentTimeMillis())
                    return DownloadResult(found, null)
                }
                failure = Neko.ERR_EMPTY
                continue
            }
            val err = when (out.failure) {
                Neko.ERR_TOO_LARGE -> Neko.ERR_TOO_LARGE
                else -> Neko.ERR_DOWNLOAD
            }
            if (failure == null || failure == Neko.ERR_EMPTY || err == Neko.ERR_EMPTY) failure = err
            // no answer at all: another name changes nothing
            if (err == Neko.ERR_DOWNLOAD) break
        }
        return DownloadResult(null, failure ?: Neko.ERR_DOWNLOAD)
    }

    fun readUsage(sub: Subscription, info: String) {
        val values = HashMap<String, Long>()
        values["total"] = -1
        values["expire"] = -1
        for (part in info.split(';')) {
            val eq = part.indexOf('=')
            if (eq < 0) continue
            val key = part.substring(0, eq).trim().lowercase(Locale.US)
            val n = part.substring(eq + 1).trim().toDoubleOrNull() ?: continue
            if (n >= 0 && n < 4e18) values[key] = n.toLong()
        }
        val used = (values["upload"] ?: 0L) + (values["download"] ?: 0L)
        val total = values["total"] ?: -1L
        val expires = values["expire"] ?: -1L
        // A busy panel answers nothing or zeros. What it told before is nearer to the truth.
        if (used == 0L && total <= 0 && expires <= 0 && (sub.used > 0 || sub.total > 0 || sub.expires > 0)) return
        // The account knows its plan better than a silent panel.
        if (sub.plan.isNotEmpty() && total < 0 && expires < 0) return
        sub.used = used
        sub.total = total
        sub.expires = expires
    }
}
