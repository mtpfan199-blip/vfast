package com.vfast.app

import android.content.Context
import libv2ray.CoreCallbackHandler
import libv2ray.CoreController
import libv2ray.Libv2ray

/**
 * One Xray-core instance, driven through the native library. This is the Android side of Neko's
 * engine.go: start, stop, traffic, reachable and measure. The Android core has no in-place outbound
 * Replace, so a replacement restarts the loop on the same tun descriptor; the interface stays up.
 */
object NekoEngine {
    private var controller: CoreController? = null
    private var running = false
    private var inited = false
    private var cachedVersion = ""

    private val callback = object : CoreCallbackHandler {
        override fun onEmitStatus(code: Long, message: String?): Long = 0L
        override fun shutdown(): Long = 0L
        override fun startup(): Long = 0L
    }

    @Synchronized
    fun init(ctx: Context) {
        if (inited) return
        Libv2ray.initCoreEnv(ctx.filesDir.absolutePath, "")
        // Neko allows servers without TLS and encryption before Xray refused them; they are N.T/E.
        Libv2ray.setAllowUnencrypted(true)
        cachedVersion = runCatching { Libv2ray.checkVersionX() }.getOrDefault("")
        inited = true
    }

    fun version(): String = cachedVersion

    @Synchronized
    fun isRunning(): Boolean = running

    @Synchronized
    private fun core(): CoreController {
        controller?.let { return it }
        return Libv2ray.newCoreController(callback).also { controller = it }
    }

    @Synchronized
    fun start(config: String, tunFd: Int) {
        if (running) throw NekoException("already running")
        core().startLoop(config, tunFd)
        running = true
    }

    @Synchronized
    fun stop() {
        val c = controller
        if (c != null) runCatching { c.stopLoop() }
        running = false
    }

    /** Gives the running tunnel another set of outbounds. */
    @Synchronized
    fun restart(config: String, tunFd: Int) {
        if (!running) throw NekoException("not running")
        val c = core()
        c.stopLoop()
        running = false
        try {
            c.startLoop(config, tunFd)
            running = true
        } catch (t: Throwable) {
            throw t
        }
    }

    /** Bytes to and from the proxy outbounds since the last call. The native query resets counters. */
    @Synchronized
    fun trafficChunk(): Pair<Long, Long> {
        if (!running) return 0L to 0L
        val raw = runCatching { controller?.queryAllOutboundTrafficStats() ?: "" }.getOrDefault("")
        if (raw.isEmpty()) return 0L to 0L
        var up = 0L
        var down = 0L
        for (part in raw.split(';')) {
            val fields = part.split(',')
            if (fields.size != 3) continue
            val tag = fields[0]
            if (tag != Neko.PROXY_TAG && !tag.startsWith(Neko.PROXY_TAG + "-")) continue
            val value = fields[2].toLongOrNull() ?: continue
            when (fields[1]) {
                "uplink" -> up += value
                "downlink" -> down += value
            }
        }
        return up to down
    }

    /** True when any of the space separated urls answers through the running tunnel. */
    @Synchronized
    fun reachable(urls: String, timeoutMs: Long): Boolean {
        if (!running) return false
        return runCatching { controller?.reachable(urls, timeoutMs) ?: false }.getOrDefault(false)
    }

    /**
     * Median time in milliseconds of new requests through config, with one warm-up request, or -1.
     * The native helper drops the warm-up and tolerates one failure like Neko's Measure.
     */
    fun measure(config: String, url: String, requests: Int): Long {
        return try {
            Libv2ray.measureConnectDelay(config, url, requests.toLong().coerceAtLeast(1L)).coerceAtLeast(-1L)
        } catch (t: Throwable) {
            NekoLog.coreError("measure: " + (t.message ?: t.javaClass.simpleName))
            -1L
        }
    }

    /** True when the configuration text is a JSON object with outbounds. */
    fun check(config: String): Boolean {
        return try {
            val root = org.json.JSONObject(config)
            root.optJSONArray("outbounds")?.length() ?: 0 > 0
        } catch (_: Throwable) {
            false
        }
    }
}
