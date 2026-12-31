package com.vfast.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.VpnService
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.URL

private val Ink = Color(0xFF14110F)
private val Band = Color(0xFF1D1815)
private val Line = Color(0xFF332B25)
private val Bone = Color(0xFFECE3D6)
private val Muted = Color(0xFF9A8C7C)
private val Ember = Color(0xFFD9734A)
private val Moss = Color(0xFF7E9B6B)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { VFastApp() }
    }
}

@Composable
private fun VFastApp() {
    val ctx = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()

    val profiles = remember { mutableStateListOf<Profile>().apply { addAll(ProfileStore.load(ctx)) } }
    var selectedId by remember { mutableStateOf(ProfileStore.selected(ctx).ifBlank { profiles.firstOrNull()?.id ?: "" }) }
    var linkText by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var subUrl by remember { mutableStateOf(ProfileStore.subscriptionUrl(ctx)) }
    var busyImport by remember { mutableStateOf(false) }
    var autoMobile by remember { mutableStateOf(ProfileStore.autoMobile(ctx)) }
    var autoWifi by remember { mutableStateOf(ProfileStore.autoWifi(ctx)) }
    var lanShare by remember { mutableStateOf(ProfileStore.lanShare(ctx)) }

    val status by AppState.status.collectAsState()
    val logs by AppState.logs.collectAsState()
    val connectedAt by AppState.connectedAt.collectAsState()

    val notifPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notifPerm.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    val vpnConsent = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        if (res.resultCode == android.app.Activity.RESULT_OK) {
            val p = profiles.firstOrNull { it.id == selectedId }
            if (p != null) VFastService.connect(ctx, p)
        } else {
            AppState.log("Bạn chưa đồng ý tạo VPN")
        }
    }

    fun toggle() {
        when (status) {
            VpnStatus.CONNECTED, VpnStatus.CONNECTING -> VFastService.disconnect(ctx)
            else -> {
                val p = profiles.firstOrNull { it.id == selectedId }
                if (p == null) {
                    error = "Chưa có cấu hình để kết nối"
                    return
                }
                val consent = VpnService.prepare(ctx)
                if (consent != null) vpnConsent.launch(consent) else VFastService.connect(ctx, p)
            }
        }
    }

    suspend fun fetchBody(url: String): String = withContext(Dispatchers.IO) {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15000
            readTimeout = 20000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "VFast/1.0")
            setRequestProperty("Accept", "*/*")
        }
        try {
            val code = conn.responseCode
            if (code !in 200..299) throw IllegalStateException("Máy chủ trả về HTTP $code")
            conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }

    fun importSubscription(url: String, announce: Boolean) {
        scope.launch {
            busyImport = true
            error = null
            try {
                val body = fetchBody(url)
                val incoming = LinkParser.parseBulk(body)
                profiles.clear()
                profiles.addAll(incoming)
                selectedId = profiles.first().id
                ProfileStore.select(ctx, selectedId)
                ProfileStore.save(ctx, profiles)
                ProfileStore.saveSubscription(ctx, url)
                subUrl = url
                linkText = ""
                AppState.log("Đã nhập ${incoming.size} máy chủ từ đăng ký")
                if (announce) AppState.log("Nguồn: ${URL(url).host}")
            } catch (t: Throwable) {
                error = "Không tải được đăng ký: ${t.message ?: t.javaClass.simpleName}"
            } finally {
                busyImport = false
            }
        }
    }

    fun addLink(raw: String) {
        val text = raw.trim()
        if (text.isEmpty()) {
            error = "Dán link vào trước đã"
            return
        }
        if (text.startsWith("http://", true) || text.startsWith("https://", true)) {
            importSubscription(text, announce = true)
            return
        }
        runCatching { LinkParser.parse(text) }.onSuccess { p ->
            profiles.add(p)
            selectedId = p.id
            ProfileStore.select(ctx, p.id)
            ProfileStore.save(ctx, profiles)
            linkText = ""
            error = null
            AppState.log("Đã thêm ${p.name} (${p.protocol})")
        }.onFailure { e ->
            error = e.message ?: "Link không hợp lệ"
        }
    }

    LaunchedEffect(Unit) {
        AutoConnectService.sync(ctx)
        val saved = ProfileStore.subscriptionUrl(ctx)
        if (saved.isNotBlank()) {
            val age = System.currentTimeMillis() - ProfileStore.subscriptionUpdatedAt(ctx)
            if (age > 12L * 60 * 60 * 1000) importSubscription(saved, announce = false)
        }
    }

    Box(Modifier.fillMaxSize().background(Ink)) {
        Column(
            Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp)
        ) {
            Row(
                Modifier.fillMaxWidth().padding(top = 20.dp, bottom = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    "VFAST",
                    color = Bone,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 6.sp,
                    fontFamily = FontFamily.Monospace
                )
                Text("v1.2.0", color = Muted, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
            }
            Rule()

            Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                Spacer(Modifier.height(20.dp))
                SectionLabel("MÁY CHỦ")

                if (profiles.isEmpty()) {
                    Text(
                        "Chưa có cấu hình. Dán link vless / vmess / trojan / ss bên dưới.",
                        color = Muted,
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                        modifier = Modifier.padding(vertical = 14.dp)
                    )
                }

                profiles.forEach { p ->
                    val selected = p.id == selectedId
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(4.dp))
                            .clickable {
                                selectedId = p.id
                                ProfileStore.select(ctx, p.id)
                            }
                            .padding(vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            Modifier
                                .width(3.dp)
                                .height(30.dp)
                                .clip(RoundedCornerShape(2.dp))
                                .background(if (selected) Ember else Color.Transparent)
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                p.name,
                                color = if (selected) Bone else Muted,
                                fontSize = 15.sp,
                                fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                p.subtitle(),
                                color = Muted.copy(alpha = 0.75f),
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Text(
                            "Bỏ",
                            color = Muted,
                            fontSize = 12.sp,
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .clickable {
                                    profiles.remove(p)
                                    if (selectedId == p.id) selectedId = profiles.firstOrNull()?.id ?: ""
                                    ProfileStore.select(ctx, selectedId)
                                    ProfileStore.save(ctx, profiles)
                                    if (status != VpnStatus.DISCONNECTED) VFastService.disconnect(ctx, manual = false)
                                }
                                .padding(horizontal = 8.dp, vertical = 6.dp)
                        )
                    }
                    Rule()
                }

                Spacer(Modifier.height(22.dp))
                SectionLabel("THÊM LINK")

                Box(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(4.dp))
                        .background(Band)
                        .padding(horizontal = 14.dp, vertical = 13.dp)
                ) {
                    if (linkText.isEmpty()) {
                        Text("vless://… hoặc https://… (link đăng ký)", color = Muted.copy(alpha = 0.55f), fontSize = 13.sp, fontFamily = FontFamily.Monospace)
                    }
                    BasicTextField(
                        value = linkText,
                        onValueChange = { linkText = it; error = null },
                        textStyle = TextStyle(color = Bone, fontSize = 13.sp, fontFamily = FontFamily.Monospace),
                        cursorBrush = SolidColor(Ember),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    QuietAction(if (busyImport) "Đang tải…" else "Dán") {
                        val clip = clipboard.getText()?.text
                        if (clip.isNullOrBlank()) error = "Bộ nhớ tạm trống" else linkText = clip
                    }
                    Spacer(Modifier.width(18.dp))
                    QuietAction("Thêm") { if (!busyImport) addLink(linkText) }
                    Spacer(Modifier.width(18.dp))
                    QuietAction("Xoá ô") { linkText = ""; error = null }
                    if (subUrl.isNotBlank()) {
                        Spacer(Modifier.width(18.dp))
                        QuietAction("Cập nhật") { if (!busyImport) importSubscription(subUrl, announce = true) }
                    }
                }
                if (subUrl.isNotBlank()) {
                    Text(
                        "Nguồn: ${subUrl.take(48)}${if (subUrl.length > 48) "…" else ""}",
                        color = Muted.copy(alpha = 0.7f),
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 6.dp)
                    )
                }
                error?.let {
                    Text(it, color = Ember, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp))
                }

                Spacer(Modifier.height(22.dp))
                SectionLabel("TỰ ĐỘNG")
                Spacer(Modifier.height(4.dp))
                ToggleRow("Tự kết nối khi dùng 4G", "Đo máy chủ nhanh nhất rồi kết nối", autoMobile) { v ->
                    autoMobile = v
                    ProfileStore.setAutoMobile(ctx, v)
                    AppState.log(if (v) "Bật tự kết nối 4G" else "Tắt tự kết nối 4G")
                }
                Rule()
                ToggleRow("Tắt khi có Wi-Fi", "Ngắt tunnel khi vào Wi-Fi", autoWifi) { v ->
                    autoWifi = v
                    ProfileStore.setAutoWifi(ctx, v)
                    AppState.log(if (v) "Bật tắt khi có Wi-Fi" else "Tắt tắt khi có Wi-Fi")
                }
                Rule()
                val lanIp = remember { localIpv4() }
                ToggleRow("Chia sẻ LAN (SOCKS5 :10808)", if (lanIp != null) "Máy khác dùng $lanIp:10808" else "Chưa có địa chỉ Wi-Fi", lanShare) { v ->
                    lanShare = v
                    ProfileStore.setLanShare(ctx, v)
                    AppState.log(if (v) "Bật chia sẻ LAN, kết nối lại để áp dụng" else "Tắt chia sẻ LAN, kết nối lại để áp dụng")
                }
                Rule()

                Spacer(Modifier.height(26.dp))

                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    ConnectButton(status, ::toggle)
                }

                StatusLine(status, connectedAt)

                Spacer(Modifier.height(26.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    SectionLabel("NHẬT KÝ")
                    QuietAction("Xoá") { AppState.clearLogs() }
                }
                Spacer(Modifier.height(8.dp))
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(4.dp))
                        .background(Band)
                        .padding(12.dp)
                ) {
                    if (logs.isEmpty()) {
                        Text("Chưa có gì.", color = Muted.copy(alpha = 0.6f), fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                    }
                    logs.takeLast(7).forEach {
                        Text(it, color = Muted, fontSize = 10.sp, lineHeight = 15.sp, fontFamily = FontFamily.Monospace)
                    }
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}

@Composable
private fun Rule() {
    Box(Modifier.fillMaxWidth().height(1.dp).background(Line))
}

@Composable
private fun SectionLabel(text: String) {
    Text(text, color = Ember, fontSize = 10.sp, letterSpacing = 2.sp, fontWeight = FontWeight.Medium, fontFamily = FontFamily.Monospace)
}

@Composable
private fun QuietAction(label: String, onClick: () -> Unit) {
    Text(
        label,
        color = Bone,
        fontSize = 13.sp,
        modifier = Modifier
            .clip(RoundedCornerShape(4.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 2.dp, vertical = 6.dp)
    )
}

@Composable
private fun ToggleRow(title: String, hint: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, color = Bone, fontSize = 14.sp)
            Text(hint, color = Muted, fontSize = 11.sp, lineHeight = 15.sp)
        }
        Spacer(Modifier.width(12.dp))
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Ink,
                checkedTrackColor = Moss,
                uncheckedThumbColor = Muted,
                uncheckedTrackColor = Band,
                uncheckedBorderColor = Line
            )
        )
    }
}

