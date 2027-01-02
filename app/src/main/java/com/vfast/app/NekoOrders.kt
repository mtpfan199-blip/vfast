package com.vfast.app

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val KINDS: List<Pair<String, List<String>?>> = listOf(
    "Tất cả" to null,
    "Hoàn tất" to listOf("completed"),
    "Đang xử lý" to listOf("processing"),
    "Chờ xử lý" to listOf("pending"),
    "Đã huỷ" to listOf("cancelled", "cancelled_no_refund"),
)

fun money(n: Long): String = String.format(Locale.US, "%,d", n).replace(',', '.') + "₫"

fun orderTime(text: String): String {
    val m = Regex("^(\\d+)-(\\d+)-(\\d+)[T ](\\d+:\\d+)").find(text)
    return if (m != null) {
        val (y, mo, d, time) = m.destructured
        "$time $d/$mo/$y"
    } else text
}

fun remainingText(seconds: Long): String {
    val s = maxOf(0L, seconds)
    return when {
        s < 3600 -> "${maxOf(1L, s / 60)} phút"
        s < 86400 -> "${s / 3600} giờ ${(s % 3600) / 60} phút"
        else -> "${s / 86400} ngày ${(s % 86400) / 3600} giờ"
    }
}

private fun fullTime(seconds: Long): String =
    SimpleDateFormat("HH:mm:ss dd/MM/yyyy", Locale.US).format(Date(seconds * 1000L))

private fun JSONObject.num(key: String, fallback: Long = 0L): Long {
    val v = opt(key)
    return when (v) {
        is Number -> v.toLong()
        is String -> v.toLongOrNull() ?: fallback
        else -> fallback
    }
}

private fun JSONObject.myStr(key: String): String = if (isNull(key)) "" else optString(key, "")

private fun statusName(status: String): String? = KINDS.firstOrNull { it.second?.contains(status) == true }?.first

