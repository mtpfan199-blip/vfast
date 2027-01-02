package com.vfast.app

import android.content.ComponentName
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.net.VpnService
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.Settings as AndroidSettings
import android.util.Base64
import androidx.core.content.FileProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.File
import java.net.NetworkInterface
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.max
import kotlin.math.min

data class ServerView(
    val server: Server = Server(),
    val summary: String = "",
    val decoy: String = "",
    val plain: Boolean = false,
    val delay: Long? = null,
)

data class Traffic(val up: Long = 0, val down: Long = 0, val sent: Long = 0, val received: Long = 0)

data class OrdersState(
    val user: String = "",
    val list: List<JSONObject>? = null,
    val more: Boolean = false,
    val loading: Boolean = false,
    val problem: String = "",
)

data class UiState(
    val servers: List<ServerView> = emptyList(),
    val subscriptions: List<Subscription> = emptyList(),
    val selected: String = "",
    val settings: Settings = Settings(),
    val status: String = Neko.STATUS_OFF,
    val message: String = "",
    val autostart: Boolean = false,
    val version: String = Neko.VERSION,
    val core: String = "",
    val lanAddress: String = "",
    val account: AccountView? = null,
    val since: Long = 0L,
    val update: Release? = null,
    val measuring: Boolean = false,
    val tuned: String = "",
)

data class Toast(val id: Long = 0, val text: String = "")

/** The tunnel's own health check, ported from internal/neko/stall.go. */
private class Stall {
    private var sent = 0L
    private var received = 0L
    private var silentSince = 0L
    private var failures = 0
    private var notBefore = 0L

    fun inTrouble(): Boolean = failures > 0

    fun step(sent: Long, received: Long, now: Long, suspicious: Boolean): Boolean {
        val answered = received > this.received
        val asked = sent > this.sent
        this.sent = sent
        this.received = received
        if (inTrouble()) return now >= notBefore
        if (answered) {
            silentSince = 0L
        } else if (asked && silentSince == 0L) {
            silentSince = now
        }
        return suspicious || (silentSince != 0L && now - silentSince >= PATIENCE)
    }

    fun finished(answered: Boolean, now: Long): Boolean {
        silentSince = 0L
        if (answered) {
            failures = 0
            notBefore = 0L
            return false
        }
        failures++
        notBefore = now + PAUSES[min(failures, PAUSES.size - 1)]
        return true
    }

    companion object {
        const val PATIENCE = 9_000L
        val PAUSES = longArrayOf(0L, 8_000L, 15_000L, 30_000L, 60_000L, 120_000L)
    }
}

/**
 * The part of VFast below the screen, ported from Neko v2ray's windows/app.go and account.go.
 * One AppState owns the data file, the tunnel, the account and the updates; Compose reads flows.
 */
object AppState {
    lateinit var app: Context
        private set

    @Volatile
    private var initialized = false

    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val work = Mutex()
    private val portal = Mutex()
    private val dataLock = Any()

    private var data = Data()
    private var status = Neko.STATUS_OFF
    private var message = ""
    private val delays = HashMap<String, Long>()
    private var runningKey = ""
    private var since = 0L
    private var release: Release? = null
    private var accountError = ""
    private var asked = 0L
    private var measured = 0
    private var tunedText = ""
    private var watchJob: Job? = null
    private var sentTotal = 0L
    private var receivedTotal = 0L
    private var autostartOn = false
    private var lanIp = ""
    private var autoTried = false

    @Volatile
    var visible = true

    private val toastIds = AtomicLong(0)

    val state = MutableStateFlow(UiState())
    val traffic = MutableStateFlow(Traffic())
    val ordersState = MutableStateFlow(OrdersState())
    val toast = MutableStateFlow(Toast())
    val download = MutableStateFlow(-1)
    val picture = MutableStateFlow<ByteArray?>(null)
    val avatar = MutableStateFlow<ByteArray?>(null)
    val veilPreview = MutableStateFlow<Int?>(null)
    val dialog = MutableStateFlow<Dlg?>(null)
    val guideDue = MutableStateFlow(false)
    val view = MutableStateFlow("home")
    val consent = MutableStateFlow<Intent?>(null)
    val logs = NekoLog.view

    private const val AVATAR_FILE = "avatar"
    private const val BACKGROUND_FILE = "background.jpg"
    private const val LATER_FILE = "later.txt"

    // ---------------------------------------------------------------- start up

    fun init(ctx: Context) {
        if (initialized) return
        synchronized(this) {
            if (initialized) return
            app = ctx.applicationContext
            NekoLog.init(app.filesDir)
            data = NekoStore.loadData(app)
            NekoEngine.init(app)
            NekoLog.markNow()
            autostartOn = readAutostart()
            lanIp = lanAddress()
            picture.value = readFile(File(app.filesDir, BACKGROUND_FILE))
            avatar.value = readFile(File(app.filesDir, AVATAR_FILE))
            initialized = true
        }
        publish()
        val tour = state.value.settings.tour
        if (tour.isEmpty()) guideDue.value = true
        scope.launch { watchReleases() }
        scope.launch { keepInStep() }
    }

    private fun readFile(f: File): ByteArray? = runCatching { if (f.exists()) f.readBytes() else null }.getOrNull()

    fun openDialog(d: Dlg?) {
        dialog.value = d
    }

    fun closeDialog() {
        dialog.value = null
    }

    fun toast(text: String) {
        toast.value = Toast(toastIds.incrementAndGet(), text)
    }

    fun play(name: String) {
        if (!initialized) return
        NekoSound.play(app, name, state.value.settings.sounds)
    }

    /** Runs an action the way app.js's attempt() does: one sound and one toast on failure. */
    suspend fun attempt(done: String? = null, block: suspend () -> Unit): Boolean {
        return try {
            block()
            play("success")
            if (done != null) toast(done)
            true
        } catch (t: Throwable) {
            play("error")
            toast(t.message ?: "Có lỗi xảy ra.")
            false
        }
    }

    private fun asNeko(t: Throwable): NekoException =
        if (t is NekoException) t else NekoException(t.message ?: "Có lỗi xảy ra.")

    // ---------------------------------------------------------------- state

