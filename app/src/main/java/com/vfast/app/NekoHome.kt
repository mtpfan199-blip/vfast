package com.vfast.app

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

fun maskAddress(address: String): String {
    val parts = address.split('.')
    return if (parts.size > 1) (parts.dropLast(1) + "***").joinToString(".") else address.take(6) + "***"
}

fun sharedIds(s: UiState): List<String> {
    val ids = s.settings.together
    return if (ids.size > 1 && ids.contains(s.selected)) ids else emptyList()
}

fun isLive(status: String): Boolean = status == Neko.STATUS_ON || status == Neko.STATUS_RECOVERING

fun statusText(status: String): String = when (status) {
    Neko.STATUS_CONNECTING -> "ĐANG KẾT NỐI…"
    Neko.STATUS_ON -> "ĐÃ KẾT NỐI"
    Neko.STATUS_RECOVERING -> "ĐANG KHÔI PHỤC…"
    Neko.STATUS_STOPPING -> "ĐANG NGẮT…"
    else -> "CHƯA KẾT NỐI"
}

fun Subscription.usageText(): String {
    if (total < 0 && expires < 0) return "Hem biết nữa"
    val parts = ArrayList<String>()
    if (used > 0 || total > 0) {
        parts.add(Neko.size(used) + if (total > 0) " / " + Neko.size(total) else "")
    }
    if (expires > 0) parts.add("Hết hạn " + Neko.dateText(expires))
    else if (expires == 0L) parts.add("Chưa kích hoạt")
    return parts.joinToString(" · ")
}

@Composable
fun NekoHome(modifier: Modifier = Modifier) {
    val s by AppState.state.collectAsState()
    var filter by rememberSaveable { mutableStateOf("") }
    var group0 by rememberSaveable { mutableStateOf("") }
    val group = if (group0.isNotEmpty() && s.subscriptions.none { it.id == group0 }) "" else group0
    val servers = s.servers.filter {
        (group.isEmpty() || it.server.sub == group) && it.server.name.lowercase().contains(filter.lowercase())
    }
    val current = s.servers.firstOrNull { it.server.id == s.selected }
    val planId = group.ifEmpty { current?.server?.sub ?: "" }
    val plan = s.subscriptions.firstOrNull { it.id == planId }
    BoxWithConstraints(modifier.fillMaxSize()) {
        if (maxWidth >= 760.dp) {
            Row(Modifier.fillMaxSize().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState())) {
                    HomeLeft(s, servers, plan, filter, { filter = it }, group, { group0 = it }, current)
                }
                Column(Modifier.width(320.dp).verticalScroll(rememberScrollState())) {
                    HomePanel(s, current)
                }
            }
        } else {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp)) {
                HomePanel(s, current)
                Spacer(Modifier.height(14.dp))
                HomeLeft(s, servers, plan, filter, { filter = it }, group, { group0 = it }, current)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HomeLeft(
    s: UiState,
    servers: List<ServerView>,
    plan: Subscription?,
    filter: String,
    onFilter: (String) -> Unit,
    group: String,
    onGroup: (String) -> Unit,
    current: ServerView?,
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            NekoField(
                value = filter,
                onChange = onFilter,
                placeholder = "Tìm máy chủ",
                modifier = Modifier.weight(1f),
            )
            NekoButton(
                "Đo tất cả",
                kind = NekoKind.SKY,
                enabled = !s.measuring && servers.isNotEmpty(),
                small = true,
                onClick = {
                    val ids = servers.map { it.server.id }
                    AppState.play("test")
                    runAttempt { AppState.measure(ids) }
                },
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (s.servers.isNotEmpty()) {
                NekoButton(
                    "Thay Đổi Address",
                    kind = NekoKind.MINT,
                    small = true,
                    modifier = Modifier.weight(1f),
                    onClick = { AppState.openDialog(Dlg.ChangeAddress(null)) },
                )
            }
            NekoButton(
                "Thêm",
                small = true,
                modifier = Modifier.weight(if (s.servers.isNotEmpty()) 0.6f else 1f),
                onClick = { AppState.openDialog(Dlg.Add) },
            )
        }
        if (s.subscriptions.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                NekoChip("Tất cả", group.isEmpty()) { onGroup("") }
                for (sub in s.subscriptions) {
                    NekoChip(sub.name, group == sub.id) { onGroup(sub.id) }
                }
            }
        }
        if (plan != null) UsagePanel(plan)
        if (servers.isNotEmpty()) {
            for (sv in servers) {
                ServerRow(
                    sv = sv,
                    chosen = sv.server.id == s.selected,
                    together = s.settings.together.contains(sv.server.id),
                    onChoose = {
                        if (sv.server.id != s.selected) {
                            AppState.play("select")
                            runAttempt { AppState.selectServer(sv.server.id) }
                        }
                    },
                    onMenu = {
                        AppState.play("open")
                        AppState.openDialog(Dlg.Menu(sv.server))
                    },
                )
            }
        } else if (s.servers.isNotEmpty()) {
            Text(
                "Không tìm thấy máy chủ nào.",
                color = LocalNekoColors.current.soft,
                fontFamily = NekoFont,
                fontSize = 20.sp,
                modifier = Modifier.padding(vertical = 8.dp),
            )
        } else {
            EmptyServers()
        }
    }
}