@Composable
fun StatusPill(status: String) {
    val c = LocalNekoColors.current
    val name = statusName(status)
    val (fill, fg) = when {
        status == "completed" -> c.mint to c.on
        name == "Đã huỷ" -> c.pink to c.on
        else -> c.gold to c.on
    }
    NekoPill(name ?: status, fill, fg)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OrdersPanel(account: AccountView) {
    val c = LocalNekoColors.current
    val o by AppState.ordersState.collectAsState()
    var filter by rememberSaveable { mutableStateOf("Tất cả") }
    LaunchedEffect(account.user) {
        if (o.user != account.user && !o.loading) AppState.loadOrders(false)
    }
    val wanted = KINDS.firstOrNull { it.first == filter }?.second
    val list = o.list
    val shown = list?.filter { wanted == null || wanted.contains(it.myStr("status")) } ?: emptyList()

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            "Bấm vào đơn để xem UUID và các link đăng ký.",
            color = c.soft,
            fontFamily = NekoFont,
            fontSize = 18.sp,
            lineHeight = 21.sp,
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for ((name, _) in KINDS) {
                NekoChip(name, filter == name) { filter = name }
            }
        }
        if (list == null && o.problem.isEmpty() && o.loading) {
            Text("Đang tải…", color = c.soft, fontFamily = NekoFont, fontSize = 20.sp)
        }
        if (list != null && shown.isEmpty()) {
            Text("Không có đơn nào ở mục này.", color = c.soft, fontFamily = NekoFont, fontSize = 20.sp)
        }
        for (order in shown) OrderRow(order)
        if (o.problem.isNotEmpty()) {
            Text(o.problem, color = c.bad, fontFamily = NekoFont, fontSize = 20.sp, lineHeight = 23.sp)
        }
        if (o.more || o.problem.isNotEmpty()) {
            NekoButton(
                if (list != null) "Xem thêm đơn cũ" else "Tải lại",
                kind = NekoKind.PLAIN,
                enabled = !o.loading,
                small = true,
                onClick = { AppState.loadOrders(list != null) },
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OrderRow(order: JSONObject) {
    val c = LocalNekoColors.current
    val plans = order.myStr("plan")
    val product = order.myStr("product")
    val title = plans.ifEmpty { product }
    val sub = listOf(if (plans.isNotEmpty()) product else "", orderTime(order.myStr("created")))
        .filter { it.isNotEmpty() }.joinToString(" · ")
    val status = order.myStr("status")
    val renewed = order.num("renewed").toInt()
    val alerts = ArrayList<JSONObject>()
    order.optJSONArray("alerts")?.let { a ->
        for (i in 0 until a.length()) {
            val alert = a.optJSONObject(i) ?: continue
            val kind = alert.myStr("kind")
            if (alerts.none { it.myStr("kind") == kind }) alerts.add(alert)
        }
    }
    Row(
        Modifier
            .fillMaxWidth()
            .background(c.ink)
            .padding(2.dp)
            .background(c.card)
            .clickable {
                AppState.play("open")
                AppState.openDialog(Dlg.Order(order))
            }
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, color = c.text, fontFamily = NekoFont, fontSize = 21.sp, lineHeight = 24.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (sub.isNotEmpty()) {
                Text(sub, color = c.soft, fontFamily = NekoFont, fontSize = 17.sp, lineHeight = 20.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                StatusPill(status)
                if (renewed > 0) NekoPill("Đã gia hạn $renewed lần", c.sky, c.on)
                for (a in alerts) {
                    val kind = a.myStr("kind")
                    val level = a.num("level").toInt()
                    val text = if (kind == "data") {
                        if (level >= 2) "Đã hết dung lượng" else "Đã dùng ${a.num("pct")}% dung lượng"
                    } else {
                        if (level >= 2) "Đã hết hạn" else remainingText(a.num("left"))
                    }
                    val fill = if (level > 0) c.pink else c.gold
                    NekoPill(text, fill, c.on)
                }
            }
        }
        Text(
            money(order.num("amount")),
            color = c.accent,
            fontFamily = NekoFont,
            fontSize = 21.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(start = 8.dp),
        )
    }
}

@Composable
fun Fact(name: String, value: @Composable () -> Unit) {
    val c = LocalNekoColors.current
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(name, color = c.soft, fontFamily = NekoFont, fontSize = 20.sp, modifier = Modifier.width(112.dp))
        Box(Modifier.weight(1f)) { value() }
    }
}

@Composable
fun FactText(name: String, value: String) {
    val c = LocalNekoColors.current
    Fact(name) {
        Text(value, color = c.text, fontFamily = NekoFont, fontSize = 20.sp, lineHeight = 23.sp)
    }
}

@Composable
fun CopyLine(name: String, value: String, modifier: Modifier = Modifier) {
    val c = LocalNekoColors.current
    val ctx = LocalContext.current
    Column(modifier.fillMaxWidth()) {
        if (name.isNotEmpty()) {
            Text(name, color = c.soft, fontFamily = NekoFont, fontSize = 17.sp, lineHeight = 20.sp, modifier = Modifier.padding(bottom = 2.dp))
        }
        Row(
            Modifier
                .fillMaxWidth()
                .background(c.field)
                .border(2.dp, c.ink)
                .clickable {
                    AppState.play("tap")
                    copyText(ctx, value)
                }
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                value,
                color = c.text,
                fontFamily = NekoFont,
                fontSize = 19.sp,
                lineHeight = 22.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Text(
                "Sao chép",
                color = c.accent,
                fontFamily = NekoFont,
                fontSize = 19.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(start = 8.dp),
            )
        }
    }
}

@Composable
private fun RenewalRow(r: JSONObject) {
    val c = LocalNekoColors.current
    val kind = r.myStr("kind")
    val title = (if (kind == "reset") "Đặt lại GB" else "+${r.num("days")} ngày") + " · " + money(r.num("amount")) + " · " +
        (if (r.optBoolean("refunded")) "Đã hoàn tiền" else if (r.myStr("status") == "completed") "Thành công" else "Đang xử lý")
    Column(Modifier.fillMaxWidth().background(c.field).border(2.dp, c.ink.copy(alpha = 0.15f)).padding(8.dp)) {
        Text(title, color = c.text, fontFamily = NekoFont, fontSize = 20.sp, lineHeight = 23.sp)
        Text(
            "${orderTime(r.myStr("at"))} · ${r.myStr("trans_id")} · UUID ${r.myStr("uuid8")}…",
            color = c.soft, fontFamily = NekoFont, fontSize = 17.sp, lineHeight = 20.sp,
        )
        val expires = r.num("expires")
        if (expires > 0) {
            Text("Hạn mới: ${orderTime(r.myStr("expires"))}", color = c.soft, fontFamily = NekoFont, fontSize = 17.sp, lineHeight = 20.sp)
        }
    }
}

@Composable
private fun KeyCard(key: JSONObject) {
    val c = LocalNekoColors.current
    val now = System.currentTimeMillis() / 1000.0
    val status = key.myStr("status")
    val expires = key.num("expires")
    val state: Pair<String, Color> = when (status) {
        "pending" -> "Chưa kích hoạt · gói ${key.num("days")} ngày, tính từ lần kết nối đầu tiên" to c.accent
        "expired" -> "Đã hết hạn" to c.bad
        "depleted" -> "Đã hết dung lượng" to c.bad
        "busy" -> "Chưa xem được hạn dùng lúc này." to c.accent
        "gone" -> "không còn trên hệ thống" to c.bad
        "disabled" -> "đang bị tạm khóa, hãy nhắn Admin" to c.bad
        else -> {
            val left = expires - now
            "Còn ${remainingText(left.toLong())} · hết hạn lúc ${fullTime(expires)}" to if (left < 86400) c.bad else c.good
        }
    }
    val groups = ArrayList<JSONObject>()
    key.optJSONArray("groups")?.let { a ->
        for (i in 0 until a.length()) a.optJSONObject(i)?.takeIf { it.myStr("url").isNotEmpty() }?.let { groups.add(it) }
    }
    Column(
        Modifier
            .fillMaxWidth()
            .background(c.field)
            .border(2.dp, c.ink)
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        CopyLine("UUID", key.myStr("uuid"))
        Text(state.first, color = state.second, fontFamily = NekoFont, fontSize = 19.sp, lineHeight = 22.sp)
        if (status != "busy" && status != "gone") {
            val quota = key.num("quota")
            Text(
                "Dung lượng: ${Neko.size(key.num("used"))} / ${if (quota > 0) Neko.size(quota) else "Không giới hạn"}",
                color = c.soft, fontFamily = NekoFont, fontSize = 19.sp, lineHeight = 22.sp,
            )
        }
        val region = key.myStr("region")
        if (region.isNotEmpty()) {
            Text("Máy chủ: $region", color = c.soft, fontFamily = NekoFont, fontSize = 19.sp, lineHeight = 22.sp)
        }
        if (groups.isNotEmpty()) {
            for (g in groups) {
                CopyLine("${g.myStr("key").uppercase(Locale.US)} · ${g.num("count")} cấu hình", g.myStr("url"))
            }
        } else {
            val url = key.myStr("url")
            if (url.isNotEmpty()) CopyLine("Link đăng ký", url)
        }
    }
}

@Composable
private fun Renewals(list: List<JSONObject>) {
    val c = LocalNekoColors.current
    if (list.isEmpty()) return
    var opened by remember { mutableStateOf(false) }
    val paid = list.filter { !it.optBoolean("refunded") && it.myStr("status") == "completed" }.sumOf { it.num("amount") }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Lịch sử gia hạn (${list.size})", color = c.text, fontFamily = NekoFont, fontSize = 20.sp)
        RenewalRow(list[0])
        if (opened) for (i in 1 until list.size) RenewalRow(list[i])
        Text("Tổng đã trả: ${money(paid)}", color = c.soft, fontFamily = NekoFont, fontSize = 17.sp)
        if (list.size > 1 && !opened) {
            NekoButton(
                "Xem thêm ${list.size - 1} lần trước",
                kind = NekoKind.PLAIN,
                small = true,
                onClick = {
                    AppState.play("open")
                    opened = true
                },
            )
        }
    }
}

@Composable
fun OrderDetail(order: JSONObject) {
    val c = LocalNekoColors.current
    var loading by remember { mutableStateOf(true) }
    var failed by remember { mutableStateOf("") }
    var full by remember { mutableStateOf<JSONObject?>(null) }

    LaunchedEffect(Unit) {
        val id = order.num("id").toString()
        try {
            val r = withContext(Dispatchers.IO) { AppState.orderDetail(id) }
            if (r != null) full = r else failed = "Có lỗi xảy ra."
        } catch (t: Throwable) {
            failed = t.message ?: "Có lỗi xảy ra."
        }
        loading = false
    }

    val status = order.myStr("status")
    FactText("Mã đơn", order.myStr("trans_id").ifEmpty { "#" + order.num("id") })
    Fact("Trạng thái") { StatusPill(status) }
    FactText("Số lượng", order.num("quantity").toString())
    FactText("Thanh toán", money(order.num("amount")))
    FactText("Ngày đặt", orderTime(order.myStr("created")))
    val completed = order.myStr("completed")
    if (completed.isNotEmpty()) FactText("Hoàn tất", orderTime(completed))

    if (loading) {
        Text("Đang tải…", color = c.soft, fontFamily = NekoFont, fontSize = 20.sp)
        return
    }
    if (failed.isNotEmpty() && full == null) {
        Text(failed, color = c.bad, fontFamily = NekoFont, fontSize = 20.sp)
        return
    }
    val f = full ?: return
    val lifetime = f.optBoolean("lifetime")
    val ends = f.myStr("ends")
    if (lifetime) FactText("Hạn theo gói", "Vĩnh viễn") else if (ends.isNotEmpty()) FactText("Hạn theo gói", orderTime(ends))

    val keys = ArrayList<JSONObject>()
    f.optJSONArray("keys")?.let { a -> for (i in 0 until a.length()) a.optJSONObject(i)?.let { keys.add(it) } }
    val texts = ArrayList<String>()
    f.optJSONArray("texts")?.let { a -> for (i in 0 until a.length()) { val t = a.optString(i, ""); if (t.isNotEmpty()) texts.add(t) } }
    val renewals = ArrayList<JSONObject>()
    f.optJSONArray("renewals")?.let { a -> for (i in 0 until a.length()) a.optJSONObject(i)?.let { renewals.add(it) } }

    if (keys.isEmpty() && texts.isEmpty()) {
        Text(
            if (f.myStr("status") == "completed") "Đơn này chưa có chìa khóa hiển thị. Bạn nhắn Neko hỗ trợ giúp nhé!"
            else "Đơn đang được xử lý, chìa khóa sẽ hiện ở đây khi Neko chuẩn bị xong.",
            color = c.text, fontFamily = NekoFont, fontSize = 20.sp, lineHeight = 23.sp,
        )
    }
    for (key in keys) KeyCard(key)
    val usable = keys.any { k ->
        val st = k.myStr("status")
        k.myStr("url").isNotEmpty() && st != "expired" && st != "gone" && st != "disabled"
    }
    if (usable) {
        Text(
            "Bấm đồng bộ, app tự thêm mỗi loại cấu hình một gói: TIKTOK, VNPT và VIETTEL.",
            color = c.soft, fontFamily = NekoFont, fontSize = 18.sp, lineHeight = 21.sp,
        )
        NekoButton(
            "Đồng bộ ngay",
            kind = NekoKind.SKY,
            onClick = {
                AppState.closeDialog()
                runTask { AppState.syncWithToast() }
            },
        )
    }
    for (text in texts) CopyLine("Thông tin tài khoản", text)
    Renewals(renewals)
}