    private fun accountViewLocked(): AccountView? {
        val a = data.account ?: return null
        return AccountView(
            user = a.user,
            name = a.name,
            syncedMs = a.syncedMs(),
            ended = a.token.isEmpty(),
            message = accountError,
            seed = a.avatar.seed,
            image = a.avatar.image,
            link = a.avatar.link,
            cat = a.avatar.cat,
            unusable = a.unusable.map { it.copy() },
        )
    }

    fun publish() {
        val snap: UiState
        synchronized(dataLock) {
            val views = data.servers.map { s ->
                ServerView(
                    server = s.deepCopy(),
                    summary = s.summary(),
                    decoy = NekoConfig.spoofName(s, data.settings.autoSpoof),
                    plain = s.plain(),
                    delay = delays[s.id],
                )
            }
            snap = UiState(
                servers = views,
                subscriptions = data.subscriptions.map { it.copy() },
                selected = data.selected,
                settings = data.settings.deepCopy(),
                status = status,
                message = message,
                autostart = autostartOn,
                version = Neko.VERSION,
                core = NekoEngine.version(),
                lanAddress = lanIp,
                account = accountViewLocked(),
                since = since,
                update = release,
                measuring = measured > 0,
                tuned = tunedText,
            )
        }
        state.value = snap
        val user = snap.account?.user ?: ""
        if (ordersState.value.user != user) ordersState.value = OrdersState()
    }

    private fun setStatus(next: String, problem: String?) {
        val was = status
        synchronized(dataLock) {
            status = next
            message = problem ?: ""
        }
        publish()
        VFastService.active?.updateNotification(notificationText())
        if (was != next) {
            when (next) {
                Neko.STATUS_ON -> play(if (problem != null) "error" else if (was == Neko.STATUS_CONNECTING) "connect" else "success")
                Neko.STATUS_OFF -> {
                    play(if (problem != null) "error" else "disconnect")
                    traffic.value = Traffic()
                }
            }
        }
    }

    fun notificationText(): String {
        val s = state.value
        return when (s.status) {
            Neko.STATUS_ON -> {
                val name = s.servers.firstOrNull { it.server.id == s.selected }?.server?.name ?: ""
                if (name.isEmpty()) "Đã kết nối" else "Đã kết nối · $name"
            }
            Neko.STATUS_CONNECTING -> "Đang kết nối…"
            Neko.STATUS_RECOVERING -> "Đang khôi phục…"
            Neko.STATUS_STOPPING -> "Đang ngắt…"
            else -> "Chưa kết nối"
        }
    }

    private fun edit(change: (Data) -> Unit) {
        var failure: Throwable? = null
        try {
            synchronized(dataLock) {
                change(data)
                try {
                    NekoStore.saveData(app, data)
                } catch (t: Throwable) {
                    failure = t
                }
            }
        } catch (t: Throwable) {
            failure = t
        }
        publish()
        failure?.let { throw asNeko(it) }
    }

    private fun isOn(): Boolean = status == Neko.STATUS_ON || status == Neko.STATUS_RECOVERING

    private fun inUseOrNull(): Pair<List<Server>, Settings>? {
        synchronized(dataLock) {
            val servers = data.inUse().map { it.deepCopy() }
            if (servers.isEmpty()) return null
            return servers to data.settings.deepCopy()
        }
    }

    private fun snapshotInUse(): List<Server> = synchronized(dataLock) { data.snapshotInUse() }

    private fun keyOf(servers: List<Server>, settings: Settings): String = servers.size.toString() + settings.tunnelKey()

    private fun resetTraffic() {
        sentTotal = 0L
        receivedTotal = 0L
        traffic.value = Traffic()
    }

    // ---------------------------------------------------------------- tunnel

    suspend fun connect() {
        work.withLock {
            if (isOn()) return
            startLocked()
        }
    }

    /** Connects after asking Android for the VPN permission when it is not granted yet. */
    fun requestConnect() {
        val prep = try {
            VpnService.prepare(app)
        } catch (_: Throwable) {
            null
        }
        if (prep != null) {
            consent.value = prep
            return
        }
        scope.launch { attempt { connect() } }
    }

    fun consentResult(granted: Boolean) {
        consent.value = null
        if (granted) scope.launch { attempt { connect() } }
    }

    fun requestDisconnect() {
        scope.launch { attempt { disconnect() } }
    }

    fun go(next: String) {
        view.value = next
        if (next == "settings") {
            val acc = state.value.account
            if (acc != null && !acc.ended) loadOrders(false)
        }
        if (next == "log") readLogs()
    }

    fun readLogs() {
        scope.launch(Dispatchers.IO) {
            NekoLog.capture()
            NekoLog.view.value = NekoLog.snapshot()
        }
    }

    fun clearLogs() {
        NekoLog.clear()
        NekoLog.markNow()
    }

    private suspend fun startLocked() {
        val pair = inUseOrNull()
        if (pair == null) {
            setStatus(Neko.STATUS_OFF, Neko.ERR_NO_SERVER)
            throw NekoException(Neko.ERR_NO_SERVER)
        }
        setStatus(Neko.STATUS_CONNECTING, null)
        rebuildLocked(pair.first, pair.second)
    }

    /** Builds a fresh interface and core; the service is started first if it is not there. */
    private suspend fun rebuildLocked(servers: List<Server>, settings: Settings) {
        fun fail(text: String): Nothing {
            VFastService.active?.finishService()
            setStatus(Neko.STATUS_OFF, text)
            throw NekoException(text)
        }
        val config = try {
            NekoConfig.tunnelConfig(servers, settings, true)
        } catch (e: NekoConfigException) {
            fail(e.message ?: Neko.ERR_NO_SERVER)
        } catch (t: Throwable) {
            NekoLog.note(t)
            fail(Neko.ERR_START)
        }
        haltLocked()
        val svc = try {
            VFastService.ensureStarted(app)
        } catch (t: Throwable) {
            NekoLog.note("service: " + (t.message ?: t.javaClass.simpleName))
            fail(Neko.ERR_START)
        }
        val fd = svc.openTun(settings) ?: run {
            NekoLog.note("Không tạo được giao diện mạng.")
            fail(Neko.ERR_START)
        }
        try {
            NekoEngine.start(config, fd.fd)
        } catch (t: Throwable) {
            NekoLog.note(t)
            fail(Neko.ERR_START)
        }
        synchronized(dataLock) {
            runningKey = keyOf(servers, settings)
            since = System.currentTimeMillis()
        }
        resetTraffic()
        val ok = NekoEngine.reachable(settings.testURL, 10_000)
        if (!ok) NekoLog.note(Neko.ERR_NO_ANSWER)
        setStatus(Neko.STATUS_ON, if (ok) null else Neko.ERR_NO_ANSWER)
        launchWatch()
    }

