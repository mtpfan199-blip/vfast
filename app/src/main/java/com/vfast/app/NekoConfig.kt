package com.vfast.app

import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.util.Locale

class NekoConfigException(message: String) : Exception(message)

/** Xray configuration, built the way Neko v2ray for Windows builds it (config.go). */
object NekoConfig {
    fun tunnelConfig(servers: List<Server>, s: Settings, tun: Boolean): String {
        val outs = outbounds(servers, s)
        val rules = JSONArray()
        if (s.directApps.isNotEmpty()) {
            // Kept for phones that do not use the VPN builder's own app list.
            rules.put(JSONObject()
                .put("inboundTag", JSONArray().put("tun"))
                .put("process", JSONArray(s.directApps))
                .put("outboundTag", "direct"))
        }
        rules.put(JSONObject().put("inboundTag", JSONArray().put("tun")).put("port", "53").put("outboundTag", "dns-out"))
        val routing = JSONObject().put("domainStrategy", "AsIs")
        val rest = JSONObject().put("network", "tcp,udp")
        if (servers.size > 1) {
            rest.put("balancerTag", "together")
            routing.put("balancers", JSONArray().put(JSONObject()
                .put("tag", "together")
                .put("selector", JSONArray().put(Neko.PROXY_TAG + "-"))
                .put("fallbackTag", outs.getJSONObject(0).getString("tag"))
                .put("strategy", JSONObject().put("type", "roundRobin"))))
        } else {
            rest.put("outboundTag", Neko.PROXY_TAG)
        }
        rules.put(rest)
        routing.put("rules", rules)

        val idle = if (s.keepAlive) 1800 else 300
        val buffer = if (s.boost) 512 else 64

        val inbounds = JSONArray()
        if (tun) {
            inbounds.put(JSONObject()
                .put("tag", "tun")
                .put("protocol", "tun")
                .put("settings", JSONObject()
                    .put("name", "xray0")
                    .put("desc", "Neko v2ray")
                    .put("mtu", 1500)
                    .put("userLevel", 0)))
        }
        if (s.lan) {
            inbounds.put(JSONObject()
                .put("tag", "lan")
                .put("protocol", "mixed")
                .put("listen", "0.0.0.0")
                .put("port", Neko.LAN_PORT)
                .put("settings", JSONObject().put("udp", true)))
        }
        val dns = s.remoteDNS.trim().ifEmpty { Settings().remoteDNS }

        val root = JSONObject()
            .put("log", JSONObject().put("loglevel", "debug"))
            .put("stats", JSONObject())
            .put("policy", JSONObject()
                .put("levels", JSONObject().put("0", JSONObject().put("connIdle", idle).put("bufferSize", buffer)))
                .put("system", JSONObject().put("statsOutboundUplink", true).put("statsOutboundDownlink", true)))
            .put("dns", JSONObject()
                .put("servers", JSONArray().put(dns))
                .put("tag", "dns-module")
                .put("queryStrategy", "UseIPv4")
                .put("serveStale", s.boost))
            .put("inbounds", inbounds)
            .put("outbounds", outs
                .put(JSONObject().put("tag", "dns-out").put("protocol", "dns"))
                .put(JSONObject().put("tag", "direct").put("protocol", "freedom"))
                .put(JSONObject().put("tag", "block").put("protocol", "blackhole")))
            .put("routing", routing)
        if (servers.size > 1) {
            root.put("observatory", JSONObject()
                .put("subjectSelector", JSONArray().put(Neko.PROXY_TAG + "-"))
                .put("probeURL", s.testURL)
                .put("probeInterval", "30s")
                .put("enableConcurrency", true))
        }
        return root.toString()
    }

    /** Only the ways to the servers, to replace them in a running tunnel. */
    fun serversConfig(servers: List<Server>, s: Settings): String =
        JSONObject()
            .put("log", JSONObject().put("loglevel", "warning"))
            .put("outbounds", outbounds(servers, s))
            .toString()

    /** Only the way to one server, for measuring it. Raises with the Neko message when the link cannot be used. */
    fun proxyConfig(server: Server, s: Settings, mux: Boolean): String =
        JSONObject()
            .put("log", JSONObject().put("loglevel", "warning"))
            .put("outbounds", JSONArray().put(outbound(server, s, mux)))
            .toString()

