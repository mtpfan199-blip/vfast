package com.vfast.app

import org.json.JSONArray
import org.json.JSONObject
import java.security.SecureRandom
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Values and wording of Neko v2ray (https://github.com/KevinSamaVn/neko_v2ray, GPL-3.0).
 * Ported to Android; the data file keeps the same JSON shape as the Windows app.
 */
object Neko {
    const val VERSION = "2.0.0"
    const val PRESET_DOMAIN = "www.speedtest.net"
    const val PRESET_TTL = 1
    const val SPOOF_OFF = "off"
    const val PROXY_TAG = "proxy"
    const val LAN_PORT = 10808
    const val TEST_URL = "https://www.gstatic.com/generate_204"
    const val PORTAL = "https://you.nekovpn.org"
    const val RELEASE_API = "https://api.github.com/repos/mtpfan199-blip/vfast/releases/latest"
    const val RELEASE_PAGE = "https://github.com/mtpfan199-blip/vfast/releases/latest"

    const val VLESS = "vless"
    const val VMESS = "vmess"
    const val TROJAN = "trojan"
    const val SHADOWSOCKS = "shadowsocks"

    const val ERR_NO_SERVER = "Hãy thêm và chọn một máy chủ trước."
    const val ERR_NO_ANSWER = "Máy chủ không trả lời."
    const val ERR_UNREAD = "Không đọc được link này."
    const val ERR_KNOWN = "Các máy chủ này đã có sẵn."
    const val ERR_NO_PICTURE = "Link này không phải là ảnh."
    const val ERR_ADDRESS = "Địa chỉ hoặc cổng không hợp lệ."
    const val ERR_NEW_PLACE = "Hãy nhập đúng tên miền hoặc IP, không kèm https:// và cổng."
    const val ERR_TOGETHER = "Hãy chọn ít nhất 2 máy chủ."
    const val ERR_UPDATE = "Chưa tải được bản mới. Bạn có thể tải ở trang phát hành."
    const val ERR_START = "Không bật được VPN. Xem Nhật ký để biết lý do."
    const val ERR_PORTAL = "Không kết nối được tới you.nekovpn.org."
    const val ERR_SIGNED_OUT = "Phiên đăng nhập đã hết hạn, hãy đăng nhập lại."
    const val ERR_BUSY = "Neko chưa xem được các gói lúc này, app sẽ thử lại sau."
    const val ERR_EMPTY = "Link không có máy chủ nào app đọc được."
    const val ERR_TOO_LARGE = "Nội dung link quá lớn."
    const val ERR_DOWNLOAD = "Không tải được link này."
    const val ERR_TRANSPORT = "Kiểu truyền này chưa được hỗ trợ."
    const val ERR_PLUGIN = "Shadowsocks có plugin chưa được hỗ trợ."
    const val ERR_INSECURE = "Link này yêu cầu bỏ qua kiểm tra chứng chỉ, Xray không còn cho phép. Hãy xin link có mã chứng chỉ (pcs)."
    const val ERR_SPOOF = "Không dùng được Spoof SNI với máy chủ này. Tên miền mới phải khác SNI, và máy chủ phải dùng TLS qua TCP."
    const val ERR_SEAL = "Không lưu được phiên đăng nhập trên máy này."
    const val ERR_PICTURE_SAVE = "Không lưu được ảnh này."
    const val ERR_INSTALL_PERMISSION = "Hãy cho phép VFast cài ứng dụng không rõ nguồn gốc, rồi bấm Cập nhật ngay lại."
    const val ERR_OPEN_BROWSER = "Không mở được trình duyệt."
    const val ERR_SHARE = "Không mở được bảng chia sẻ."
    const val ERR_SAVE = "Không lưu được tệp."

    const val STATUS_OFF = "off"
    const val STATUS_CONNECTING = "connecting"
    const val STATUS_ON = "on"
    const val STATUS_RECOVERING = "recovering"
    const val STATUS_STOPPING = "stopping"

    private val random = SecureRandom()

    private fun stampFormat(): SimpleDateFormat =
        SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }

    fun newId(): String {
        val b = ByteArray(8)
        random.nextBytes(b)
        return b.joinToString("") { "%02x".format(it) }
    }

    fun now() = System.currentTimeMillis() / 1000L // seconds, as Go's time.Time is stored RFC3339

    fun rfc3339(ms: Long): String = stampFormat().format(Date(ms))

    fun parseTime(text: String?): Long {
        if (text.isNullOrBlank()) return 0L
        return try {
            stampFormat().parse(text)?.time ?: 0L
        } catch (_: Throwable) {
            // tolerate offsets written by other builds
            try {
                val clean = text.replace("Z", "").replace("+00:00", "")
                SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US).apply {
                    timeZone = TimeZone.getTimeZone("UTC")
                }.parse(clean)?.time ?: 0L
            } catch (_: Throwable) {
                0L
            }
        }
    }

    fun finite(s: String): Double = s.toDoubleOrNull() ?: Double.NaN

    fun versionOf(text: String?): String? = Regex("\\d+(\\.\\d+)+").find(text ?: "")?.value

    fun newer(version: String, than: String): Boolean {
        if (versionOf(than) == null) return false
        val a = version.split(".")
        val b = than.split(".")
        for (i in 0 until maxOf(a.size, b.size)) {
            val x = a.getOrNull(i)?.toIntOrNull() ?: 0
            val y = b.getOrNull(i)?.toIntOrNull() ?: 0
            if (x != y) return x > y
        }
        return false
    }

    fun muxIsBetter(plain: Long, mux: Long): Boolean = mux >= 0 && (plain < 0 || mux * 100 < plain * 85)

    fun size(bytes: Long): String {
        if (bytes < 0) return "—"
        val units = arrayOf("B", "KB", "MB", "GB", "TB")
        var v = bytes.toDouble()
        var i = 0
        while (v >= 1024 && i < 4) { v /= 1024; i++ }
        val text = if (i > 0 && v < 10) String.format(Locale.US, "%.1f", v) else Math.round(v).toString()
        return "$text ${units[i]}"
    }

    fun dateText(ms: Long): String {
        if (ms <= 0) return "—"
        return SimpleDateFormat("dd/MM/yyyy", Locale.US).format(Date(ms * 1000L))
    }

    fun dateTimeText(ms: Long): String {
        if (ms <= 0) return "—"
        return SimpleDateFormat("HH:mm dd/MM/yyyy", Locale.US).format(Date(ms * 1000L))
    }
}

