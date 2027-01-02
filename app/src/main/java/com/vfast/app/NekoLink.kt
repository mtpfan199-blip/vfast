package com.vfast.app

import android.util.Base64
import org.json.JSONObject
import java.net.URI
import java.net.URLEncoder
import java.util.Locale

/** Link reading and writing, as Neko v2ray does it (link.go, address.go, sublink.go). */
object NekoLink {
    private val domain = Regex("(?i)^([a-z0-9_]([a-z0-9_-]*[a-z0-9_])?\\.)+[a-z]([a-z0-9-]*[a-z0-9])?$")
    private val digits = Regex("^[0-9.]+$")

    // vmess JSON name -> option name
    private val vmessKeys = mapOf(
        "net" to "type", "host" to "host", "path" to "path", "sni" to "sni", "alpn" to "alpn", "fp" to "fp",
        "tls" to "security", "spoof" to "spoof", "spoofMethod" to "spoofMethod", "spoofTTL" to "spoofTTL",
        "pcs" to "pcs", "vcn" to "vcn",
    )

    private val invisible = Regex("[\\u200B-\\u200F\\u202A-\\u202E\\u2060\\u2066-\\u2069\\uFEFF]")
    private val webLink = Regex("(?i)https?://[^\\s\"'<>`]+")
    private val otherApp = Regex("(?i)^([a-z][a-z0-9+.-]*)://(.*)$")
    private val wrappedURL = Regex("(?i)[?&](?:url|link|config)=([^&]+)")
    private val serverLink = Regex("(?i)^(vmess|vless|trojan|ssr?|socks[45]?|wireguard|hysteria2?|hy2|tuic|masque|anytls)://")

    fun isDomain(name: String): Boolean = name.length <= 253 && domain.matches(name)

    fun validPort(port: Int): Boolean = port in 1..65535

    fun decodeBase64(text: String): String? {
        var clean = text.replace("\n", "").replace("\r", "").replace(" ", "").replace("\t", "")
            .replace("=", "").replace("-", "+").replace("_", "/")
        if (clean.isEmpty()) return null
        clean += "=".repeat((4 - clean.length % 4) % 4)
        return try {
            val bytes = Base64.decode(clean, Base64.DEFAULT)
            if (bytes.isEmpty()) return null
            val out = String(bytes, Charsets.UTF_8)
            if (out.toByteArray(Charsets.UTF_8).contentEquals(bytes)) out else null
        } catch (_: Throwable) {
            null
        }
    }

    fun escape(text: String): String = URLEncoder.encode(text, "UTF-8").replace("+", "%20")

    fun unescape(text: String): String {
        if ('%' !in text) return text
        val out = java.io.ByteArrayOutputStream()
        var i = 0
        while (i < text.length) {
            val c = text[i]
            if (c == '%') {
                if (i + 2 >= text.length) return text
                val hi = Character.digit(text[i + 1], 16)
                val lo = Character.digit(text[i + 2], 16)
                if (hi < 0 || lo < 0) return text
                out.write((hi shl 4) or lo)
                i += 3
            } else {
                val bytes = c.toString().toByteArray(Charsets.UTF_8)
                out.write(bytes, 0, bytes.size)
                i++
            }
        }
        return String(out.toByteArray(), Charsets.UTF_8)
    }

    private fun putOption(s: Server, key: String, value: String) {
        s.options[key] = value
    }

    /** Reads every server in a text: links on lines of their own, or all of that in base64. */
    fun parseLinks(text0: String): List<Server> {
        var text = text0
        if (!text.contains("://")) decodeBase64(text)?.let { text = it }
        val found = mutableListOf<Server>()
        for (raw in text.split('\n')) {
            val line = raw.trim()
            if (line.isEmpty()) continue
            val s = parseLink(line) ?: continue
            s.id = Neko.newId()
            s.options.entries.removeAll { it.value.isEmpty() }
            s.name = s.name.trim()
            if (s.name.isEmpty()) s.name = s.address
            found.add(s)
        }
        return found
    }

    private fun parseLink(link: String): Server? {
        val cut = link.split("://", limit = 2)
        if (cut.size != 2) return null
        return when (cut[0].lowercase(Locale.US)) {
            "vless" -> standard(cut[1], Neko.VLESS)
            "trojan" -> standard(cut[1], Neko.TROJAN)
            "vmess" -> vmess(cut[1])
            "ss" -> shadowsocks(cut[1])
            else -> null
        }
    }

    private class Parsed(val s: Server, val user: String, val ok: Boolean)