    suspend fun disconnect() {
        work.withLock {
            if (!isOn()) return
            setStatus(Neko.STATUS_STOPPING, null)
            haltLocked()
            synchronized(dataLock) {
                runningKey = ""
                since = 0L
            }
            VFastService.active?.finishService()
            resetTraffic()
            setStatus(Neko.STATUS_OFF, null)
        }
    }

    private fun haltLocked() {
        watchJob?.cancel()
        watchJob = null
        NekoEngine.stop()
    }

    /** Called by the service when the user revokes the VPN from system settings. */
    suspend fun onRevoked() {
        work.withLock {
            if (status == Neko.STATUS_OFF && !NekoEngine.isRunning()) return
            haltLocked()
            synchronized(dataLock) {
                runningKey = ""
                since = 0L
            }
            resetTraffic()
            setStatus(Neko.STATUS_OFF, null)
        }
    }

    /** The system destroyed the service while the tunnel was not being stopped by us. */
    suspend fun onServiceLost() {
        work.withLock {
            haltLocked()
            synchronized(dataLock) {
                runningKey = ""
                since = 0L
            }
            resetTraffic()
            if (status != Neko.STATUS_OFF) setStatus(Neko.STATUS_OFF, null)
        }
    }

    /** Makes the running tunnel use the chosen servers and settings. */
    suspend fun apply() {
        work.withLock { applyLocked() }
    }

    private suspend fun applyLocked() {
        if (!isOn()) return
        val pair = inUseOrNull()
        if (pair == null) {
            haltLocked()
            synchronized(dataLock) {
                runningKey = ""
                since = 0L
            }
            VFastService.active?.finishService()
            setStatus(Neko.STATUS_OFF, Neko.ERR_NO_SERVER)
            throw NekoException(Neko.ERR_NO_SERVER)
        }
        val (servers, settings) = pair
        val same = synchronized(dataLock) { runningKey == keyOf(servers, settings) }
        if (!same) {
            rebuildLocked(servers, settings)
            return
        }
        val config = try {
            NekoConfig.tunnelConfig(servers, settings, true)
        } catch (e: NekoConfigException) {
            val msg = e.message ?: Neko.ERR_NO_SERVER
            haltLocked()
            VFastService.active?.finishService()
            setStatus(Neko.STATUS_OFF, msg)
            throw NekoException(msg)
        }
        val svc = VFastService.active
        val fd = svc?.currentTun()
        if (svc == null || fd == null) {
            rebuildLocked(servers, settings)
            return
        }
        var failed: Throwable? = null
        try {
            NekoEngine.restart(config, fd.fd)
        } catch (t: Throwable) {
            failed = t
        }
        if (failed != null) {
            NekoLog.note(failed)
            haltLocked()
            svc.finishService()
            setStatus(Neko.STATUS_OFF, Neko.ERR_START)
            throw NekoException(Neko.ERR_START)
        }
        val ok = NekoEngine.reachable(settings.testURL, 10_000)
        if (!ok) NekoLog.note(Neko.ERR_NO_ANSWER)
        setStatus(Neko.STATUS_ON, if (ok) null else Neko.ERR_NO_ANSWER)
    }

    private suspend fun applyIfChanged(before: List<Server>) {
        val after = snapshotInUse()
        val same = before.size == after.size && before.indices.all { i ->
            before[i].id == after[i].id && before[i].same(after[i])
        }
        if (!same) apply()
    }

    // ---------------------------------------------------------------- watch

    private fun launchWatch() {
        watchJob?.cancel()
        watchJob = scope.launch { watchLoop() }
    }

    private suspend fun watchLoop() {
        val stall = Stall()
        var last = System.currentTimeMillis()
        var ticks = 0
        while (currentCoroutineContext().isActive) {
            delay(if (visible) 1_000L else 5_000L)
            if (!isOn()) continue
            val now = System.currentTimeMillis()
            val slept = now - last > 15_000L
            val seconds = max((now - last) / 1000.0, 1.0)
            last = now
            val (du, dd) = NekoEngine.trafficChunk()
            sentTotal += du
            receivedTotal += dd
            val sent = sentTotal
            val received = receivedTotal
            traffic.value = Traffic(
                up = max(0L, (du / seconds).toLong()),
                down = max(0L, (dd / seconds).toLong()),
                sent = sent,
                received = received,
            )
            ticks++
            if (ticks % 2 == 0) NekoLog.capture()
            val pair = inUseOrNull() ?: continue
            val settings = pair.second
            if (!settings.autoRecover) continue
            val probeAt = System.currentTimeMillis()
            if (!stall.step(sent, received, probeAt, slept)) continue
            // A second try, so that one lost packet does not cut every connection of every program.
            var ok = NekoEngine.reachable(settings.testURL, 8_000)
            if (!ok && currentCoroutineContext().isActive) ok = NekoEngine.reachable(settings.testURL, 8_000)
            if (!currentCoroutineContext().isActive) return
            if (!ok) NekoLog.note(Neko.ERR_NO_ANSWER)
            val wasInTrouble = stall.inTrouble()
            if (stall.finished(ok, System.currentTimeMillis())) {
                if (!recover()) return
            } else if (wasInTrouble) {
                work.withLock {
                    if (isOn()) setStatus(Neko.STATUS_ON, null)
                }
            }
        }
    }

    private suspend fun recover(): Boolean {
        work.withLock {
            if (!currentCoroutineContext().isActive) return false
            setStatus(Neko.STATUS_RECOVERING, null)
            try {
                val pair = inUseOrNull()
                val svc = VFastService.active
                val fd = svc?.currentTun()
                if (pair != null && fd != null) {
                    val config = NekoConfig.tunnelConfig(pair.first, pair.second, true)
                    NekoEngine.restart(config, fd.fd)
                    synchronized(dataLock) { runningKey = keyOf(pair.first, pair.second) }
                }
            } catch (t: Throwable) {
                NekoLog.note(t)
            }
            return true
        }
    }

    // ---------------------------------------------------------------- servers