    private fun outbounds(servers: List<Server>, s: Settings): JSONArray {
        val outs = JSONArray()
        for (i in servers.indices) {
            val out = outbound(servers[i], s, s.mux.contains(servers[i].id))
            if (servers.size > 1) out.put("tag", Neko.PROXY_TAG + "-" + (i + 1))
            outs.put(out)
        }
        return outs
    }

    private fun outbound(s: Server, set: Settings, mux: Boolean): JSONObject {
        if (s.opt("plugin").isNotEmpty()) throw NekoConfigException(Neko.ERR_PLUGIN)
        val to = JSONObject().put("address", s.address).put("port", s.port)
        when (s.proto) {
            Neko.VLESS -> {
                to.put("id", s.secret)
                to.put("encryption", s.method)
                val flow = s.opt("flow")
                if (flow.isNotEmpty()) to.put("flow", flow)
            }
            Neko.VMESS -> {
                to.put("id", s.secret)
                to.put("security", s.method)
            }
            Neko.TROJAN -> to.put("password", s.secret)
            Neko.SHADOWSOCKS -> {
                to.put("password", s.secret)
                to.put("method", s.method)
            }
            else -> throw NekoConfigException(Neko.ERR_TRANSPORT)
        }
        if (mux && s.supportsMux()) {
            to.put("multiplex", JSONObject().put("maxInnerConns", 8).put("xudpMaxInnerConns", 8).put("xudpProxyUDP443", "reject"))
        }
        return JSONObject()
            .put("tag", Neko.PROXY_TAG)
            .put("protocol", s.proto)
            .put("settings", to)
            .put("streamSettings", stream(s, set))
    }

    private fun jsonValid(text: String): Any? {
        if (text.isBlank()) return null
        return try {
            val t = JSONTokener(text)
            val v = t.nextValue() ?: return null
            if (v == JSONObject.NULL) return null
            // Reject trailing garbage the way Go's json.Valid does.
            if (t.nextClean() != '\u0000') return null
            v
        } catch (_: Throwable) {
            null
        }
    }