/** One server. Transport and TLS options keep the names share links use (type, security, sni, pbk.). */
data class Server(
    var id: String = "",
    var name: String = "",
    var proto: String = "",
    var address: String = "",
    var port: Int = 0,
    var secret: String = "",
    var method: String = "",
    var options: LinkedHashMap<String, String> = LinkedHashMap(),
    var sub: String = "",
) {
    fun opt(key: String): String = options[key] ?: ""

    fun plain(): Boolean {
        val security = security()
        if (security.isNotEmpty() && security != "none") return false
        return when (proto) {
            "trojan" -> true
            "vless" -> method.isEmpty() || method == "none"
            "vmess" -> method == "none" || method == "zero"
            "ss", "shadowsocks" -> method == "none" || method == "plain"
            else -> false
        }
    }

    fun network(): String = when (val t = opt("type")) {
        "", "raw" -> "tcp"
        "splithttp" -> "xhttp"
        else -> t
    }

    fun security(): String = opt("security").ifEmpty { "none" }

    fun summary(): String {
        val p = if (proto == "shadowsocks") "SS" else proto.uppercase(Locale.US)
        val parts = mutableListOf(p, network().uppercase(Locale.US))
        if (security() != "none") parts.add(security().uppercase(Locale.US))
        return parts.joinToString(" / ")
    }

    fun same(o: Server): Boolean =
        name == o.name && proto == o.proto && address == o.address && port == o.port &&
            secret == o.secret && method == o.method && options == o.options

    fun supportsMux(): Boolean =
        (proto == "vmess" || (proto == "vless" && opt("flow").isEmpty())) &&
            network() in listOf("tcp", "ws", "httpupgrade", "grpc")

    fun serverName(): String {
        if (opt("sni").isNotEmpty()) return opt("sni")
        val host = opt("host").substringBefore(",")
        if (host.isNotEmpty()) return host
        return address
    }

    /** The server at another address, still asked for the same name. */
    fun withAddress(newAddress: String): Server {
        val copy = this.copy(options = LinkedHashMap(options))
        val host = copy.opt("host").substringBefore(",")
        if (copy.security() != "none" && copy.opt("sni").isEmpty() && !NekoLink.isDomain(host) && NekoLink.isDomain(address)) {
            copy.options["sni"] = address
        }
        if (copy.opt("spoof").isBlank()) copy.options.remove("spoofMethod")
        copy.address = newAddress
        return copy
    }

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("name", name)
        put("proto", proto)
        put("address", address)
        put("port", port)
        put("secret", secret)
        put("method", method)
        put("options", JSONObject().apply { for ((k, v) in options) put(k, v) })
        if (sub.isNotEmpty()) put("sub", sub)
    }

    companion object {
        fun fromJson(o: JSONObject): Server {
            val opts = LinkedHashMap<String, String>()
            o.optJSONObject("options")?.let { m ->
                for (k in m.keys()) {
                    if (!m.isNull(k)) opts[k] = m.optString(k)
                }
            }
            return Server(
                id = o.str("id"),
                name = o.str("name"),
                proto = o.str("proto"),
                address = o.str("address"),
                port = o.optInt("port"),
                secret = o.str("secret"),
                method = o.str("method"),
                options = opts,
                sub = o.str("sub"),
            )
        }
    }
}