private fun localIpv4(): String? {
    return runCatching {
        val candidates = ArrayList<Pair<String, String>>()
        for (ni in NetworkInterface.getNetworkInterfaces()) {
            if (!ni.isUp || ni.isLoopback) continue
            for (addr in ni.inetAddresses) {
                if (addr is Inet4Address && !addr.isLoopbackAddress && addr.isSiteLocalAddress) {
                    candidates.add(ni.name to (addr.hostAddress ?: ""))
                }
            }
        }
        (candidates.firstOrNull { it.first.startsWith("wlan") } ?: candidates.firstOrNull())?.second
    }.getOrNull()
}

@Composable
private fun ConnectButton(status: VpnStatus, onClick: () -> Unit) {
    val connected = status == VpnStatus.CONNECTED
    val busy = status == VpnStatus.CONNECTING || status == VpnStatus.DISCONNECTING
    val label = when (status) {
        VpnStatus.DISCONNECTED -> "KẾT NỐI"
        VpnStatus.CONNECTING -> "ĐANG NỐI"
        VpnStatus.CONNECTED -> "NGẮT"
        VpnStatus.DISCONNECTING -> "ĐANG NGẮT"
    }
    Box(
        Modifier
            .size(152.dp)
            .clip(CircleShape)
            .background(if (connected) Moss else Band)
            .border(1.5.dp, if (connected) Moss else if (busy) Muted else Ember, CircleShape)
            .clickable(enabled = !busy, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            label,
            color = if (connected) Ink else Bone,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 2.sp,
            fontFamily = FontFamily.Monospace
        )
    }
}

@Composable
private fun StatusLine(status: VpnStatus, connectedAt: Long) {
    val elapsed by produceState("", connectedAt) {
        while (connectedAt > 0L) {
            val s = (System.currentTimeMillis() - connectedAt) / 1000
            value = String.format("%02d:%02d:%02d", s / 3600, (s % 3600) / 60, s % 60)
            delay(1000)
        }
        if (connectedAt == 0L) value = ""
    }
    val (dot, text) = when (status) {
        VpnStatus.CONNECTED -> Moss to "Đang chạy"
        VpnStatus.CONNECTING -> Ember to "Đang kết nối"
        VpnStatus.DISCONNECTING -> Ember to "Đang ngắt"
        else -> Muted to "Chưa kết nối"
    }
    Row(Modifier.fillMaxWidth().padding(top = 16.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(7.dp).clip(CircleShape).background(dot))
        Spacer(Modifier.width(8.dp))
        Text(text, color = Muted, fontSize = 12.sp)
        if (elapsed.isNotEmpty()) {
            Spacer(Modifier.width(10.dp))
            Text(elapsed, color = Bone, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
        }
    }
}