    private fun stream(s: Server, set: Settings): JSONObject {
        val network = s.network()
        val stream = JSONObject().put("network", network).put("security", s.security())
        val path = s.opt("path").ifEmpty { "/" }
        when (network) {
            "tcp" -> if (s.opt("headerType") == "http") {
                stream.put("tcpSettings", JSONObject().put("header", JSONObject()
                    .put("type", "http")
                    .put("request", JSONObject()
                        .put("path", JSONArray(path.split(",")))
                        .put("headers", JSONObject().put("Host", JSONArray(s.opt("host").split(",")))))))
            }
            "ws" -> {
                val ws = JSONObject().put("path", path).put("host", s.opt("host"))
                if (set.keepAlive) ws.put("heartbeatPeriod", 30)
                stream.put("wsSettings", ws)
            }
            "httpupgrade" -> stream.put("httpupgradeSettings", JSONObject().put("path", path).put("host", s.opt("host")))
            "xhttp" -> {
                val xhttp = JSONObject().put("path", path).put("host", s.opt("host"))
                if (s.opt("mode").isNotEmpty()) xhttp.put("mode", s.opt("mode"))
                val extra = jsonValid(s.opt("extra"))
                if (extra != null) xhttp.put("extra", extra)
                stream.put("xhttpSettings", xhttp)
            }
            "grpc" -> stream.put("grpcSettings", JSONObject()
                .put("serviceName", s.opt("serviceName"))
                .put("authority", s.opt("authority"))
                .put("multiMode", s.opt("mode") == "multi")
                .put("idle_timeout", 60)
                .put("health_check_timeout", 20))
            else -> throw NekoConfigException(Neko.ERR_TRANSPORT)
        }

        val fingerprint = s.opt("fp").ifEmpty { "chrome" }
        var spoofed = false
        when (s.security()) {
            "tls" -> {
                val insecure = s.opt("insecure").ifEmpty { s.opt("allowInsecure") }
                if ((insecure == "1" || insecure == "true") && s.opt("pcs").isEmpty() && s.opt("vcn").isEmpty()) {
                    throw NekoConfigException(Neko.ERR_INSECURE)
                }
                val tls = JSONObject().put("serverName", s.serverName()).put("fingerprint", fingerprint)
                if (s.opt("alpn").isNotEmpty()) tls.put("alpn", JSONArray(s.opt("alpn").split(",")))
                if (s.opt("pcs").isNotEmpty()) tls.put("pinnedPeerCertSha256", s.opt("pcs"))
                if (s.opt("vcn").isNotEmpty()) tls.put("verifyPeerCertByName", s.opt("vcn"))
                if (s.opt("ech").isNotEmpty()) tls.put("echConfigList", s.opt("ech"))
                val decoy = decoyName(s, set.autoSpoof)
                spoofed = decoy.isNotEmpty()
                if (spoofed) {
                    tls.put("spoof", decoy)
                    tls.put("spoofMethod", "decoy222")
                    val ttl = s.opt("spoofTTL").toIntOrNull()
                    if (s.opt("spoof").isBlank() && hasPresetAddress(s)) {
                        tls.put("spoofTTL", Neko.PRESET_TTL)
                    } else if (ttl != null && ttl in 1..255 && s.opt("spoof").isNotEmpty()) {
                        tls.put("spoofTTL", ttl)
                    }
                }
                stream.put("tlsSettings", tls)
            }
            "reality" -> {
                val reality = JSONObject()
                    .put("serverName", s.serverName())
                    .put("fingerprint", fingerprint)
                    .put("publicKey", s.opt("pbk"))
                    .put("shortId", s.opt("sid"))
                    .put("spiderX", s.opt("spx"))
                if (s.opt("pqv").isNotEmpty()) reality.put("mldsa65Verify", s.opt("pqv"))
                stream.put("realitySettings", reality)
            }
        }

        if (set.keepAlive) {
            stream.put("sockopt", JSONObject().put("tcpKeepAliveIdle", 30).put("tcpKeepAliveInterval", 10))
        }
        val fm = s.opt("fm")
        val fmValue = jsonValid(fm)
        when {
            fm.isNotEmpty() && fmValue != null -> stream.put("finalmask", fmValue)
            set.fragment && s.security() != "none" && !spoofed -> {
                // REALITY has no plain ClientHello to look for, so its first packets are cut instead.
                val packets = if (s.security() == "reality") "1-3" else "tlshello"
                stream.put("finalmask", JSONObject().put("tcp", JSONArray().put(JSONObject()
                    .put("type", "fragment")
                    .put("settings", JSONObject()
                        .put("packets", packets)
                        .put("length", "50-100")
                        .put("delay", "10-20")
                        .put("maxSplit", "10")))))
            }
        }
        return stream
    }

    /** The decoy domain a server would use, or "" for none. */
    fun spoofName(s: Server, auto: Boolean): String = try {
        decoyName(s, auto)
    } catch (_: Exception) {
        ""
    }

    private fun plainAddress(s: Server): String = s.address.trim().trimEnd('.').lowercase(Locale.US)

    private fun hasPresetAddress(s: Server): Boolean = plainAddress(s) == Neko.PRESET_DOMAIN

    private fun decoyName(s: Server, auto: Boolean): String {
        val own = s.opt("spoof").trim()
        var name = own
        if (name.isEmpty() && s.opt("spoofMethod") != Neko.SPOOF_OFF && (auto || hasPresetAddress(s))) {
            name = plainAddress(s)
        }
        if (name.isEmpty()) return ""
        val mask = jsonValid(s.opt("fm"))
        val hasTcp = mask is JSONObject && mask.optJSONArray("tcp")?.length() ?: 0 > 0
        if (s.security() == "tls" && NekoLink.isDomain(name) && NekoLink.isDomain(s.serverName()) &&
            !name.equals(s.serverName(), ignoreCase = true) && s.opt("alpn") != "h3" && !hasTcp
        ) {
            return name
        }
        if (own.isNotEmpty()) throw NekoConfigException(Neko.ERR_SPOOF)
        return ""
    }
}