fun JSONObject.str(key: String): String = if (isNull(key)) "" else optString(key, "")

fun JSONObject.longOf(key: String, fallback: Long = 0L): Long {
    if (isNull(key)) return fallback
    val v = opt(key)
    return when (v) {
        is Number -> v.toLong()
        is String -> v.toLongOrNull() ?: fallback
        else -> fallback
    }
}

fun JSONObject.boolOf(key: String, fallback: Boolean = false): Boolean {
    if (!has(key) || isNull(key)) return fallback
    val v = opt(key)
    return when (v) {
        is Boolean -> v
        is String -> v == "true"
        else -> fallback
    }
}

data class Subscription(
    var id: String = "",
    var name: String = "",
    var url: String = "",
    var updated: String = "",
    var used: Long = 0,
    var total: Long = 0,
    var expires: Long = 0,
    var plan: String = "",
    var own: Boolean = false,
) {
    fun updatedMs(): Long = Neko.parseTime(updated)

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("name", name)
        put("url", url)
        if (updated.isNotEmpty()) put("updated", updated)
        put("used", used)
        put("total", total)
        put("expires", expires)
        if (plan.isNotEmpty()) put("plan", plan)
        if (own) put("own", true)
    }

    companion object {
        fun fromJson(o: JSONObject): Subscription = Subscription(
            id = o.str("id"),
            name = o.str("name"),
            url = o.str("url"),
            updated = o.str("updated"),
            used = o.longOf("used"),
            total = o.longOf("total"),
            expires = o.longOf("expires"),
            plan = o.str("plan"),
            own = o.boolOf("own"),
        )
    }
}

data class Settings(
    var remoteDNS: String = "1.1.1.1",
    var autoRecover: Boolean = true,
    var keepAlive: Boolean = true,
    var boost: Boolean = true,
    var fragment: Boolean = false,
    var autoSpoof: Boolean = true,
    var lan: Boolean = false,
    var directApps: MutableList<String> = mutableListOf(),
    var autoConnect: Boolean = false,
    var sounds: Boolean = true,
    var veil: Int = 55,
    var testURL: String = Neko.TEST_URL,
    var mux: MutableList<String> = mutableListOf(),
    var together: MutableList<String> = mutableListOf(),
    var tour: MutableList<String> = mutableListOf(),
) {
    fun tunnelKey(): String = JSONArray().put(remoteDNS).put(keepAlive).put(boost).put(lan).put(JSONArray(directApps)).toString()

    fun toJson(): JSONObject = JSONObject().apply {
        put("remoteDNS", remoteDNS)
        put("autoRecover", autoRecover)
        put("keepAlive", keepAlive)
        put("boost", boost)
        put("fragment", fragment)
        put("autoSpoof", autoSpoof)
        put("lan", lan)
        put("directApps", JSONArray(directApps))
        put("autoConnect", autoConnect)
        put("sounds", sounds)
        put("veil", veil)
        put("testURL", testURL)
        put("mux", JSONArray(mux))
        put("together", JSONArray(together))
        put("tour", JSONArray(tour))
    }

    companion object {
        private fun strings(a: JSONArray?): MutableList<String> {
            val out = mutableListOf<String>()
            if (a != null) for (i in 0 until a.length()) {
                val s = a.optString(i, "")
                if (s.isNotEmpty()) out.add(s)
            }
            return out
        }

        fun fromJson(o: JSONObject?): Settings {
            val d = Settings()
            if (o == null) return d
            return Settings(
                remoteDNS = if (o.has("remoteDNS")) o.str("remoteDNS") else d.remoteDNS,
                autoRecover = o.boolOf("autoRecover", d.autoRecover),
                keepAlive = o.boolOf("keepAlive", d.keepAlive),
                boost = o.boolOf("boost", d.boost),
                fragment = o.boolOf("fragment", d.fragment),
                autoSpoof = o.boolOf("autoSpoof", d.autoSpoof),
                lan = o.boolOf("lan", d.lan),
                directApps = strings(o.optJSONArray("directApps")),
                autoConnect = o.boolOf("autoConnect", d.autoConnect),
                sounds = o.boolOf("sounds", d.sounds),
                veil = if (o.has("veil")) o.optInt("veil", d.veil) else d.veil,
                testURL = o.str("testURL").ifEmpty { d.testURL },
                mux = strings(o.optJSONArray("mux")),
                together = strings(o.optJSONArray("together")),
                tour = strings(o.optJSONArray("tour")),
            )
        }
    }
}