    /** Takes a link apart by hand, because names and paths in real links often contain characters Uri refuses. */
    private fun split(text0: String): Parsed {
        var text = text0
        val hash = text.indexOf('#')
        val name = if (hash >= 0) text.substring(hash + 1) else ""
        if (hash >= 0) text = text.substring(0, hash)
        val q = text.indexOf('?')
        val query = if (q >= 0) text.substring(q + 1) else ""
        if (q >= 0) text = text.substring(0, q)
        val s = Server(name = unescape(name))
        if (query.isNotEmpty()) {
            for (pair in query.split('&')) {
                val eq = pair.indexOf('=')
                if (eq < 0) continue
                s.options[unescape(pair.substring(0, eq))] = unescape(pair.substring(eq + 1))
            }
        }
        var user = ""
        val at = text.lastIndexOf('@')
        if (at >= 0) {
            user = unescape(text.substring(0, at))
            text = text.substring(at + 1)
        }
        text = text.trimEnd('/')
        val colon = text.lastIndexOf(':')
        if (colon < 1) return Parsed(s, "", false)
        val port = text.substring(colon + 1).toIntOrNull()
        s.address = text.substring(0, colon).trim('[', ']')
        s.port = port ?: 0
        return Parsed(s, user, port != null && validPort(port) && s.address.isNotEmpty())
    }

    private fun standard(text: String, proto: String): Server? {
        val p = split(text)
        if (!p.ok || p.user.isEmpty()) return null
        val s = p.s
        s.proto = proto
        s.secret = p.user
        s.method = s.opt("encryption")
        s.options.remove("encryption")
        if (s.method.isEmpty()) s.method = "none"
        if (proto == Neko.TROJAN && s.opt("security").isEmpty()) s.options["security"] = "tls"
        return s
    }

    private fun shadowsocks(text0: String): Server? {
        var text = text0
        if (!text.contains("@")) {
            // The older form has everything before the name in base64.
            val hash = text.indexOf('#')
            val body = if (hash >= 0) text.substring(0, hash) else text
            val name = if (hash >= 0) text.substring(hash + 1) else ""
            val plain = decodeBase64(body) ?: return null
            val at = plain.lastIndexOf('@')
            if (at < 0) return null
            text = escape(plain.substring(0, at)) + plain.substring(at) + "#" + name
        }
        val p = split(text)
        var user = p.user
        if (!user.contains(":")) user = decodeBase64(user) ?: ""
        val colon = user.indexOf(':')
        if (colon < 0) return null
        val s = p.s
        s.proto = Neko.SHADOWSOCKS
        s.method = user.substring(0, colon)
        s.secret = user.substring(colon + 1)
        return if (p.ok) s else null
    }

    private fun vmess(text: String): Server? {
        val plain = decodeBase64(text)
        if (plain != null) {
            try {
                val o = JSONObject(plain)
                fun value(key: String): String {
                    if (!o.has(key) || o.isNull(key)) return ""
                    return when (val v = o.opt(key)) {
                        is String -> v
                        is Number -> {
                            val d = v.toDouble()
                            if (d == Math.floor(d) && !d.isInfinite()) d.toLong().toString() else d.toString()
                        }
                        else -> ""
                    }
                }
                val port = value("port").trim().toIntOrNull() ?: 0
                val s = Server(
                    name = value("ps"), proto = Neko.VMESS, address = value("add"), port = port,
                    secret = value("id"), method = value("scy"),
                )
                if (s.method.isEmpty()) s.method = "auto"
                for ((from, to) in vmessKeys) putOption(s, to, value(from))
                when (s.network()) {
                    "grpc" -> {
                        s.options["serviceName"] = value("path")
                        s.options["authority"] = value("host")
                        s.options["mode"] = value("type")
                        s.options["path"] = ""
                        s.options["host"] = ""
                    }
                    "xhttp" -> s.options["mode"] = value("type")
                    else -> s.options["headerType"] = value("type")
                }
                return if (validPort(port) && s.address.isNotEmpty() && s.secret.isNotEmpty()) s else null
            } catch (_: Throwable) {
                // fall through to the standard form some panels write
            }
        }
        val s = standard(text, Neko.VMESS) ?: return null
        if (s.method == "none") s.method = "auto"
        return s
    }

