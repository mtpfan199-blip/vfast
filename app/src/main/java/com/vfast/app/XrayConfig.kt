package com.vfast.app

import org.json.JSONArray
import org.json.JSONObject

object XrayConfig {

    fun build(p: Profile, lanShare: Boolean = false): String {
        val root = JSONObject()
        root.put("stats", JSONObject())
        root.put("log", JSONObject().put("loglevel", "warning"))

        root.put("policy", JSONObject()
            .put("levels", JSONObject().put("8", JSONObject()
                .put("handshake", 4)
                .put("connIdle", 300)
                .put("uplinkOnly", 1)
                .put("downlinkOnly", 1)))
            .put("system", JSONObject()
                .put("statsOutboundUplink", true)
                .put("statsOutboundDownlink", true)))

        val inbound = JSONObject()
            .put("tag", "tun")
            .put("protocol", "tun")
            .put("settings", JSONObject()
                .put("name", "xray0")
                .put("MTU", 1500)
                .put("userLevel", 8))
            .put("sniffing", JSONObject()
                .put("enabled", true)
                .put("destOverride", JSONArray(listOf("http", "tls", "quic"))))
        val inbounds = JSONArray().put(inbound)
        if (lanShare) {
            inbounds.put(JSONObject()
                .put("tag", "lan-socks")
                .put("listen", "0.0.0.0")
                .put("port", 10808)
                .put("protocol", "socks")
                .put("settings", JSONObject()
                    .put("auth", "noauth")
                    .put("udp", true)
                    .put("userLevel", 8))
                .put("sniffing", JSONObject()
                    .put("enabled", true)
                    .put("destOverride", JSONArray(listOf("http", "tls", "quic")))))
        }
        root.put("inbounds", inbounds)

        val outbounds = JSONArray()
        outbounds.put(proxyOutbound(p))
        outbounds.put(JSONObject()
            .put("tag", "direct")
            .put("protocol", "freedom")
            .put("streamSettings", JSONObject()
                .put("sockopt", JSONObject().put("domainStrategy", "UseIP"))))
        outbounds.put(JSONObject()
            .put("tag", "block")
            .put("protocol", "blackhole"))
        outbounds.put(JSONObject()
            .put("tag", "dns-out")
            .put("protocol", "dns"))
        root.put("outbounds", outbounds)

        val rules = JSONArray()
        // Android sends every app's DNS to the tun; Xray must answer it internally.
        // v2rayNG does the same with inboundTag tun + port 53 -> dns-out.
        rules.put(JSONObject()
            .put("type", "field")
            .put("inboundTag", JSONArray(listOf("tun")))
            .put("port", "53")
            .put("outboundTag", "dns-out"))
        if (lanShare) {
            rules.put(JSONObject()
                .put("type", "field")
                .put("inboundTag", JSONArray(listOf("lan-socks")))
                .put("port", "53")
                .put("outboundTag", "dns-out"))
        }
        // Queries made by the DNS module itself must leave through the proxy.
        rules.put(JSONObject()
            .put("type", "field")
            .put("inboundTag", JSONArray(listOf("dns-module")))
            .put("outboundTag", "proxy"))
        rules.put(JSONObject()
            .put("type", "field")
            .put("ip", JSONArray(listOf(
                "10.0.0.0/8", "172.16.0.0/12", "192.168.0.0/16",
                "127.0.0.0/8", "169.254.0.0/16", "::1/128",
                "fc00::/7", "fe80::/10")))
            .put("outboundTag", "direct"))
        root.put("routing", JSONObject()
            .put("domainStrategy", "AsIs")
            .put("rules", rules))

        // DoH over the proxy avoids relying on UDP/53 support in the server.
        // Host mappings keep DoH bootstrapping from recursing into this resolver.
        val hosts = JSONObject()
            .put("cloudflare-dns.com", JSONArray(listOf(
                "104.16.248.249", "104.16.249.249",
                "2606:4700::6810:f8f9", "2606:4700::6810:f9f9")))
            .put("dns.cloudflare.com", JSONArray(listOf(
                "162.159.61.8", "172.64.41.8",
                "2a06:98c1:52::8", "2803:f800:53::8")))
        root.put("dns", JSONObject()
            .put("tag", "dns-module")
            .put("hosts", hosts)
            .put("servers", JSONArray(listOf(
                "https://cloudflare-dns.com/dns-query",
                "tcp://1.1.1.1"))))
        return root.toString()
    }