data class Avatar(
    var seed: String = "",
    var image: String = "",
    var link: String = "",
    var cat: String = "",
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("seed", seed)
        put("image", image)
        put("link", link)
        put("cat", cat)
    }

    companion object {
        fun fromJson(o: JSONObject?): Avatar = if (o == null) Avatar() else Avatar(
            seed = o.str("seed"), image = o.str("image"), link = o.str("link"), cat = o.str("cat")
        )
    }
}

data class Ended(var name: String = "", var why: String = "") {
    fun toJson(): JSONObject = JSONObject().apply { put("name", name); put("why", why) }
    companion object {
        fun fromJson(o: JSONObject) = Ended(o.str("name"), o.str("why"))
    }
}

data class Account(
    var user: String = "",
    var name: String = "",
    var token: String = "",
    var synced: String = "",
    var avatar: Avatar = Avatar(),
    var unusable: MutableList<Ended> = mutableListOf(),
) {
    fun syncedMs(): Long = Neko.parseTime(synced)

    fun toJson(): JSONObject = JSONObject().apply {
        put("user", user)
        put("name", name)
        put("token", token)
        if (synced.isNotEmpty()) put("synced", synced)
        put("seed", avatar.seed)
        put("image", avatar.image)
        put("link", avatar.link)
        put("cat", avatar.cat)
        put("unusable", JSONArray().apply { unusable.forEach { put(it.toJson()) } })
    }

    companion object {
        fun fromJson(o: JSONObject): Account {
            val list = mutableListOf<Ended>()
            o.optJSONArray("unusable")?.let { a ->
                for (i in 0 until a.length()) a.optJSONObject(i)?.let { list.add(Ended.fromJson(it)) }
            }
            return Account(
                user = o.str("user"),
                name = o.str("name"),
                token = o.str("token"),
                synced = o.str("synced"),
                avatar = Avatar(seed = o.str("seed"), image = o.str("image"), link = o.str("link"), cat = o.str("cat")),
                unusable = list,
            )
        }
    }
}

data class Group(val key: String, val url: String)

data class Plan(
    val id: String = "",
    val name: String = "",
    val url: String = "",
    val expires: Long = 0,
    val used: Long = 0,
    val quota: Long = 0,
    val groups: List<Group>? = null,
) {
    fun usable(): Boolean = id.isNotEmpty() && url.startsWith("https://")
}

data class PortalAnswer(
    val token: String = "",
    val user: String = "",
    val name: String = "",
    val avatar: Avatar = Avatar(),
    val plans: List<Plan>? = null,
    val orders: JSONArray? = null,
    val more: Boolean = false,
    val order: JSONObject? = null,
    val ended: MutableList<Ended> = mutableListOf(),
    val needOtp: Boolean = false,
    val login: Boolean = false,
    val error: String = "",
)

