package com.vfast.app

import android.os.Build
import kotlinx.coroutines.flow.MutableStateFlow
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

data class LogView(val errors: List<String> = emptyList(), val usual: List<String> = emptyList())

data class LogCause(val title: String, val fix: String, val pattern: Regex)

data class LogGroup(val key: String, val cause: LogCause?, val lines: List<String>, val count: Int)

/**
 * What Neko remembers of the log: the newest usual lines, the newest errors kept apart in a file,
 * with plan keys hidden. Ported from Neko's engine/log.go and ui/log.js.
 */
object NekoLog {
    private const val LOG_LINES = 2000
    private const val ERROR_LINES = 400
    private const val ERROR_FILE = 256 * 1024
    const val STAMP = 20

    private val trouble = Regex("(?i)fail|error|refused|timeout|timed out|reset|denied|rejected|unreachable|EOF|invalid")
    private val notice = Regex("(?i)is deprecated|going to be removed|will be removed")
    private val cut = Regex("(?i)connection reset|forcibly closed|broken pipe|unexpected EOF|EOF$|closed pipe|use of closed|connection abort")
    private val secret = Regex("(?i)\\b([0-9a-f]{8})-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\\b|(/sub/)[\\w-]{8,}")
    private val goDate = Regex("^\\d{4}/\\d{2}/\\d{2}\\s+\\d{2}:\\d{2}:\\d{2}(?:\\.\\d+)?\\s*")
    private val goLevel = Regex("\\[(Debug|Info|Warning|Error)]")
    private val changing = Regex("\\[?[0-9a-f]{0,4}(?::[0-9a-f]{0,4}){3,}\\]?|\\b[\\w-]+(?:\\.[\\w-]+)+\\b|0x[0-9a-f]+|\\d+", RegexOption.IGNORE_CASE)

    val causes: List<LogCause> = listOf(
        LogCause("App bị dừng đột ngột", "Mở lại app. Nếu còn bị, xuất file .txt rồi gửi cho Neko.", Regex("(?i)^panic:|fatal error:")),
        LogCause("Cổng đang bị app khác dùng", "Tắt các app VPN hoặc proxy khác rồi kết nối lại.", Regex("(?i)address already in use|only one usage of each socket")),
        LogCause("Không tạo được bộ điều hợp mạng", "Tắt các app VPN khác rồi khởi động lại máy tính.", Regex("(?i)wintun|adapter|WinDivert|autoSystemRouting")),
        LogCause("Cấu hình máy chủ không đúng", "Cập nhật gói đăng ký hoặc chọn máy chủ khác.", Regex("(?i)failed to (load|parse|build) config|invalid config")),
        LogCause("Máy chủ không nhận tài khoản của bạn", "Gói có thể đã hết hạn hoặc đổi UUID. Cập nhật gói đăng ký hoặc gia hạn nhé.", Regex("(?i)invalid (request )?user|user do(es)? not exist|not found in users|authentication failed|proxy auth")),
        LogCause("Máy tính đang mất mạng", "Kiểm tra Wi-Fi hoặc dây mạng. Có mạng lại thì app tự nối.", Regex("(?i)network is unreachable|unreachable (network|host)|no route to host|connection abort")),
        LogCause("Không tìm thấy địa chỉ máy chủ", "Kiểm tra mạng rồi cập nhật gói đăng ký. Có thể đổi DNS trong Cài đặt.", Regex("(?i)no such host|failed to resolve|lookup .*(fail|no |server misbehaving)")),
        LogCause("Máy chủ từ chối kết nối", "Máy chủ đang tắt hoặc đã đổi cổng. Chọn máy chủ khác hoặc cập nhật gói đăng ký.", Regex("(?i)connection refused|actively refused")),
        LogCause("Quá lâu không có phản hồi", "Mạng yếu hoặc đang chặn máy chủ này. Thử máy chủ khác hoặc đổi mạng.", Regex("(?i)timeout|timed out|deadline exceeded|did not properly respond")),
        LogCause("Lỗi chứng chỉ bảo mật", "Đặt ngày giờ máy tính thành tự động rồi cập nhật gói đăng ký.", Regex("(?i)x509|certificate|tls: |handshake fail|REALITY")),
        LogCause("Máy chủ trả lời không đúng", "Đường dẫn hoặc tên miền đã đổi. Cập nhật gói đăng ký nhé.", Regex("(?i)bad handshake|unexpected (http )?(response )?status|unexpected response|failed to dial websocket|server gave HTTP response")),
        LogCause("Lỗi khác", "Kết nối lại hoặc đổi máy chủ. Nếu vẫn bị, xuất file .txt rồi gửi cho Neko.", Regex("^")),
    )