@Composable
private fun EmptyServers() {
    val c = LocalNekoColors.current
    NekoPanel(fill = c.card, modifier = Modifier.fillMaxWidth(), padH = 22.dp, padV = 24.dp) {
        Column(
            Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Image(painterResource(R.drawable.neko_logo), contentDescription = null, modifier = Modifier.size(110.dp))
            Text("Chưa có máy chủ nào.", color = c.text, fontFamily = NekoFont, fontSize = 22.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                NekoButton("Đăng nhập Neko", onClick = { AppState.openDialog(Dlg.SignIn) })
                NekoButton("Thêm máy chủ", kind = NekoKind.SKY, onClick = { AppState.openDialog(Dlg.Add) })
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ServerRow(sv: ServerView, chosen: Boolean, together: Boolean, onChoose: () -> Unit, onMenu: () -> Unit) {
    val c = LocalNekoColors.current
    val s = sv.server
    Row(
        Modifier
            .fillMaxWidth()
            .background(if (chosen) c.accent else c.ink)
            .padding(2.dp)
            .background(if (chosen) c.chosen else c.card)
            .clickable(onClick = onChoose)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                s.name,
                color = c.text,
                fontFamily = NekoFont,
                fontSize = 22.sp,
                lineHeight = 25.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                maskAddress(s.address) + " : " + s.port,
                color = c.soft,
                fontFamily = NekoFont,
                fontSize = 19.sp,
                lineHeight = 22.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp),
                modifier = Modifier.padding(top = 2.dp),
            ) {
                Text(sv.summary, color = c.accent, fontFamily = NekoFont, fontSize = 19.sp, lineHeight = 22.sp)
                if (sv.decoy.isNotEmpty()) OptionTag("SPOOF SNI", c.accent)
                if (sv.plain) OptionTag("N.T/E", c.soft)
                if (together) OptionTag("GỘP", c.accent)
            }
        }
        if (sv.delay != null) {
            Spacer(Modifier.width(8.dp))
            DelayTag(sv.delay)
        }
        Box(
            Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(6.dp))
                .clickable(onClick = onMenu),
            contentAlignment = Alignment.Center,
        ) {
            Text("⋮", color = c.text, fontFamily = NekoFont, fontSize = 30.sp, lineHeight = 30.sp)
        }
    }
}