/** Everything the app keeps, same file and shape as Neko v2ray for Windows. */
class Data(
    var servers: MutableList<Server> = mutableListOf(),
    var subscriptions: MutableList<Subscription> = mutableListOf(),
    var selected: String = "",
    var settings: Settings = Settings(),
    var account: Account? = null,
) {
    fun server(id: String): Server? = servers.firstOrNull { it.id == id }

    fun subscription(id: String): Subscription? = subscriptions.firstOrNull { it.id == id }

    /** The selected server, or all that work together with it. */
    fun inUse(): List<Server> {
        val together = servers.filter { settings.together.contains(it.id) }
        if (together.size > 1 && settings.together.contains(selected)) return together
        return server(selected)?.let { listOf(it) } ?: emptyList()
    }

    fun tidy() {
        val ids = servers.map { it.id }.toSet()
        settings.mux.removeAll { it !in ids }
        settings.together.removeAll { it !in ids }
    }

    fun fixSelection(name: String) {
        if (server(selected) != null) return
        selected = ""
        for (s in servers) {
            if (s.name == name || selected.isEmpty()) {
                selected = s.id
                if (s.name == name) return
            }
        }
    }

    fun add(found: List<Server>): Int {
        var added = 0
        for (s in found) {
            if (servers.none { s.same(it) }) {
                servers.add(s)
                added++
            }
        }
        fixSelection("")
        return added
    }

    fun delete(id: String) {
        servers.removeAll { it.id == id }
        tidy()
        fixSelection("")
    }

    fun deleteSubscription(id: String) {
        servers.removeAll { it.sub == id }
        subscriptions.removeAll { it.id == id }
        tidy()
        fixSelection("")
    }

    fun replace(sub: Subscription, found: List<Server>) {
        val name = server(selected)?.name ?: ""
        val list = found.map { it.copy(options = LinkedHashMap(it.options)) }
        for (s in list) {
            s.sub = sub.id
            val old = servers.firstOrNull { it.sub == sub.id && it.same(s) }
            if (old != null) s.id = old.id
        }
        val together = settings.together.toMutableList()
        for (old in servers) {
            if (old.sub != sub.id || !together.contains(old.id) || list.any { it.id == old.id }) continue
            val match = list.firstOrNull { it.name == old.name && !together.contains(it.id) }
            if (match != null) together.add(match.id)
        }
        settings.together = together
        servers.removeAll { it.sub == sub.id }
        servers.addAll(list)
        tidy()
        val i = subscriptions.indexOfFirst { it.id == sub.id }
        if (i >= 0) subscriptions[i] = sub else subscriptions.add(sub)
        fixSelection(name)
    }

    /** Makes a plan of every group named TIKTOK, VNPT, VIETTEL. A plan without servers keeps what it had. */
    fun byGroup(p: Plan): List<Plan> {
        if (p.groups == null) return listOf(p)
        val all = mutableListOf<Plan>()
        for (g in p.groups) {
            all.add(p.copy(id = p.id + "/" + g.key, name = g.key.uppercase(Locale.US), url = g.url))
        }
        if (p.groups.isEmpty()) {
            for (s in subscriptions) {
                if (s.plan.startsWith(p.id + "/")) {
                    all.add(p.copy(id = s.plan, name = s.name, url = s.url))
                }
            }
        }
        return all.ifEmpty { listOf(p) }
    }

    /** Returns subscriptions to download and ids whose servers are gone (see dropPlans). */
    fun match(answered: List<Plan>): Pair<List<Subscription>, List<String>> {
        val plans = answered.flatMap { byGroup(it) }
        fun known(id: String) = plans.any { it.id == id }
        val download = mutableListOf<Subscription>()
        fun taken(name: String): Boolean {
            fun same(s: Subscription) = s.name == name && (s.own || s.plan.isEmpty() || known(s.plan))
            return subscriptions.any(::same) || download.any(::same)
        }
        for (p in plans) {
            if (!p.usable()) continue
            var at = subscriptions.indexOfFirst { it.plan == p.id }
            if (at < 0) at = subscriptions.indexOfFirst { bareUrl(it.url) == bareUrl(p.url) && !known(it.plan) }
            if (at < 0) {
                var name = p.name
                var n = 2
                while (taken(name)) { name = p.name + " " + n; n++ }
                download.add(Subscription(id = Neko.newId(), name = name, url = p.url, plan = p.id, used = p.used, total = p.quota, expires = p.expires))
                continue
            }
            val s = subscriptions[at]
            s.own = s.own || s.plan.isEmpty()
            s.plan = p.id
            s.used = p.used
            s.total = p.quota
            s.expires = p.expires
            if (bareUrl(s.url) != bareUrl(p.url)) {
                val fresh = s.copy(own = s.own)
                fresh.url = p.url
                download.add(fresh)
            }
        }
        val gone = mutableListOf<String>()
        for (s in subscriptions) {
            when {
                s.plan.isEmpty() || known(s.plan) -> {}
                s.own -> { s.plan = ""; s.own = false }
                else -> gone.add(s.id)
            }
        }
        return download to gone
    }

    /** Takes subscriptions of the account away, following selection to the same server in another one. */
    fun dropPlans(gone: List<String>) {
        fun heir(id: String): String {
            val old = server(id) ?: return id
            if (!gone.contains(old.sub)) return id
            var name = id
            for (s in servers) {
                val sub = subscription(s.sub)
                if (sub == null || sub.plan.isEmpty() || gone.contains(s.sub)) continue
                if (s.same(old)) return s.id
                if (name == id && s.name == old.name) name = s.id
            }
            return name
        }
        selected = heir(selected)
        settings.together = settings.together.map { heir(it) }.toMutableList()
        settings.mux = settings.mux.map { heir(it) }.toMutableList()
        for (id in gone) deleteSubscription(id)
    }

    fun signOut() {
        val (_, gone) = match(emptyList())
        dropPlans(gone)
        account = null
    }

    fun toJson(): JSONObject = JSONObject().apply {
        put("servers", JSONArray().apply { servers.forEach { put(it.toJson()) } })
        put("subscriptions", JSONArray().apply { subscriptions.forEach { put(it.toJson()) } })
        put("selected", selected)
        put("settings", settings.toJson())
        account?.let { put("account", it.toJson()) }
    }

    companion object {
        fun bareUrl(url: String): String = url.substringBefore("#")

        fun fromJson(o: JSONObject): Data {
            val servers = mutableListOf<Server>()
            o.optJSONArray("servers")?.let { a -> for (i in 0 until a.length()) a.optJSONObject(i)?.let { servers.add(Server.fromJson(it)) } }
            val subs = mutableListOf<Subscription>()
            o.optJSONArray("subscriptions")?.let { a -> for (i in 0 until a.length()) a.optJSONObject(i)?.let { subs.add(Subscription.fromJson(it)) } }
            return Data(
                servers = servers,
                subscriptions = subs,
                selected = o.str("selected"),
                settings = Settings.fromJson(o.optJSONObject("settings")),
                account = o.optJSONObject("account")?.let { Account.fromJson(it) },
            )
        }
    }
}