    private val usual = ArrayList<String>()
    private val errors = ArrayList<String>()
    val view = MutableStateFlow(LogView())
    private var file: File? = null
    private val stampFmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss ", Locale.US)
    private var lastEpochMs = 0L
    private var lastAtSameMs = 0

    @Synchronized
    fun init(dir: File) {
        file = File(dir, "errors.log")
        keepErrors()
    }

    @Synchronized
    private fun keepErrors() {
        val f = file ?: return
        if (!f.exists()) return
        val raw = runCatching { f.readText(Charsets.UTF_8) }.getOrNull() ?: return
        val old = raw.trim().split('\n').filter { it.isNotEmpty() }.takeLast(ERROR_LINES)
        errors.addAll(0, old.take(ERROR_LINES))
        while (errors.size > ERROR_LINES) errors.removeAt(0)
        if (raw.toByteArray(Charsets.UTF_8).size > ERROR_FILE) {
            runCatching { f.writeText(old.joinToString("\n") + "\n", Charsets.UTF_8) }
        }
        emit()
    }

    private fun emit() {
        view.value = LogView(ArrayList(errors), ArrayList(usual))
    }

    @Synchronized
    private fun put(text0: String, isError: Boolean) {
        val text = stampFmt.format(Date()) + secret.replace(text0.replace("\n", " "), "$1$2…")
        if (!isError) {
            usual.add(text)
            while (usual.size > LOG_LINES) usual.removeAt(0)
            emit()
            return
        }
        errors.add(text)
        while (errors.size > ERROR_LINES) errors.removeAt(0)
        val f = file
        if (f != null) runCatching {
            if (f.length() > ERROR_FILE) {
                val keep = errors.takeLast(ERROR_LINES / 2)
                f.writeText(keep.joinToString("\n") + "\n", Charsets.UTF_8)
            }
            f.appendText(text + "\n", Charsets.UTF_8)
        }
        emit()
    }

    fun note(error: String) = put("neko: $error", true)

    fun note(error: Throwable) = note(error.message ?: error.javaClass.simpleName)

    /** Lines the core package adds itself, such as "measure: ...". */
    fun coreError(text: String) = put(text, true)

    fun coreUsual(text: String) = put(text, false)

    @Synchronized
    fun clear() {
        usual.clear()
        errors.clear()
        file?.let { runCatching { it.delete() } }
        emit()
    }

    @Synchronized
    fun snapshot(): LogView = LogView(ArrayList(errors), ArrayList(usual))

    fun group(view: LogView): List<LogGroup> {
        val groups = LinkedHashMap<String, LogGroup>()
        fun put(key: String, cause: LogCause?, text: String) {
            val prev = groups[key]
            if (prev != null) groups[key] = prev.copy(lines = prev.lines + text, count = prev.count + 1)
            else groups[key] = LogGroup(key, cause, listOf(text), 1)
        }
        fun shape(text: String): String = text.drop(STAMP).replace(changing, "#").take(200)
        val last = causes.last()
        for (text in view.errors.asReversed()) {
            val body = text.drop(STAMP)
            val cause = causes.firstOrNull { it.pattern.containsMatchIn(body) } ?: last
            val key = if (cause === last) "e:" + shape(text) else "e:" + cause.title
            put(key, cause, text)
        }
        for (text in view.usual.asReversed()) put("n:" + shape(text), null, text)
        return groups.values.toList()
    }