    suspend fun selectServer(id: String) {
        if (isOn()) {
            val server = synchronized(dataLock) {
                val s = data.server(id)?.deepCopy()
                s to data.settings.deepCopy()
            }
            val current = server.first ?: throw NekoException(Neko.ERR_NO_SERVER)
            val config = try {
                NekoConfig.proxyConfig(current, server.second, false)
            } catch (e: NekoConfigException) {
                throw NekoException(e.message ?: Neko.ERR_NO_SERVER)
            }
            if (!NekoEngine.check(config)) throw NekoException(Neko.ERR_TRANSPORT)
        }
        edit { d ->
            if (d.server(id) == null) throw NekoException(Neko.ERR_NO_SERVER)
            d.selected = id
        }
        apply()
    }

    suspend fun together(ids: List<String>) {
        val (servers, settings) = synchronized(dataLock) {
            data.servers.filter { ids.contains(it.id) }.map { it.deepCopy() } to data.settings.deepCopy()
        }
        if (ids.isNotEmpty() && servers.size < 2) throw NekoException(Neko.ERR_TOGETHER)
        for (s in servers) {
            val config = try {
                NekoConfig.proxyConfig(s, settings, false)
            } catch (e: NekoConfigException) {
                throw NekoException(e.message ?: Neko.ERR_TRANSPORT)
            }
            if (!NekoEngine.check(config)) throw NekoException(Neko.ERR_TRANSPORT)
        }
        val before = snapshotInUse()
        edit { d ->
            d.settings.together = ids.toMutableList()
            if (ids.isNotEmpty() && !ids.contains(d.selected)) d.selected = servers[0].id
        }
        applyIfChanged(before)
    }

    suspend fun add(text0: String) {
        val text = text0.trim()
        val found = NekoLink.findSubscription(text)
        if (found == null) {
            val list = NekoLink.parseLinks(text)
            if (list.isEmpty()) throw NekoException(Neko.ERR_UNREAD)
            val copies = list.map { it.deepCopy() }
            edit { d ->
                if (d.add(copies) == 0) throw NekoException(Neko.ERR_KNOWN)
            }
            return
        }
        val (link, name) = found
        val known = synchronized(dataLock) { data.subscriptions.firstOrNull { it.url == link }?.copy() }
        val sub = known ?: Subscription(id = Neko.newId(), name = name, url = link)
        refresh(sub)
    }

    suspend fun refresh(id: String) {
        val sub = synchronized(dataLock) { data.subscription(id)?.copy() } ?: throw NekoException(Neko.ERR_DOWNLOAD)
        refresh(sub)
    }

    private suspend fun refresh(sub: Subscription) {
        withContext(Dispatchers.IO) {
            val result = NekoStore.download(sub)
            val found = result.servers ?: throw NekoException(result.error ?: Neko.ERR_DOWNLOAD)
            val before = snapshotInUse()
            edit { d -> d.replace(sub, found) }
            applyIfChanged(before)
        }
    }

    suspend fun editServer(changed0: Server) {
        val changed = changed0.copy(
            address = changed0.address.trim(),
            name = changed0.name.trim(),
            options = LinkedHashMap(changed0.options),
        )
        if (changed.address.isEmpty() || changed.port < 1 || changed.port > 65535) throw NekoException(Neko.ERR_ADDRESS)
        try {
            NekoConfig.proxyConfig(changed, Settings(), false)
        } catch (e: NekoConfigException) {
            throw NekoException(e.message ?: Neko.ERR_ADDRESS)
        }
        val before = snapshotInUse()
        edit { d ->
            val idx = d.servers.indexOfFirst { it.id == changed.id }
            if (idx < 0) throw NekoException(Neko.ERR_NO_SERVER)
            val replacement = changed.deepCopy()
            replacement.sub = d.servers[idx].sub
            d.servers[idx] = replacement
        }
        applyIfChanged(before)
    }

    suspend fun deleteServer(id: String) {
        val before = snapshotInUse()
        edit { d -> d.delete(id) }
        synchronized(dataLock) { delays.remove(id) }
        publish()
        applyIfChanged(before)
    }

    suspend fun deleteSubscription(id: String) {
        val before = snapshotInUse()
        edit { d -> d.deleteSubscription(id) }
        applyIfChanged(before)
    }

    /** Returns how many servers got the new address. */
    suspend fun changeAddress(ids: List<String>, input: String): Int {
        val address = NekoLink.parseAddress(input) ?: throw NekoException(Neko.ERR_NEW_PLACE)
        val (before, settings) = synchronized(dataLock) {
            data.snapshotInUse() to data.settings.deepCopy()
        }
        for (s in before) {
            if (!ids.contains(s.id)) continue
            val moved = s.withAddress(address)
            val config = try {
                NekoConfig.proxyConfig(moved, settings, false)
            } catch (e: NekoConfigException) {
                throw NekoException(e.message ?: Neko.ERR_TRANSPORT)
            }
            if (!NekoEngine.check(config)) throw NekoException(Neko.ERR_TRANSPORT)
        }
        var count = 0
        edit { d ->
            for (i in d.servers.indices) {
                val s = d.servers[i]
                if (ids.contains(s.id)) {
                    d.servers[i] = s.withAddress(address)
                    delays.remove(s.id)
                    count++
                }
            }
        }
        applyIfChanged(before)
        return count
    }

    fun linkOf(id: String): String {
        val s = synchronized(dataLock) { data.server(id)?.deepCopy() } ?: throw NekoException(Neko.ERR_NO_SERVER)
        return NekoLink.link(s)
    }

    fun markGuideSeen(parts: List<String>) {
        edit { d -> d.settings.tour = parts.toMutableList() }
    }

    suspend fun syncWithToast() {
        measuring {
            try {
                val r = sync()
                play("success")
                toast(
                    if (r.added > 0 || r.gone > 0) "Đã đồng bộ: thêm ${r.added} gói, bỏ ${r.gone} gói."
                    else "Đã đồng bộ, không có thay đổi."
                )
            } catch (t: Throwable) {
                play("error")
                toast(t.message ?: "Có lỗi xảy ra.")
            }
        }
    }

    fun siteUrl(id: String): String {
        val address = synchronized(dataLock) { data.subscription(id)?.url ?: "" }
        val uri = runCatching { Uri.parse(address) }.getOrNull()
        val host = uri?.host ?: ""
        if (uri?.scheme != "https" || host.isEmpty()) throw NekoException(Neko.ERR_DOWNLOAD)
        return "https://" + host
    }