/** Orders returned by the portal; field names follow the website JSON as Neko shows it. */
data class Order(
    val id: Long = 0,
    val plan: String = "",
    val product: String = "",
    val amount: Long = 0,
    val status: String = "",
    val created: String = "",
    val renewed: Int = 0,
    val alerts: List<OrderAlert> = emptyList(),
) {
    val title: String get() = plan.ifEmpty { product }
    val subtitle: String get() = listOf(plan, product).filter { it.isNotEmpty() }.joinToString(" · ")
}

data class OrderAlert(val kind: String = "", val level: Int = 0, val pct: Int = 0, val left: Long = 0)

fun Server.deepCopy(): Server = copy(options = LinkedHashMap(options))

fun Subscription.deepCopy(): Subscription = copy()

fun Settings.deepCopy(): Settings = copy(
    directApps = directApps.toMutableList(),
    mux = mux.toMutableList(),
    together = together.toMutableList(),
    tour = tour.toMutableList(),
)

fun Account.deepCopy(): Account = copy(
    avatar = avatar.copy(),
    unusable = unusable.toMutableList(),
)

fun Data.deepCopy(): Data = Data(
    servers = servers.map { it.deepCopy() }.toMutableList(),
    subscriptions = subscriptions.map { it.deepCopy() }.toMutableList(),
    selected = selected,
    settings = settings.deepCopy(),
    account = account?.deepCopy(),
)

/** What the tunnel has to use, copied so a later edit cannot change the comparison. */
fun Data.snapshotInUse(): List<Server> = inUse().map { it.deepCopy() }
