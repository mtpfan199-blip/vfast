package com.vfast.app

import android.content.Context
import android.net.Uri
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLDecoder

data class Profile(
    val id: String,
    val name: String,
    val protocol: String,
    val address: String,
    val port: Int,
    val uuid: String = "",
    val flow: String = "",
    val password: String = "",
    val method: String = "",
    val network: String = "tcp",
    val security: String = "none",
    val path: String = "",
    val host: String = "",
    val sni: String = "",
    val alpn: String = "",
    val fingerprint: String = "chrome",
    val alterId: Int = 0,
) {
    fun subtitle(): String = "$protocol · $address:$port"

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id); put("name", name); put("protocol", protocol)
        put("address", address); put("port", port); put("uuid", uuid)
        put("flow", flow); put("password", password); put("method", method)
        put("network", network); put("security", security); put("path", path)
        put("host", host); put("sni", sni); put("alpn", alpn)
        put("fingerprint", fingerprint); put("alterId", alterId)
    }

    companion object {
        fun fromJson(o: JSONObject) = Profile(
            id = o.optString("id"),
            name = o.optString("name"),
            protocol = o.optString("protocol"),
            address = o.optString("address"),
            port = o.optInt("port"),
            uuid = o.optString("uuid"),
            flow = o.optString("flow"),
            password = o.optString("password"),
            method = o.optString("method"),
            network = o.optString("network", "tcp"),
            security = o.optString("security", "none"),
            path = o.optString("path"),
            host = o.optString("host"),
            sni = o.optString("sni"),
            alpn = o.optString("alpn"),
            fingerprint = o.optString("fingerprint", "chrome"),
            alterId = o.optInt("alterId", 0),
        )
    }
}

object ProfileStore {
    private const val PREFS = "vfast"
    private const val KEY_LIST = "profiles"
    private const val KEY_SELECTED = "selected"
    private const val KEY_SUB_URL = "sub_url"
    private const val KEY_SUB_TS = "sub_ts"
    private const val KEY_AUTO_MOBILE = "auto_mobile"
    private const val KEY_AUTO_WIFI = "auto_wifi"
    private const val KEY_LAN_SHARE = "lan_share"

    fun load(ctx: Context): List<Profile> {
        val raw = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_LIST, "[]") ?: "[]"
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { Profile.fromJson(arr.getJSONObject(it)) }
        }.getOrDefault(emptyList())
    }

    fun save(ctx: Context, list: List<Profile>) {
        val arr = JSONArray()
        list.forEach { arr.put(it.toJson()) }
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_LIST, arr.toString()).apply()
    }

    fun selected(ctx: Context): String =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_SELECTED, "") ?: ""

    fun select(ctx: Context, id: String) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_SELECTED, id).apply()
    }

    fun subscriptionUrl(ctx: Context): String =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_SUB_URL, "") ?: ""

    fun subscriptionUpdatedAt(ctx: Context): Long =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getLong(KEY_SUB_TS, 0L)

    fun saveSubscription(ctx: Context, url: String) {
        val e = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
        if (url.isBlank()) e.remove(KEY_SUB_URL) else e.putString(KEY_SUB_URL, url)
        e.putLong(KEY_SUB_TS, System.currentTimeMillis()).apply()
    }

    fun autoMobile(ctx: Context): Boolean = prefs(ctx).getBoolean(KEY_AUTO_MOBILE, false)
    fun autoWifi(ctx: Context): Boolean = prefs(ctx).getBoolean(KEY_AUTO_WIFI, false)
    fun lanShare(ctx: Context): Boolean = prefs(ctx).getBoolean(KEY_LAN_SHARE, false)

    fun setAutoMobile(ctx: Context, on: Boolean) {
        prefs(ctx).edit().putBoolean(KEY_AUTO_MOBILE, on).apply()
        AutoConnectService.sync(ctx)
    }

    fun setAutoWifi(ctx: Context, on: Boolean) {
        prefs(ctx).edit().putBoolean(KEY_AUTO_WIFI, on).apply()
        AutoConnectService.sync(ctx)
    }

    fun setLanShare(ctx: Context, on: Boolean) = prefs(ctx).edit().putBoolean(KEY_LAN_SHARE, on).apply()

    private fun prefs(ctx: Context) = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}

object LinkParser {

    fun parse(link: String): Profile {
        val s = link.trim()
        return when {
            s.startsWith("vless://", true) -> parseVless(s)
            s.startsWith("vmess://", true) -> parseVmess(s)
            s.startsWith("trojan://", true) -> parseTrojan(s)
            s.startsWith("ss://", true) -> parseShadowsocks(s)
            else -> throw IllegalArgumentException("Link không hỗ trợ (cần vless, vmess, trojan hoặc ss)")
        }
    }

    /** Subscription bodies are either a base64 blob or newline-separated links. */
    fun parseBulk(body: String): List<Profile> {
        val text = body.trim()
        if (text.isEmpty()) throw IllegalArgumentException("Nội dung đăng ký trống")
        val plain = if (text.contains("://")) text else runCatching { decodeBase64(text) }.getOrNull() ?: text
        val links = plain.split('\n', '\r')
            .map { it.trim() }
            .filter { it.contains("://") }
        if (links.isEmpty()) throw IllegalArgumentException("Không tìm thấy link nào trong nội dung")
        val out = ArrayList<Profile>()
        for (l in links) {
            runCatching { out.add(parse(l)) }
        }
        if (out.isEmpty()) throw IllegalArgumentException("Có link nhưng không parse được")
        return out
    }