    // ---------------------------------------------------------------- measuring

    private suspend fun <T> measuring(block: suspend () -> T): T {
        synchronized(dataLock) { measured++ }
        publish()
        try {
            return block()
        } finally {
            synchronized(dataLock) { measured = max(0, measured - 1) }
            publish()
        }
    }

    suspend fun measure(ids: List<String>) {
        measuring {
            val jobs = ArrayList<Pair<Server, Settings>>()
            for (id in ids) {
                synchronized(dataLock) {
                    val s = data.server(id)?.deepCopy() ?: return@synchronized
                    jobs.add(s to data.settings.deepCopy())
                }
            }
            val gate = Semaphore(6)
            coroutineScope {
                for ((server, settings) in jobs) {
                    launch(Dispatchers.IO) {
                        gate.withPermit {
                            var ms = -1L
                            try {
                                val config = NekoConfig.proxyConfig(server, settings, settings.mux.contains(server.id))
                                ms = NekoEngine.measure(config, settings.testURL, 1)
                            } catch (e: NekoConfigException) {
                                NekoLog.note(e.message ?: Neko.ERR_TRANSPORT)
                            } catch (t: Throwable) {
                                NekoLog.note(t)
                            }
                            synchronized(dataLock) { delays[server.id] = ms }
                            publish()
                        }
                    }
                }
            }
        }
    }

    private fun delayText(ms: Long): String = if (ms < 0) "—" else "$ms ms"

    /** Measures the selected server without and with mux and keeps the faster way. */
    suspend fun tune() {
        synchronized(dataLock) { tunedText = "Đang đo…" }
        measuring {
            var out = ""
            var success = false
            try {
                val server = synchronized(dataLock) { data.server(data.selected)?.deepCopy() }
                    ?: throw NekoException(Neko.ERR_NO_SERVER)
                val settings = synchronized(dataLock) { data.settings.deepCopy() }
                if (!server.supportsMux()) {
                    out = "Máy chủ này không cần hoặc không dùng được Mux."
                    success = true
                } else {
                    var plain = 0L
                    var mux = 0L
                    for (withMux in listOf(false, true)) {
                        val config = try {
                            NekoConfig.proxyConfig(server, settings, withMux)
                        } catch (e: NekoConfigException) {
                            throw NekoException(e.message ?: Neko.ERR_TRANSPORT)
                        }
                        val ms = NekoEngine.measure(config, settings.testURL, 3)
                        if (withMux) mux = ms else plain = ms
                    }
                    if (plain < 0 && mux < 0) {
                        out = Neko.ERR_NO_ANSWER
                    } else {
                        val useIt = Neko.muxIsBetter(plain, mux)
                        val was = settings.mux.contains(server.id)
                        edit { d ->
                            val list = d.settings.mux.toMutableList()
                            list.removeAll { it == server.id }
                            if (useIt) list.add(server.id)
                            d.settings.mux = list
                        }
                        if (was != useIt) apply()
                        out = if (useIt) {
                            "Kết nối mới: ${delayText(plain)} → ${delayText(mux)} với Mux. Đã bật Mux cho máy chủ này."
                        } else {
                            "Kết nối mới: ${delayText(plain)}, với Mux: ${delayText(mux)}. Giữ nguyên, không dùng Mux."
                        }
                        success = true
                    }
                }
            } catch (t: Throwable) {
                out = t.message ?: "Có lỗi xảy ra."
            }
            synchronized(dataLock) { tunedText = out }
            play(if (success) "success" else "error")
        }
    }

    // ---------------------------------------------------------------- settings

    suspend fun saveSettings(changed0: Settings) {
        val before = synchronized(dataLock) { data.settings.deepCopy() }
        val changed = changed0.deepCopy()
        changed.mux = before.mux.toMutableList()
        changed.together = before.together.toMutableList()
        changed.directApps = changed.directApps.filter { it.trim().isNotEmpty() }.toMutableList()
        if (changed.testURL.isEmpty()) changed.testURL = Settings().testURL
        if (changed.veil !in 0..90) changed.veil = changed.veil.coerceIn(0, 90)
        edit { d -> d.settings = changed }
        if (changed.tunnelKey() != before.tunnelKey() || changed.fragment != before.fragment || changed.autoSpoof != before.autoSpoof) {
            apply()
        }
    }

    fun readAutostart(): Boolean {
        val component = ComponentName(app, BootReceiver::class.java)
        return app.packageManager.getComponentEnabledSetting(component) == PackageManager.COMPONENT_ENABLED_STATE_ENABLED
    }

    suspend fun setAutostart(on: Boolean) {
        val component = ComponentName(app, BootReceiver::class.java)
        app.packageManager.setComponentEnabledSetting(
            component,
            if (on) PackageManager.COMPONENT_ENABLED_STATE_ENABLED else PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
            PackageManager.DONT_KILL_APP,
        )
        autostartOn = on
        publish()
    }

    private fun lanAddress(): String {
        return runCatching {
            val candidates = ArrayList<Pair<String, String>>()
            for (ni in NetworkInterface.getNetworkInterfaces()) {
                if (!ni.isUp || ni.isLoopback) continue
                if (ni.name.startsWith("tun", ignoreCase = true) || ni.name.startsWith("ppp", ignoreCase = true)) continue
                for (addr in ni.inetAddresses) {
                    val host = addr.hostAddress ?: continue
                    if (addr.isLoopbackAddress || host.contains(":")) continue
                    if (host == "172.19.0.1" || host == "172.19.0.2") continue
                    if (addr.isSiteLocalAddress) candidates.add(ni.name to host)
                }
            }
            (candidates.firstOrNull { it.first.startsWith("wlan") }
                ?: candidates.firstOrNull { it.first.startsWith("eth") }
                ?: candidates.firstOrNull())?.second ?: ""
        }.getOrDefault("")
    }

    // ---------------------------------------------------------------- pictures

    private fun writeBackground(raw: ByteArray) {
        if (raw.size < 3 || raw[0] != 0xFF.toByte() || raw[1] != 0xD8.toByte()) throw NekoException(Neko.ERR_NO_PICTURE)
        val file = File(app.filesDir, BACKGROUND_FILE)
        try {
            file.writeBytes(raw)
        } catch (t: Throwable) {
            throw NekoException(Neko.ERR_PICTURE_SAVE)
        }
        picture.value = raw
    }