@Composable
fun UsagePanel(sub: Subscription, modifier: Modifier = Modifier) {
    val c = LocalNekoColors.current
    val nowSec = System.currentTimeMillis() / 1000L
    val share = if (sub.total > 0) minOf(1.0, sub.used.toDouble() / sub.total.toDouble()) else 0.0
    val left = Math.floor((sub.expires - nowSec) / 86400.0).toInt()
    val unknown = sub.total < 0 || sub.expires < 0

    fun usedValue(): String = if (sub.total < 0 && sub.used == 0L) "Hem biết nữa" else Neko.size(sub.used)
    fun usedDetail(): String = when {
        sub.total < 0 -> ""
        sub.total > 0 -> "/ " + Neko.size(sub.total)
        else -> "/ Không giới hạn"
    }
    fun expiresValue(): String = when {
        sub.expires < 0 -> "Hem biết nữa"
        sub.expires == 0L -> "Chưa kích hoạt"
        left < 0 -> "Đã hết hạn"
        left < 1 -> "Hết hạn hôm nay"
        else -> "Còn $left ngày"
    }
    val expiresDetail = if (sub.expires > 0) Neko.dateText(sub.expires) else ""
    val site = runCatching { android.net.Uri.parse(sub.url).host ?: "" }.getOrDefault("").orEmpty()

    Column(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(6.dp))
            .background(Color(0xB8FFFFFF))
            .border(2.dp, Color(0xFFFFC21A), RoundedCornerShape(6.dp))
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Column(Modifier.weight(1f)) {
                Text("DUNG LƯỢNG", color = Color(0xFF7A4300), fontFamily = NekoFont, fontSize = 19.sp, lineHeight = 22.sp)
                Text(
                    usedValue(),
                    color = if (share >= 0.9) Color(0xFFB3152F) else Color(0xFF2A1830),
                    fontFamily = NekoFont,
                    fontSize = 27.sp,
                    lineHeight = 31.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(usedDetail(), color = Color(0xFF52405E), fontFamily = NekoFont, fontSize = 19.sp, lineHeight = 22.sp, maxLines = 1)
            }
            Column(Modifier.weight(1f)) {
                Text("HẠN DÙNG", color = Color(0xFF7A4300), fontFamily = NekoFont, fontSize = 19.sp, lineHeight = 22.sp)
                Text(
                    expiresValue(),
                    color = if (sub.expires > 0 && left < 3) Color(0xFFB3152F) else Color(0xFF2A1830),
                    fontFamily = NekoFont,
                    fontSize = 27.sp,
                    lineHeight = 31.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(expiresDetail, color = Color(0xFF52405E), fontFamily = NekoFont, fontSize = 19.sp, lineHeight = 22.sp, maxLines = 1)
            }
        }
        if (unknown) {
            Text(
                "Neko hong đọc được thông tin của link này :(",
                color = Color(0xFF52405E),
                fontFamily = NekoFont,
                fontSize = 18.sp,
                lineHeight = 21.sp,
            )
        }
        if (sub.total > 0) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                for (i in 0 until 20) {
                    val on = i < share * 20 && (i == 0 || i + 0.5 < share * 20)
                    val fill = when {
                        !on -> Color(0x33FFFFFF)
                        share >= 0.9 -> Color(0xFFB3152F)
                        share >= 0.7 -> Color(0xFFFFC21A)
                        else -> Color(0xFF2E9E6B)
                    }
                    Box(
                        Modifier
                            .weight(1f)
                            .height(12.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(fill),
                    )
                }
            }
        }
        if (site.isNotEmpty()) {
            Text(
                site,
                color = Color(0xFF0B4F94),
                fontFamily = NekoFont,
                fontSize = 19.sp,
                lineHeight = 22.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.clickable {
                    AppState.play("tap")
                    runAttempt { AppState.openSite(sub.id) }
                },
            )
        }
    }
}

