package com.vfast.app

import android.os.Build
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.net.HttpURLConnection
import java.net.URL

/** The account portal, called the way Neko calls it (account.go, windows/account.go). */
object NekoPortal {
    const val UA = "NekoV2ray-Android"

    fun device(): String = "${Build.MANUFACTURER} ${Build.MODEL}".take(60)

    private class Raw(val status: Int, val bytes: ByteArray?)

    private fun call(method: String, path: String, token: String, content: ByteArray?, timeoutMs: Int, limit: Long): Raw? {
        val conn = try {
            (URL(Neko.PORTAL + "/api/app/" + path).openConnection() as HttpURLConnection).apply {
                requestMethod = method
                connectTimeout = timeoutMs
                readTimeout = timeoutMs
                instanceFollowRedirects = false // a redirect could carry the password or the token elsewhere
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("X-Requested-With", "neko-portal")
                setRequestProperty("User-Agent", UA)
                if (token.isNotEmpty()) setRequestProperty("Authorization", "Bearer $token")
                if (content != null) {
                    doOutput = true
                    setFixedLengthStreamingMode(content.size)
                }
            }
        } catch (_: Throwable) {
            return null
        }
        try {
            if (content != null) conn.outputStream.use { it.write(content) }
            val status = conn.responseCode
            val stream = if (status in 200..299) conn.inputStream else conn.errorStream
            val bytes = stream?.use { input ->
                val buf = java.io.ByteArrayOutputStream()
                val chunk = ByteArray(16 * 1024)
                var total = 0L
                while (true) {
                    val n = input.read(chunk)
                    if (n < 0) break
                    total += n
                    if (total > limit) break
                    buf.write(chunk, 0, n)
                }
                buf.toByteArray()
            }
            return Raw(status, bytes)
        } catch (_: Throwable) {
            return null
        } finally {
            conn.disconnect()
        }
    }

    /**
     * AskPortal calls the portal. The answer is there too when the portal refused with a reason.
     * Returns the answer and the error text (null when status 200).
     */
    fun ask(path: String, token: String, body: JSONObject?, timeoutMs: Int = 25_000): Pair<PortalAnswer?, String?> {
        val content = body?.toString()?.toByteArray(Charsets.UTF_8)
        val raw = call(if (body == null) "GET" else "POST", path, token, content, timeoutMs, 4L shl 20)
            ?: return null to Neko.ERR_PORTAL
        val answer = try {
            JSONObject(String(raw.bytes ?: ByteArray(0), Charsets.UTF_8))
        } catch (_: Throwable) {
            return null to Neko.ERR_PORTAL
        }
        val parsed = parseAnswer(answer)
        return when {
            raw.status == 200 -> parsed to null
            parsed.login -> parsed to Neko.ERR_SIGNED_OUT
            parsed.error.isNotEmpty() -> parsed to parsed.error
            else -> parsed to Neko.ERR_PORTAL
        }
    }

    /** The picture the user chose on the website. */
    fun picture(token: String): ByteArray? {
        val raw = call("GET", "avatar", token, null, 20_000, 5L shl 20) ?: return null
        val bytes = raw.bytes ?: return null
        if (raw.status != 200) return null
        val kind = java.net.URLConnection.guessContentTypeFromStream(ByteArrayInputStream(bytes)) ?: return null
        return if (kind.startsWith("image/")) bytes else null
    }

    private fun parseAvatar(o: JSONObject?): Avatar = Avatar.fromJson(o)

    private fun parsePlan(o: JSONObject): Plan {
        var groups: List<Group>? = null
        val g = o.optJSONArray("groups")
        if (o.has("groups") && !o.isNull("groups")) {
            groups = mutableListOf()
            if (g != null) for (i in 0 until g.length()) {
                val gx = g.optJSONObject(i) ?: continue
                (groups as MutableList<Group>).add(Group(gx.str("key"), gx.str("url")))
            }
        }
        return Plan(
            id = o.str("id"), name = o.str("name"), url = o.str("url"),
            expires = o.longOf("expires"), used = o.longOf("used"), quota = o.longOf("quota"), groups = groups,
        )
    }

    private fun parseAnswer(o: JSONObject): PortalAnswer {
        val user = o.optJSONObject("user")
        val plans: List<Plan>? = if (o.has("plans") && !o.isNull("plans")) {
            val a = o.optJSONArray("plans") ?: JSONArray()
            val list = mutableListOf<Plan>()
            for (i in 0 until a.length()) a.optJSONObject(i)?.let { list.add(parsePlan(it)) }
            list
        } else null
        val ended = mutableListOf<Ended>()
        o.optJSONArray("ended")?.let { a ->
            for (i in 0 until a.length()) a.optJSONObject(i)?.let { ended.add(Ended.fromJson(it)) }
        }
        return PortalAnswer(
            token = o.str("token"),
            user = user?.str("username") ?: "",
            name = user?.str("name") ?: "",
            avatar = parseAvatar(user?.optJSONObject("avatar")),
            plans = plans,
            orders = o.optJSONArray("orders")?.takeIf { o.has("orders") && !o.isNull("orders") },
            more = o.boolOf("more"),
            order = o.optJSONObject("order")?.takeIf { o.has("order") && !o.isNull("order") },
            ended = ended,
            needOtp = o.boolOf("need_otp"),
            login = o.boolOf("login"),
            error = o.str("error"),
        )
    }
}