    fun savePicture(url: String?) {
        if (url.isNullOrEmpty()) {
            val file = File(app.filesDir, BACKGROUND_FILE)
            if (file.exists() && !file.delete()) throw NekoException(Neko.ERR_PICTURE_SAVE)
            picture.value = null
            return
        }
        val prefix = "data:image/jpeg;base64,"
        val raw = try {
            Base64.decode(url.removePrefix(prefix), Base64.DEFAULT)
        } catch (_: Throwable) {
            throw NekoException(Neko.ERR_NO_PICTURE)
        }
        writeBackground(raw)
    }

    private fun compressBitmap(bitmap: Bitmap): ByteArray {
        val side = max(bitmap.width, bitmap.height)
        val scale = if (side > 1920) 1920f / side else 1f
        val w = max(1, Math.round(bitmap.width * scale))
        val h = max(1, Math.round(bitmap.height * scale))
        val scaled = if (scale < 1f) Bitmap.createScaledBitmap(bitmap, w, h, true) else bitmap
        val out = java.io.ByteArrayOutputStream()
        scaled.compress(Bitmap.CompressFormat.JPEG, 85, out)
        return out.toByteArray()
    }

    /** A picture from the phone: redrawn at most 1920 px and kept as JPEG, like the window does. */
    suspend fun setBackgroundBitmap(bitmap: Bitmap) {
        val raw = withContext(Dispatchers.Default) { compressBitmap(bitmap) }
        writeBackground(raw)
    }

    suspend fun fetchPictureBytes(url: String): ByteArray {
        if (!url.lowercase(Locale.US).startsWith("https://")) throw NekoException(Neko.ERR_NO_PICTURE)
        val out = withContext(Dispatchers.IO) { NekoHttp.get(url, NekoPortal.UA, 30_000, 20L shl 20) }
        val raw = out.bytes
        if (out.failure != null || raw == null || out.status != 200) throw NekoException(Neko.ERR_DOWNLOAD)
        val kind = java.net.URLConnection.guessContentTypeFromStream(ByteArrayInputStream(raw))
        if (kind == null || !kind.startsWith("image/")) throw NekoException(Neko.ERR_NO_PICTURE)
        return raw
    }

    suspend fun linkPicture(url: String) {
        val raw = fetchPictureBytes(url)
        val bitmap = withContext(Dispatchers.Default) { BitmapFactory.decodeByteArray(raw, 0, raw.size) }
            ?: throw NekoException(Neko.ERR_NO_PICTURE)
        setBackgroundBitmap(bitmap)
    }

    // ---------------------------------------------------------------- account

    private fun token(): String {
        val sealed = synchronized(dataLock) { data.account?.token ?: "" }
        if (sealed.isEmpty()) throw NekoException(Neko.ERR_SIGNED_OUT)
        return NekoSeal.unseal(sealed) ?: throw NekoException(Neko.ERR_SIGNED_OUT)
    }

    private fun hasToken(): Boolean = synchronized(dataLock) {
        val a = data.account
        a != null && a.token.isNotEmpty()
    }

    suspend fun signIn(user: String, password: String, otp: String): Synced {
        return portal.withLock {
            val body = JSONObject()
                .put("username", user)
                .put("password", password)
                .put("otp", otp)
                .put("device", NekoPortal.device())
            val (answer, err) = NekoPortal.ask("login", "", body, 25_000)
            if (answer != null && answer.needOtp) return@withLock Synced(otp = true, message = answer.error)
            if (answer == null || err != null) throw NekoException(err ?: Neko.ERR_PORTAL)
            val sealed = NekoSeal.seal(answer.token) ?: throw NekoException(Neko.ERR_SEAL)
            val before = snapshotInUse()
            edit { d ->
                if (d.account != null && d.account!!.user != answer.user) d.signOut()
                d.account = Account(user = answer.user, name = answer.name, token = sealed)
            }
            var result: Synced? = null
            var failure: Throwable? = null
            try {
                result = follow(answer, before)
            } catch (t: Throwable) {
                failure = t
            }
            synchronized(dataLock) {
                asked = System.currentTimeMillis()
                accountError = failure?.message ?: ""
            }
            publish()
            if (failure != null) throw asNeko(failure)
            result ?: Synced()
        }
    }

    suspend fun sync(): Synced {
        return portal.withLock {
            synchronized(dataLock) { asked = System.currentTimeMillis() }
            var result: Synced? = null
            var failure: Throwable? = null
            try {
                result = syncNow()
            } catch (t: Throwable) {
                failure = t
            }
            synchronized(dataLock) {
                accountError = if (failure != null && data.account != null) failure.message ?: "Có lỗi xảy ra." else ""
            }
            publish()
            if (failure != null) throw asNeko(failure)
            result ?: Synced()
        }
    }

    private suspend fun syncNow(): Synced {
        val token = token()
        val (answer, err) = NekoPortal.ask("sync", token, null, 25_000)
        if (err == Neko.ERR_SIGNED_OUT) edit { d -> d.account?.token = "" }
        if (answer == null || err != null) throw NekoException(err ?: Neko.ERR_PORTAL)
        val before = snapshotInUse()
        return follow(answer, before)
    }

    suspend fun orders(offset: Int): PortalAnswer {
        val token = token()
        val path = "orders?offset=" + URLEncoder.encode(offset.toString(), "UTF-8")
        val (answer, err) = NekoPortal.ask(path, token, null, 25_000)
        if (err == Neko.ERR_SIGNED_OUT) edit { d -> d.account?.token = "" }
        if (answer == null || err != null) throw NekoException(err ?: Neko.ERR_PORTAL)
        return answer
    }

    suspend fun orderDetail(id: String): JSONObject? {
        val token = token()
        val path = "order?id=" + URLEncoder.encode(id, "UTF-8")
        val (answer, err) = NekoPortal.ask(path, token, null, 25_000)
        if (err == Neko.ERR_SIGNED_OUT) edit { d -> d.account?.token = "" }
        if (answer == null || err != null) throw NekoException(err ?: Neko.ERR_PORTAL)
        return answer.order
    }