    /** Share link of a server. */
    fun link(s: Server): String {
        val options = LinkedHashMap(s.options)
        var scheme = s.proto
        var user = escape(s.secret)
        when (s.proto) {
            Neko.VLESS -> options["encryption"] = s.method
            Neko.SHADOWSOCKS -> {
                scheme = "ss"
                user = Base64.encodeToString((s.method + ":" + s.secret).toByteArray(Charsets.UTF_8), Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
            }
            Neko.VMESS -> return vmessLink(s)
        }
        val host = if (s.address.contains(":")) "[" + s.address + "]" else s.address
        val query = options.keys.sorted().filter { options[it]!!.isNotEmpty() }.joinToString("&") { key ->
            key + "=" + escape(options[key]!!)
        }
        var out = "$scheme://$user@$host:${s.port}"
        if (query.isNotEmpty()) out += "?$query"
        return out + "#" + escape(s.name)
    }

    private fun vmessLink(s: Server): String {
        val o = JSONObject()
        o.put("v", "2")
        o.put("ps", s.name)
        o.put("add", s.address)
        o.put("port", s.port.toString())
        o.put("id", s.secret)
        o.put("aid", "0")
        o.put("scy", s.method)
        for ((to, from) in vmessKeys) {
            val v = s.opt(from)
            if (v.isNotEmpty()) o.put(to, v)
        }
        o.put("net", s.network())
        o.put("type", s.opt("headerType"))
        when (s.network()) {
            "grpc" -> {
                o.put("path", s.opt("serviceName"))
                o.put("host", s.opt("authority"))
                o.put("type", s.opt("mode"))
            }
            "xhttp" -> o.put("type", s.opt("mode"))
        }
        val raw = o.toString().toByteArray(Charsets.UTF_8)
        return "vmess://" + Base64.encodeToString(raw, Base64.NO_WRAP)
    }

    /** The address to store for what the user typed, or null when it is neither a domain nor an IP. */
    fun parseAddress(input: String): String? {
        val text = input.trim().trimEnd('.')
        var bare = text
        if (text.startsWith("[") && text.endsWith("]")) bare = text.substring(1, text.length - 1)
        if (isIp(bare)) return bare
        return if (bare == text && bare.length <= 253 && domain.matches(bare) && !digits.matches(bare)) bare else null
    }

    private fun isIp(text: String): Boolean {
        if (text.isEmpty()) return false
        if (text.contains(':')) {
            // Only hex digits and separators, so the lookup never touches DNS.
            if (text.contains('%') || !Regex("^[0-9a-fA-F:.]+$").matches(text)) return false
            return try {
                java.net.InetAddress.getByName(text).hostAddress?.contains(':') == true
            } catch (_: Throwable) {
                false
            }
        }
        val parts = text.split('.')
        if (parts.size != 4) return false
        return parts.all { p -> p.isNotEmpty() && p.length <= 3 && p.all { it.isDigit() } && (p.toIntOrNull() ?: 999) <= 255 }
    }

    /** Finds the address of a subscription in a text: bare, in a sentence, or wrapped for another app. */
    fun findSubscription(text0: String): Pair<String, String>? {
        val text = invisible.replace(text0, "").trim()
        if (text.startsWith("{") || text.startsWith("[")) return null
        for (rawLine in text.split('\n')) {
            val line = rawLine.trim()
            if (line.isEmpty() || serverLink.containsMatchIn(line)) continue
            var link = ""
            var name = ""
            val m = webLink.find(line)
            if (m != null && m.range.first == 0) {
                val cut = line.split("#", limit = 2)
                link = webLink.find(cut[0])?.value ?: ""
                name = cut.getOrElse(1) { "" }
            } else if (otherApp.matches(line)) {
                val rest = otherApp.matchEntire(line)!!.groupValues[2]
                val res = unwrap(rest)
                link = res.first
                name = res.second
            } else {
                val w = (m?.value ?: "").trimEnd('.', ',', ';', ')', ']')
                val cut = w.split("#", limit = 2)
                link = cut[0]
                name = cut.getOrElse(1) { "" }
            }
            if (link.isNotEmpty()) {
                val host = hostOf(link)
                if (host != null) {
                    val n = unescape(name).trim()
                    return link to (if (n.isNotEmpty()) n else (URI(link).host ?: host))
                }
            }
        }
        return null
    }

    private fun hostOf(link: String): String? = try {
        URI(link).host?.takeIf { it.isNotEmpty() }
    } catch (_: Throwable) {
        null
    }

    private fun unwrap(rest0: String): Pair<String, String> {
        val hash = rest0.indexOf('#')
        var rest = if (hash >= 0) rest0.substring(0, hash) else rest0
        var name = if (hash >= 0) rest0.substring(hash + 1) else ""
        var inner = rest
        val at = wrappedURL.find(rest)
        if (at != null) {
            val g = at.groups[1]!!
            inner = rest.substring(g.range.first)
            if (!webLink.containsMatchIn(inner)) inner = g.value
        }
        var link = ""
        for (plain in listOf(inner, unescape(inner))) {
            link = webLink.find(plain)?.value ?: ""
            if (link.isNotEmpty()) break
        }
        if (link.isEmpty()) {
            val plain = decodeBase64(inner) ?: ""
            link = webLink.find(plain)?.value ?: ""
        }
        val cut = link.split("#", limit = 2)
        link = cut[0]
        if (cut.size > 1 && cut[1].isNotEmpty()) name = cut[1]
        return link to name
    }
}