    /** Whole log as one text, on the phone; the file keeps a BOM and CRLF like Neko's export. */
    fun logText(version: String, core: String): String {
        val v = snapshot()
        val grouped = group(v)
        val bad = grouped.filter { it.cause != null }
        val all = (v.errors + v.usual).sortedBy { it.take(STAMP) }
        val sb = StringBuilder()
        sb.append("Neko v2ray ").append(version).append(" · Xray-core ").append(core)
            .append(" · Android ").append(Build.VERSION.RELEASE).append(" (").append(Build.VERSION.SDK_INT).append(") · ")
            .append(Build.MANUFACTURER).append(' ').append(Build.MODEL).append('\n')
        sb.append('\n')
        sb.append("=== ").append(bad.size).append(" loại lỗi ===\n")
        for (g in bad) {
            val c = g.cause!!
            sb.append('\n')
            sb.append("[x").append(g.count).append("] ").append(c.title).append(" (").append(g.lines[0].take(19)).append(")\n")
            sb.append("  → ").append(c.fix).append('\n')
            sb.append("  ").append(g.lines[0].drop(STAMP)).append('\n')
        }
        sb.append('\n')
        sb.append("=== Toàn bộ nhật ký, ").append(all.size).append(" dòng ===\n")
        for (line in all) sb.append(line).append('\n')
        return sb.toString()
    }

    fun exportBytes(version: String, core: String): ByteArray {
        val text = logText(version, core).replace("\r\n", "\n").replace("\n", "\r\n")
        val bom = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte())
        return bom + text.toByteArray(Charsets.UTF_8)
    }

    /**
     * Reads what the Go core wrote to logcat since the last call and keeps it in the buffers.
     * Go's stdout and stderr land under the GoLog tag on Android.
     */
    @Synchronized
    fun capture() {
        val lines = runCatching {
            val p = ProcessBuilder("logcat", "-d", "-v", "epoch", "-s", "GoLog:V", "-t", "3000")
                .redirectErrorStream(true).start()
            val out = p.inputStream.bufferedReader().use { it.readLines() }
            p.waitFor(3, TimeUnit.SECONDS)
            out
        }.getOrNull() ?: return
        val header = Regex("^(\\d+)\\.(\\d+)\\s+\\d+\\s+\\d+\\s+([VDIWEF])\\s+GoLog\\s*:\\s?(.*)$")
        data class Msg(val ms: Long, val level: String, val text: String)
        val messages = ArrayList<Msg>()
        for (line in lines) {
            val m = header.find(line)
            if (m == null) {
                if (messages.isNotEmpty() && line.isNotBlank() && !line.startsWith("---")) {
                    val last = messages.last()
                    messages[messages.lastIndex] = last.copy(text = last.text + "\n" + line)
                }
                continue
            }
            val ms = m.groupValues[1].toLong() * 1000L + m.groupValues[2].padEnd(3, '0').take(3).toLong()
            messages.add(Msg(ms, m.groupValues[3], m.groupValues[4]))
        }
        var sameCount = 0
        for (msg in messages) {
            if (msg.ms < lastEpochMs) continue
            if (msg.ms == lastEpochMs) {
                sameCount++
                if (sameCount <= lastAtSameMs) continue
            } else {
                sameCount = 1
            }
            lastEpochMs = msg.ms
            lastAtSameMs = sameCount
            val body = goDate.replace(msg.text, "").trim()
            if (body.isEmpty()) continue
            if (body.startsWith("Started successfully") || body == "Core stopped") continue
            val level = when (msg.level) {
                "E", "F" -> "Error"
                "W" -> "Warning"
                else -> goLevel.find(body)?.groupValues?.get(1)
            }
            val isError = when (level) {
                "Error" -> true
                "Warning" -> trouble.containsMatchIn(body) && !notice.containsMatchIn(body) && !cut.containsMatchIn(body)
                null -> trouble.containsMatchIn(body) && !body.contains(" accepted ")
                else -> false
            }
            put(body, isError)
        }
    }

    fun markNow() {
        lastEpochMs = System.currentTimeMillis()
        lastAtSameMs = 0
    }
}