    fun loadOrders(more: Boolean) {
        val user = synchronized(dataLock) { data.account?.user ?: "" }
        if (user.isEmpty()) return
        val prev = ordersState.value
        if (prev.loading) return
        ordersState.value = if (more) {
            prev.copy(loading = true, problem = "")
        } else {
            OrdersState(user = user, list = null, more = false, loading = true)
        }
        scope.launch {
            try {
                val answer = orders(if (more) (prev.list?.size ?: 0) else 0)
                val out = ArrayList<JSONObject>()
                if (more) out.addAll(prev.list ?: emptyList())
                val arr = answer.orders
                if (arr != null) for (i in 0 until arr.length()) arr.optJSONObject(i)?.let { out.add(it) }
                ordersState.value = OrdersState(user = user, list = out, more = answer.more, loading = false, problem = "")
            } catch (t: Throwable) {
                ordersState.value = OrdersState(
                    user = user,
                    list = if (more) prev.list else null,
                    more = if (more) prev.more else false,
                    loading = false,
                    problem = t.message ?: "Có lỗi xảy ra.",
                )
            }
        }
    }

    suspend fun setAvatar(kind: String, value: String) {
        portal.withLock {
            val token = token()
            val body = JSONObject().put("kind", kind).put("val", value)
            val (answer, err) = NekoPortal.ask("avatar", token, body, 40_000)
            if (answer == null || err != null) throw NekoException(err ?: Neko.ERR_PORTAL)
            followAvatar(answer.avatar)
        }
    }

    private suspend fun followAvatar(now: Avatar) {
        val was = synchronized(dataLock) { data.account?.avatar?.copy() } ?: return
        if (now.seed.isEmpty() || now == was) return
        var keep = now.copy()
        if (now.image.isNotEmpty()) {
            keep.image = ""
            val token = try {
                token()
            } catch (_: Throwable) {
                null
            }
            if (token != null) {
                val raw = withContext(Dispatchers.IO) { NekoPortal.picture(token) }
                if (raw != null) {
                    val wrote = runCatching { File(app.filesDir, AVATAR_FILE).writeBytes(raw) }.isSuccess
                    if (wrote) {
                        keep.image = now.image
                        avatar.value = raw
                    }
                }
            }
        }
        if (keep.image.isEmpty()) {
            runCatching { File(app.filesDir, AVATAR_FILE).delete() }
            avatar.value = null
        }
        edit { d -> d.account?.avatar = keep }
    }

    /** Returns the name of the saved picture. */
    fun saveAvatar(url: String): String {
        val marker = ";base64,"
        val idx = url.indexOf(marker)
        if (!url.startsWith("data:image/") || idx < 0) throw NekoException(Neko.ERR_NO_PICTURE)
        val kind = url.substring("data:image/".length, idx)
        val ending = mapOf("png" to ".png", "jpeg" to ".jpg", "gif" to ".gif", "webp" to ".webp")[kind]
            ?: throw NekoException(Neko.ERR_NO_PICTURE)
        val raw = try {
            Base64.decode(url.substring(idx + marker.length), Base64.DEFAULT)
        } catch (_: Throwable) {
            throw NekoException(Neko.ERR_NO_PICTURE)
        }
        return saveDownload("Neko_avatar_", ending, raw, "image/" + kind)
    }

    suspend fun signOut(everywhere: Boolean) {
        portal.withLock {
            val token = try {
                token()
            } catch (_: Throwable) {
                null
            }
            if (token != null) {
                val (_, err) = NekoPortal.ask(if (everywhere) "logout-all" else "logout", token, JSONObject(), 8_000)
                // Signing out here works without the portal, but only the portal can end the other devices.
                if (everywhere && err != null && err != Neko.ERR_SIGNED_OUT) throw NekoException(err)
            }
            val before = snapshotInUse()
            edit { d -> d.signOut() }
            runCatching { File(app.filesDir, AVATAR_FILE).delete() }
            avatar.value = null
            synchronized(dataLock) { accountError = "" }
            publish()
            applyIfChanged(before)
        }
    }

    private suspend fun followAvatarAnswer(answer: PortalAnswer) {
        followAvatar(answer.avatar)
    }

    private suspend fun follow(answer: PortalAnswer, before: List<Server>): Synced {
        followAvatarAnswer(answer)
        val plans = answer.plans
        if (plans == null) {
            var applyErr: Throwable? = null
            try {
                applyIfChanged(before)
            } catch (t: Throwable) {
                applyErr = t
            }
            val msg = if (applyErr != null) (applyErr.message ?: Neko.ERR_BUSY) + "\n" + Neko.ERR_BUSY else Neko.ERR_BUSY
            throw NekoException(msg)
        }
        val result = Synced(plans = plans.size)
        var download = emptyList<Subscription>()
        var gone = emptyList<String>()
        edit { d ->
            val res = d.match(plans)
            download = res.first
            gone = res.second
            d.account?.unusable = answer.ended.map { it.copy() }.toMutableList()
        }
        var failed: String? = null
        if (plans.any { !it.usable() }) failed = Neko.ERR_BUSY
        var added = 0
        for (sub in download) {
            val res = withContext(Dispatchers.IO) { NekoStore.download(sub) }
            val found = res.servers
            if (found == null) {
                failed = res.error ?: Neko.ERR_DOWNLOAD
                continue
            }
            var isNew = true
            edit { d ->
                isNew = d.subscriptions.none { it.id == sub.id }
                d.replace(sub, found)
            }
            if (isNew) added++
        }
        var goneCount = 0
        val failedNow = failed
        edit { d ->
            var list = gone.toMutableList()
            if (failedNow != null) {
                // What replaces a subscription has to be there before it goes. The next sync tries again.
                list = list.filter { id ->
                    val sub = d.subscription(id) ?: return@filter false
                    val base = sub.plan.substringBefore("/")
                    plans.any { it.id == base }
                }.toMutableList()
            }
            d.dropPlans(list)
            goneCount = list.size
        }
        if (failed == null) {
            edit { d -> d.account?.synced = Neko.rfc3339(System.currentTimeMillis()) }
        }
        val synced = result.copy(added = added, gone = goneCount)
        applyIfChanged(before)
        if (failed != null) throw NekoException(failed)
        return synced
    }

    suspend fun syncIfOld() {
        val due = synchronized(dataLock) {
            val a = data.account
            a != null && a.token.isNotEmpty() && System.currentTimeMillis() - asked > 10 * 60_000L
        }
        if (due) {
            try {
                sync()
            } catch (_: Throwable) {
            }
        }
    }