    private fun streamSettings(p: Profile): JSONObject {
        val net = when (p.network) {
            "ws", "websocket" -> "ws"
            "httpupgrade" -> "httpupgrade"
            "grpc", "gun" -> "grpc"
            "h2", "http" -> "h2"
            "kcp" -> "kcp"
            else -> "tcp"
        }
        val st = JSONObject().put("network", net)

        when {
            p.security == "tls" || p.protocol == "trojan" -> {
                val tls = JSONObject()
                    .put("serverName", p.sni.ifBlank { p.host.ifBlank { p.address } })
                    .put("allowInsecure", false)
                    .put("fingerprint", p.fingerprint.ifBlank { "chrome" })
                val alpn = when (net) {
                    // WebSocket is HTTP/1.1; offering h2 makes Cloudflare answer with
                    // an HTTP/2 SETTINGS frame and the WS handshake dies.
                    "ws", "httpupgrade" -> listOf("http/1.1")
                    else -> p.alpn.split(",").map { it.trim() }.filter { it.isNotEmpty() }
                }
                if (alpn.isNotEmpty()) tls.put("alpn", JSONArray(alpn))
                st.put("security", "tls").put("tlsSettings", tls)
            }
            p.security == "reality" -> {
                st.put("security", "reality")
                st.put("realitySettings", JSONObject()
                    .put("serverName", p.sni)
                    .put("fingerprint", p.fingerprint.ifBlank { "chrome" })
                    .put("show", false))
            }
            else -> st.put("security", "none")
        }

        when (net) {
            "ws" -> {
                val ws = JSONObject().put("path", p.path.ifBlank { "/" })
                if (p.host.isNotBlank()) ws.put("host", p.host)
                st.put("wsSettings", ws)
            }
            "httpupgrade" -> {
                val hu = JSONObject().put("path", p.path.ifBlank { "/" })
                if (p.host.isNotBlank()) hu.put("host", p.host)
                st.put("httpupgradeSettings", hu)
            }
            "grpc" -> st.put("grpcSettings", JSONObject().put("serviceName", p.path))
            "h2" -> {
                val h2 = JSONObject().put("path", p.path.ifBlank { "/" })
                if (p.host.isNotBlank()) h2.put("host", JSONArray(listOf(p.host)))
                st.put("httpSettings", h2)
            }
        }

        if (p.host.isNotBlank() && net == "tcp") {
            // Header camouflage is uncommon in modern links; keep TCP plain when no path is given.
        }
        return st
    }

    private fun proxyOutbound(p: Profile): JSONObject {
        val ob = JSONObject().put("tag", "proxy")
        when (p.protocol) {
            "vless" -> {
                // Xray >= 26.12 takes outbound fields flat instead of vnext/users.
                val settings = JSONObject()
                    .put("address", p.address)
                    .put("port", p.port)
                    .put("id", p.uuid)
                    .put("encryption", "none")
                if (p.flow.isNotBlank()) settings.put("flow", p.flow)
                ob.put("protocol", "vless").put("settings", settings)
            }
            "vmess" -> {
                ob.put("protocol", "vmess")
                ob.put("settings", JSONObject()
                    .put("address", p.address)
                    .put("port", p.port)
                    .put("id", p.uuid)
                    .put("alterId", p.alterId)
                    .put("security", "auto")
                    .put("level", 8))
            }
            "trojan" -> {
                ob.put("protocol", "trojan")
                ob.put("settings", JSONObject()
                    .put("address", p.address)
                    .put("port", p.port)
                    .put("password", p.password))
            }
            "shadowsocks" -> {
                ob.put("protocol", "shadowsocks")
                ob.put("settings", JSONObject()
                    .put("address", p.address)
                    .put("port", p.port)
                    .put("method", p.method)
                    .put("password", p.password))
            }
            else -> throw IllegalArgumentException("Giao thức chưa hỗ trợ: ${p.protocol}")
        }
        ob.put("streamSettings", streamSettings(p))
        return ob
    }
}