@Composable
fun HomePanel(s: UiState, current: ServerView?) {
    val c = LocalNekoColors.current
    val live = isLive(s.status)
    val shared = sharedIds(s)
    NekoPanel(fill = c.card, modifier = Modifier.fillMaxWidth(), padH = 14.dp, padV = 14.dp) {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            NekoFrame(
                fill = if (s.status == Neko.STATUS_ON) c.chosen else c.card,
                modifier = Modifier.fillMaxWidth().height(150.dp),
            ) {
                Image(
                    painterResource(R.drawable.neko_logo),
                    contentDescription = "Neko",
                    modifier = Modifier.size(124.dp).align(Alignment.Center),
                )
            }
            Text(
                statusText(s.status),
                color = when (s.status) {
                    Neko.STATUS_ON -> c.good
                    Neko.STATUS_RECOVERING -> c.bad
                    else -> c.text
                },
                fontFamily = NekoFont,
                fontSize = 30.sp,
                lineHeight = 34.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
            Text(
                when {
                    shared.isNotEmpty() -> "Gộp tốc độ: ${shared.size} máy chủ"
                    current != null -> current.server.name
                    else -> "Hãy thêm máy chủ để bắt đầu."
                },
                color = c.soft,
                fontFamily = NekoFont,
                fontSize = 20.sp,
                lineHeight = 23.sp,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth(),
            )
            if (s.message.isNotEmpty()) {
                Text(
                    explain(s.message),
                    color = c.bad,
                    fontFamily = NekoFont,
                    fontSize = 19.sp,
                    lineHeight = 22.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Rates(s, live)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                NekoButton(
                    if (s.measuring) "Đang đo…" else "ĐO TRỄ",
                    kind = NekoKind.SKY,
                    enabled = !s.measuring && current != null,
                    small = true,
                    modifier = Modifier.weight(1.15f),
                    onClick = {
                        val id = s.selected
                        AppState.play("test")
                        runAttempt { AppState.measure(listOf(id)) }
                    },
                )
                NekoButton(
                    "Nhật ký",
                    kind = NekoKind.PLAIN,
                    small = true,
                    modifier = Modifier.weight(1f),
                    onClick = {
                        AppState.play("select")
                        AppState.go("log")
                    },
                )
                NekoButton(
                    "♪",
                    kind = if (s.settings.sounds) NekoKind.SKY else NekoKind.PLAIN,
                    small = true,
                    modifier = Modifier.weight(0.55f),
                    onClick = {
                        AppState.play(if (s.settings.sounds) "toggle_off" else "toggle_on")
                        runAttempt {
                            val changed = s.settings.deepCopy()
                            changed.sounds = !s.settings.sounds
                            AppState.saveSettings(changed)
                        }
                    },
                )
            }
            NekoButton(
                if (live) "NGẮT" else "KẾT NỐI",
                kind = if (live) NekoKind.PINK else NekoKind.GOLD,
                enabled = live || s.status == Neko.STATUS_OFF,
                big = true,
                modifier = Modifier.fillMaxWidth(),
                onClick = {
                    if (live) AppState.requestDisconnect() else AppState.requestConnect()
                },
            )
        }
    }
}

@Composable
fun Rates(s: UiState, live: Boolean) {
    val traffic by AppState.traffic.collectAsState()
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(s.status, s.since) {
        while (true) {
            now = System.currentTimeMillis()
            delay(1000)
        }
    }
    val seconds = if (live && s.since > 0) maxOf(0L, (now - s.since) / 1000L) else 0L
    val two = { n: Long -> n.toString().padStart(2, '0') }
    val timeValue = (if (seconds >= 3600) "${seconds / 3600}:" else "") +
        two((seconds % 3600) / 60) + ":" + two(seconds % 60)
    val timeDetail = if (seconds > 0) SimpleDateFormat("HH:mm", Locale.US).format(Date(s.since)) else ""

    Row(
        Modifier
            .fillMaxWidth()
            .background(Color(0xFF2A1830))
            .padding(horizontal = 2.dp, vertical = 7.dp),
    ) {
        RateCell("Thời gian", timeValue, timeDetail, Color(0xFFFFD34D), Modifier.weight(0.85f))
        RateCell("↓ Tải xuống", Neko.size(traffic.down) + "/s", Neko.size(traffic.received), Color(0xFF6FF0B4), Modifier.weight(1f))
        RateCell("↑ Tải lên", Neko.size(traffic.up) + "/s", Neko.size(traffic.sent), Color(0xFF8FD3FF), Modifier.weight(1f))
    }
}

@Composable
private fun RateCell(name: String, value: String, detail: String, valueColor: Color, modifier: Modifier = Modifier) {
    Column(modifier.padding(horizontal = 2.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(name, color = Color(0xFFD8C8E2), fontFamily = NekoFont, fontSize = 16.sp, lineHeight = 18.sp, maxLines = 1)
        Text(value, color = valueColor, fontFamily = NekoFont, fontSize = 23.sp, lineHeight = 26.sp, maxLines = 1)
        Text(detail, color = Color(0xFFD8C8E2), fontFamily = NekoFont, fontSize = 16.sp, lineHeight = 18.sp, maxLines = 1)
    }
}