    private suspend fun keepInStep() {
        while (currentCoroutineContext().isActive) {
            var wait = 30 * 60_000L
            if (hasToken()) {
                try {
                    sync()
                } catch (_: Throwable) {
                    wait = 3 * 60_000L
                }
            }
            delay(wait)
        }
    }

    /** Called when the window comes to the front: syncs old accounts and auto-connects if asked. */
    suspend fun onForeground() {
        syncIfOld()
        if (autoTried) return
        autoTried = true
        val s = state.value
        if (s.settings.autoConnect && !isOn() && s.status == Neko.STATUS_OFF && inUseOrNull() != null &&
            VpnService.prepare(app) == null
        ) {
            try {
                connect()
            } catch (t: Throwable) {
                toast(t.message ?: Neko.ERR_START)
            }
        }
    }

    /** Called by BootReceiver when the phone finishes starting. */
    suspend fun bootConnect() {
        if (!readAutostart()) return
        val s = state.value
        if (!s.settings.autoConnect || s.servers.isEmpty()) return
        if (VpnService.prepare(app) != null) return
        try {
            connect()
        } catch (t: Throwable) {
            NekoLog.note(t)
        }
    }

    // ---------------------------------------------------------------- update

    private fun abi(): String = Build.SUPPORTED_ABIS.firstOrNull() ?: "arm64-v8a"

    private fun putOff(version: String): Boolean {
        val raw = runCatching { File(app.filesDir, LATER_FILE).readText(Charsets.UTF_8) }.getOrNull() ?: return false
        val name = raw.substringBefore(" ")
        val until = raw.substringAfter(" ", "").trim().toLongOrNull() ?: return false
        return name == version && until * 1000L > System.currentTimeMillis()
    }

    private suspend fun watchReleases() {
        val dir = File(app.cacheDir, "update")
        runCatching { dir.listFiles()?.forEach { it.delete() } }
        while (currentCoroutineContext().isActive) {
            var wait = 6 * 60 * 60_000L
            val r = withContext(Dispatchers.IO) { NekoUpdate.fetchLatest(abi()) }
            if (r == null) {
                wait = 10 * 60_000L
            } else if (Neko.newer(r.version, Neko.VERSION) && !putOff(r.version)) {
                synchronized(dataLock) { release = r }
                publish()
            }
            delay(wait)
        }
    }

    suspend fun later() {
        val r = synchronized(dataLock) {
            val old = release
            release = null
            old
        }
        if (r != null) {
            val until = System.currentTimeMillis() / 1000L + 24 * 60 * 60L
            runCatching { File(app.filesDir, LATER_FILE).writeText(r.version + " " + until, Charsets.UTF_8) }
        }
        publish()
    }

    suspend fun installUpdate() {
        val r = synchronized(dataLock) { release } ?: return
        download.value = 0
        val dir = File(app.cacheDir, "update").apply { mkdirs() }
        val suffix = if (abi().startsWith("arm64")) "arm64-v8a" else "armeabi-v7a"
        val dest = File(dir, "VFast-${r.version}-$suffix.apk")
        val err = withContext(Dispatchers.IO) {
            NekoUpdate.download(r, dest) { pct -> download.value = pct }
        }
        if (err != null) {
            download.value = -1
            NekoLog.note(err)
            throw NekoException(err)
        }
        openInstaller(dest)
        synchronized(dataLock) { release = null }
        publish()
    }

    private fun openInstaller(file: File) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !app.packageManager.canRequestPackageInstalls()) {
            val intent = Intent(AndroidSettings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + app.packageName))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            runCatching { app.startActivity(intent) }
            throw NekoException(Neko.ERR_INSTALL_PERMISSION)
        }
        val uri = FileProvider.getUriForFile(app, app.packageName + ".files", file)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            app.startActivity(intent)
        } catch (t: Throwable) {
            throw NekoException(Neko.ERR_UPDATE)
        }
    }

    fun releasePageUrl(): String = Neko.RELEASE_PAGE

    // ---------------------------------------------------------------- links and logs

    fun openUrl(url: String) {
        try {
            app.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (t: Throwable) {
            throw NekoException(Neko.ERR_OPEN_BROWSER)
        }
    }

    fun openSite(id: String) = openUrl(siteUrl(id))

    fun logText(): String = NekoLog.logText(Neko.VERSION, NekoEngine.version())

    /** Writes the log into Downloads with Neko's name and BOM; returns where it went. */
    fun saveLog(): String {
        val raw = NekoLog.exportBytes(Neko.VERSION, NekoEngine.version())
        return saveDownload("NekoV2ray_log_", ".txt", raw, "text/plain")
    }

    /** Sends the log to another app through the share sheet; the file sits in the cache. */
    fun shareLog() {
        val dir = File(app.cacheDir, "share").apply { mkdirs() }
        val file = File(dir, "NekoV2ray_log.txt")
        file.writeBytes(NekoLog.exportBytes(Neko.VERSION, NekoEngine.version()))
        val uri = FileProvider.getUriForFile(app, app.packageName + ".files", file)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(send, "Chia sẻ nhật ký").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            app.startActivity(chooser)
        } catch (t: Throwable) {
            throw NekoException(Neko.ERR_SHARE)
        }
    }

    private fun saveDownload(prefix: String, ending: String, raw: ByteArray, mime: String): String {
        val stamp = SimpleDateFormat("yyyy-MM-dd_HH-mm-ss", Locale.US).format(Date())
        val name = prefix + stamp + ending
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, name)
                put(MediaStore.Downloads.MIME_TYPE, mime)
                put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val resolver = app.contentResolver
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: throw NekoException(Neko.ERR_SAVE)
            try {
                val out = resolver.openOutputStream(uri) ?: throw NekoException(Neko.ERR_SAVE)
                out.use { it.write(raw) }
                val done = ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }
                resolver.update(uri, done, null, null)
            } catch (t: Throwable) {
                runCatching { resolver.delete(uri, null, null) }
                throw asNeko(t)
            }
            return "Downloads/$name"
        }
        val dir = app.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: app.filesDir
        if (!dir.exists()) dir.mkdirs()
        val file = File(dir, name)
        return try {
            file.writeBytes(raw)
            file.absolutePath
        } catch (t: Throwable) {
            throw NekoException(Neko.ERR_SAVE)
        }
    }
}