    private fun query(uri: Uri): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        val q = uri.encodedQuery ?: return out
        for (pair in q.split("&")) {
            val i = pair.indexOf('=')
            if (i <= 0) continue
            val k = pair.substring(0, i)
            val v = runCatching { URLDecoder.decode(pair.substring(i + 1), "UTF-8") }.getOrDefault("")
            out[k] = v
        }
        return out
    }

    private fun label(uri: Uri, fallback: String): String {
        val n = uri.fragment?.let { runCatching { URLDecoder.decode(it, "UTF-8") }.getOrDefault(it) }
        return if (!n.isNullOrBlank()) n else fallback
    }

    private fun parseVless(s: String): Profile {
        val uri = Uri.parse(s)
        val host = uri.host ?: throw IllegalArgumentException("Thiếu địa chỉ máy chủ")
        val port = uri.port.takeIf { it > 0 } ?: throw IllegalArgumentException("Thiếu cổng")
        val uuid = uri.userInfo ?: throw IllegalArgumentException("Thiếu UUID")
        val q = query(uri)
        val type = q["type"]?.lowercase() ?: "tcp"
        val security = q["security"]?.lowercase() ?: "none"
        return Profile(
            id = java.util.UUID.randomUUID().toString(),
            name = label(uri, host),
            protocol = "vless",
            address = host,
            port = port,
            uuid = uuid,
            flow = q["flow"] ?: "",
            network = type,
            security = security,
            path = q["path"] ?: "",
            host = q["host"] ?: "",
            sni = q["sni"] ?: q["peer"] ?: "",
            alpn = q["alpn"] ?: "",
            fingerprint = q["fp"]?.takeIf { it.isNotBlank() } ?: "chrome",
        )
    }

    private fun parseVmess(s: String): Profile {
        val body = s.removePrefix("vmess://").substringBefore('#').trim()
        val decoded = decodeBase64(body)
        val o = JSONObject(decoded)
        val host = o.optString("add")
        val port = o.optString("port").toIntOrNull() ?: o.optInt("port", 0)
        if (host.isBlank() || port <= 0) throw IllegalArgumentException("VMess thiếu add/port")
        return Profile(
            id = java.util.UUID.randomUUID().toString(),
            name = o.optString("ps").ifBlank { host },
            protocol = "vmess",
            address = host,
            port = port,
            uuid = o.optString("id"),
            network = o.optString("net", "tcp").ifBlank { "tcp" },
            security = o.optString("tls", "none").ifBlank { "none" },
            path = o.optString("path"),
            host = o.optString("host"),
            sni = o.optString("sni"),
            alpn = o.optString("alpn"),
            fingerprint = o.optString("fp").ifBlank { "chrome" },
            alterId = o.optString("aid", "0").toIntOrNull() ?: 0,
        )
    }

    private fun parseTrojan(s: String): Profile {
        val uri = Uri.parse(s)
        val host = uri.host ?: throw IllegalArgumentException("Thiếu địa chỉ máy chủ")
        val port = uri.port.takeIf { it > 0 } ?: 443
        val password = uri.userInfo ?: throw IllegalArgumentException("Thiếu mật khẩu")
        val q = query(uri)
        return Profile(
            id = java.util.UUID.randomUUID().toString(),
            name = label(uri, host),
            protocol = "trojan",
            address = host,
            port = port,
            password = password,
            network = q["type"]?.lowercase() ?: "tcp",
            security = q["security"]?.lowercase() ?: "tls",
            path = q["path"] ?: "",
            host = q["host"] ?: "",
            sni = q["sni"] ?: q["peer"] ?: "",
            alpn = q["alpn"] ?: "",
            fingerprint = q["fp"]?.takeIf { it.isNotBlank() } ?: "chrome",
        )
    }

    private fun parseShadowsocks(s: String): Profile {
        val raw = s.removePrefix("ss://")
        val uri = Uri.parse(s)
        val frag = label(uri, "")
        val beforeQuery = raw.substringBefore('?').substringBefore('#')
        val at = beforeQuery.lastIndexOf('@')
        val method: String
        val password: String
        val hostPort: String
        if (at > 0) {
            val userPart = decodeBase64(beforeQuery.substring(0, at))
            val sep = userPart.indexOf(':')
            if (sep <= 0) throw IllegalArgumentException("SS userinfo sai")
            method = userPart.substring(0, sep)
            password = userPart.substring(sep + 1)
            hostPort = beforeQuery.substring(at + 1)
        } else {
            val full = decodeBase64(beforeQuery)
            val at2 = full.lastIndexOf('@')
            if (at2 <= 0) throw IllegalArgumentException("SS link sai")
            val userPart = full.substring(0, at2)
            val sep = userPart.indexOf(':')
            method = userPart.substring(0, sep)
            password = userPart.substring(sep + 1)
            hostPort = full.substring(at2 + 1)
        }
        val colon = hostPort.lastIndexOf(':')
        val host = hostPort.substring(0, colon).trim('[', ']')
        val port = hostPort.substring(colon + 1).toIntOrNull() ?: throw IllegalArgumentException("SS thiếu cổng")
        return Profile(
            id = java.util.UUID.randomUUID().toString(),
            name = frag.ifBlank { host },
            protocol = "shadowsocks",
            address = host,
            port = port,
            password = password,
            method = method,
        )
    }

    private fun decodeBase64(input: String): String {
        val clean = input.trim().replace('-', '+').replace('_', '/')
        val padded = clean + "=".repeat((4 - clean.length % 4) % 4)
        return String(Base64.decode(padded, Base64.DEFAULT), Charsets.UTF_8)
    }
}
