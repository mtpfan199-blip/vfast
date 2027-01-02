package com.vfast.app

import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun rememberAvatarBitmap(bytes: ByteArray?): ImageBitmap? = remember(bytes) {
    if (bytes == null) null
    else runCatching { BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap() }.getOrNull()
}

@Composable
fun AccountAvatar(a: AccountView, size: Dp, modifier: Modifier = Modifier, square: Boolean = false) {
    val c = LocalNekoColors.current
    val bytes by AppState.avatar.collectAsState()
    val shape = if (square) androidx.compose.foundation.shape.RoundedCornerShape(6.dp) else androidx.compose.foundation.shape.RoundedCornerShape(0.dp)
    if (a.image.isNotEmpty() && bytes != null) {
        val bmp = rememberAvatarBitmap(bytes)
        if (bmp != null) {
            Image(
                bitmap = bmp,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = modifier
                    .size(size)
                    .clip(shape)
                    .border(3.dp, c.ink)
                    .background(c.field),
            )
            return
        }
    }
    if (a.seed.isNotEmpty()) {
        NekoCatView(
            seed = a.seed,
            modifier = modifier
                .size(size)
                .border(3.dp, c.ink),
        )
    }
}

private val SYNC_FORMAT = SimpleDateFormat("HH:mm:ss dd/MM/yyyy", Locale.US)

@Composable
fun AccountPanel(s: UiState) {
    val c = LocalNekoColors.current
    val a = s.account
    if (a == null) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(Modifier.weight(1f)) {
                NekoCaption("Chưa đăng nhập", "Đăng nhập để xem đơn hàng và tự thêm gói của bạn vào app. Không bắt buộc.")
            }
            NekoButton("Đăng nhập", small = true, onClick = { AppState.openDialog(Dlg.SignIn) })
        }
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (!a.ended && a.seed.isNotEmpty()) {
                Box(
                    Modifier.clip(androidx.compose.foundation.shape.RoundedCornerShape(4.dp)).clickable {
                        AppState.play("open")
                        AppState.openDialog(Dlg.Avatar(a))
                    },
                ) {
                    AccountAvatar(a, 60.dp)
                }
            } else {
                AccountAvatar(a, 60.dp)
            }
            Column(Modifier.weight(1f)) {
                Text(
                    if (a.name == a.user || a.name.isEmpty()) a.user else "${a.name} (${a.user})",
                    color = c.text,
                    fontFamily = NekoFont,
                    fontSize = 21.sp,
                    lineHeight = 24.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val detail = when {
                    a.ended -> "Phiên đăng nhập đã hết hạn, hãy đăng nhập lại."
                    a.message.isNotEmpty() -> explain(a.message)
                    a.syncedMs > 0 -> "Đồng bộ lúc " + SYNC_FORMAT.format(Date(a.syncedMs))
                    else -> ""
                }
                if (detail.isNotEmpty()) {
                    Text(
                        detail,
                        color = if (a.ended || a.message.isNotEmpty()) c.bad else c.soft,
                        fontFamily = NekoFont,
                        fontSize = 17.sp,
                        lineHeight = 20.sp,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
            }
            if (!a.ended) {
                NekoButton(
                    "✎ Đổi avatar",
                    kind = NekoKind.SKY,
                    small = true,
                    onClick = {
                        AppState.play("open")
                        AppState.openDialog(Dlg.ChangeAvatar(a))
                    },
                )
            }
        }
        if (!a.ended) {
            val plans = s.subscriptions.filter { it.plan.isNotEmpty() }
            if (plans.isNotEmpty()) {
                for (p in plans) {
                    Column(Modifier.padding(top = 2.dp)) {
                        Text(p.name, color = c.text, fontFamily = NekoFont, fontSize = 20.sp, lineHeight = 23.sp)
                        Text(p.usageText(), color = c.soft, fontFamily = NekoFont, fontSize = 18.sp, lineHeight = 21.sp)
                    }
                }
            } else {
                Text("Chưa có gói nào đang chạy.", color = c.soft, fontFamily = NekoFont, fontSize = 20.sp)
            }
            if (a.unusable.isNotEmpty()) {
                Column {
                    Text("Không dùng được", color = c.soft, fontFamily = NekoFont, fontSize = 18.sp)
                    for (p in a.unusable) {
                        val why = when (p.why) {
                            "expired" -> "Hết hạn"
                            "disabled" -> "đang bị tạm khóa, hãy nhắn Admin"
                            "gone" -> "không còn trên hệ thống"
                            "empty" -> "đơn hàng không ghi UUID, hãy nhắn Admin"
                            else -> "không còn trên hệ thống"
                        }
                        Text("${p.name}: $why", color = c.soft, fontFamily = NekoFont, fontSize = 18.sp, lineHeight = 21.sp)
                    }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (a.ended) {
                NekoButton("Đăng nhập lại", small = true, onClick = { AppState.openDialog(Dlg.SignIn) })
            } else {
                NekoButton(
                    "Đồng bộ",
                    kind = NekoKind.SKY,
                    small = true,
                    enabled = !s.measuring,
                    onClick = { runTask { AppState.syncWithToast() } },
                )
            }
            NekoButton("Đăng xuất", kind = NekoKind.PINK, small = true, onClick = { AppState.openDialog(Dlg.SignOut) })
        }
        if (!a.ended) {
            Text(
                "Đơn hàng",
                color = c.accent,
                fontFamily = NekoFont,
                fontSize = 23.sp,
                lineHeight = 27.sp,
                modifier = Modifier.padding(top = 8.dp),
            )
            OrdersPanel(a)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NekoSettings(modifier: Modifier = Modifier) {
    val s by AppState.state.collectAsState()
    val c = LocalNekoColors.current
    val ctx = LocalContext.current
    val pic by AppState.picture.collectAsState()
    val hasPicture = pic != null
    val veilPreview by AppState.veilPreview.collectAsState()
    fun save(change: (Settings) -> Unit) {
        runAttempt {
            val next = s.settings.deepCopy()
            change(next)
            AppState.saveSettings(next)
        }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            runAttempt {
                val bmp = withContext(Dispatchers.IO) {
                    runCatching { ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) } }.getOrNull()
                } ?: throw NekoException(Neko.ERR_NO_PICTURE)
                AppState.setBackgroundBitmap(bmp)
            }
        }
    }

    Box(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 14.dp),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(Modifier.widthIn(max = 760.dp).fillMaxWidth()) {
            NekoSection("TÀI KHOẢN NEKO") {
                AccountPanel(s)
            }
            NekoSection("TỐC ĐỘ VÀ ỔN ĐỊNH") {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Column(Modifier.weight(1f)) {
                        NekoCaption(
                            "🐱 Neko Mux Auto",
                            s.tuned.ifEmpty { "Đo máy chủ đang chọn khi có và không có Mux, rồi tự dùng cách nhanh hơn." },
                        )
                    }
                    NekoButton(
                        "Đo",
                        kind = NekoKind.SKY,
                        small = true,
                        enabled = !s.measuring,
                        onClick = {
                            AppState.play("test")
                            runTask { AppState.tune() }
                        },
                    )
                }
                val shared = sharedIds(s)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Column(Modifier.weight(1f)) {
                        NekoCaption(
                            "Gộp tốc độ",
                            if (shared.isNotEmpty()) "Đang gộp ${shared.size} máy chủ."
                            else "Dùng nhiều máy chủ cùng lúc để tải nhanh hơn.",
                        )
                    }
                    NekoButton(
                        "Chọn",
                        kind = NekoKind.SKY,
                        small = true,
                        enabled = s.servers.size >= 2,
                        onClick = { AppState.openDialog(Dlg.Together) },
                    )
                }
                NekoToggleRow(
                    "Tự nối lại",
                    "Khi VPN báo đã kết nối nhưng không vào được mạng, app tự khôi phục mà không tắt VPN.",
                    s.settings.autoRecover,
                ) { v -> save { it.autoRecover = v } }
                NekoToggleRow(
                    "Giữ kết nối lâu dài",
                    "Giữ các kết nối đang chờ, ít bị ngắt khi nhắn tin và gọi điện.",
                    s.settings.keepAlive,
                ) { v -> save { it.keepAlive = v } }
                NekoToggleRow(
                    "Tăng tốc tải và DNS",
                    "Bộ đệm lớn hơn và trả lời ngay tên miền đã biết.",
                    s.settings.boost,
                ) { v -> save { it.boost = v } }
            }
            NekoSection("KHỞI ĐỘNG") {
                NekoToggleRow(
                    "Mở cùng Windows",
                    "App tự mở ẩn ở khay hệ thống khi bạn đăng nhập.",
                    s.autostart,
                ) { v -> runAttempt { AppState.setAutostart(v) } }
                NekoToggleRow(
                    "Tự kết nối khi mở app",
                    "Dùng máy chủ đang chọn.",
                    s.settings.autoConnect,
                ) { v -> save { it.autoConnect = v } }
            }
            if (s.subscriptions.isNotEmpty()) {
                NekoSection("GÓI ĐĂNG KÝ") {
                    for (sub in s.subscriptions) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(sub.name, color = c.text, fontFamily = NekoFont, fontSize = 21.sp, lineHeight = 24.sp)
                            Text(
                                listOf(sub.usageText(), if (sub.plan.isNotEmpty()) "Từ tài khoản Neko" else "").filter { it.isNotEmpty() }.joinToString(" · "),
                                color = c.soft, fontFamily = NekoFont, fontSize = 18.sp, lineHeight = 21.sp,
                            )
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                NekoButton(
                                    "Cập nhật",
                                    kind = NekoKind.SKY,
                                    small = true,
                                    onClick = { runAttempt("Đã cập nhật.") { AppState.refresh(sub.id) } },
                                )
                                if (sub.plan.isEmpty()) {
                                    NekoButton(
                                        "Xoá",
                                        kind = NekoKind.PINK,
                                        small = true,
                                        onClick = { AppState.openDialog(Dlg.DeleteSubscription(sub)) },
                                    )
                                }
                            }
                        }
                    }
                }
            }
            NekoSection("SPOOF SNI VÀ MẠNG") {
                NekoToggleRow(
                    "Tự động Spoof SNI",
                    "Server TLS kết nối tới tên miền khác với SNI sẽ dùng tên miền đó làm SNI mồi. Máy chủ có sẵn Spoof trong link luôn được dùng.",
                    s.settings.autoSpoof,
                ) { v -> save { it.autoSpoof = v } }
                NekoToggleRow(
                    "Phân mảnh (Fragment)",
                    "Cắt nhỏ gói mở đầu TLS. Nên thử khi nhà mạng chặn theo tên miền.",
                    s.settings.fragment,
                ) { v -> save { it.fragment = v } }
                SettingLine(
                    "DNS từ xa",
                    "Mọi truy vấn DNS đi qua máy chủ.",
                    s.settings.remoteDNS,
                    "1.1.1.1",
                ) { v -> save { it.remoteDNS = v } }
                SettingLine(
                    "Ứng dụng không đi qua VPN",
                    "Tên gói ứng dụng (package), cách nhau bằng dấu phẩy. Ví dụ: com.android.chrome, com.zing.zalo",
                    s.settings.directApps.joinToString(", "),
                    "com.android.chrome, com.zing.zalo",
                ) { v ->
                    save { next ->
                        next.directApps = v.split(',').map { it.trim() }.filter { it.isNotEmpty() }.toMutableList()
                    }
                }
                NekoToggleRow(
                    "Chia sẻ mạng LAN",
                    "Mở proxy HTTP và SOCKS cho các máy cùng mạng. Không có mật khẩu, chỉ bật ở mạng bạn tin tưởng.",
                    s.settings.lan,
                ) { v -> save { it.lan = v } }
                if (s.settings.lan) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            (if (s.lanAddress.isEmpty()) "?" else s.lanAddress) + ":10808",
                            color = c.good, fontFamily = NekoFont, fontSize = 23.sp, lineHeight = 26.sp,
                        )
                        Text(
                            "Trên máy kia, vào cài đặt Wi-Fi, mục Proxy chọn Thủ công rồi nhập địa chỉ và cổng này. VPN ở máy này phải đang bật.",
                            color = c.soft, fontFamily = NekoFont, fontSize = 18.sp, lineHeight = 21.sp,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            NekoButton(
                                "Chép địa chỉ",
                                kind = NekoKind.SKY,
                                small = true,
                                enabled = s.lanAddress.isNotEmpty(),
                                onClick = { copyText(ctx, s.lanAddress) },
                            )
                            NekoButton(
                                "Chép cổng",
                                kind = NekoKind.SKY,
                                small = true,
                                onClick = { copyText(ctx, "10808") },
                            )
                        }
                    }
                }
            }
            NekoSection("GIAO DIỆN") {
                NekoToggleRow(
                    "Hiệu ứng âm thanh",
                    "Âm thanh 8-bit khi bấm và khi kết nối.",
                    s.settings.sounds,
                ) { v -> save { it.sounds = v } }
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    NekoCaption("Hình nền ứng dụng", "Chọn ảnh trong máy hoặc dán link ảnh https.")
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        NekoButton(
                            "Chọn ảnh",
                            kind = NekoKind.SKY,
                            small = true,
                            onClick = { picker.launch("image/*") },
                        )
                        NekoButton(
                            "Dán link",
                            kind = NekoKind.SKY,
                            small = true,
                            onClick = { AppState.openDialog(Dlg.LinkPicture) },
                        )
                        if (hasPicture) {
                            NekoButton(
                                "Bỏ hình nền",
                                kind = NekoKind.PINK,
                                small = true,
                                onClick = { runAttempt { AppState.savePicture(null) } },
                            )
                        }
                    }
                }
                if (hasPicture) {
                    val veil = veilPreview ?: s.settings.veil
                    Column {
                        NekoCaption("Độ phủ nền", "$veil%")
                        Slider(
                            value = veil.toFloat(),
                            onValueChange = { AppState.veilPreview.value = it.roundToInt().coerceIn(0, 90) },
                            onValueChangeFinished = {
                                val v = AppState.veilPreview.value ?: s.settings.veil
                                AppState.veilPreview.value = null
                                save { it.veil = v }
                            },
                            valueRange = 0f..90f,
                            colors = SliderDefaults.colors(
                                thumbColor = c.accent,
                                activeTrackColor = c.accent,
                                inactiveTrackColor = c.soft.copy(alpha = 0.4f),
                            ),
                        )
                    }
                }
            }
            NekoSection("GIỚI THIỆU") {
                Text("Neko V2ray made by Tnvan & Opus.", color = c.text, fontFamily = NekoFont, fontSize = 21.sp, lineHeight = 24.sp)
                Text(
                    "Neko v2ray ${s.version} · Xray-core ${s.core}",
                    color = c.soft, fontFamily = NekoFont, fontSize = 20.sp, lineHeight = 23.sp,
                )
                Text(
                    "nekovpn.org",
                    color = c.accent,
                    fontFamily = NekoFont,
                    fontSize = 21.sp,
                    textDecoration = TextDecoration.Underline,
                    modifier = Modifier.clickable {
                        AppState.play("tap")
                        runAttempt { AppState.openUrl("https://nekovpn.org") }
                    },
                )
                NekoButton(
                    "Xem lại hướng dẫn",
                    kind = NekoKind.PLAIN,
                    small = true,
                    onClick = {
                        AppState.go("home")
                        Guide.startMain()
                    },
                )
                Text(
                    "Bản Android VFast · Mã nguồn mở theo GPL-3.0 · github.com/mtpfan199-blip/vfast",
                    color = c.soft,
                    fontFamily = NekoFont,
                    fontSize = 17.sp,
                    lineHeight = 20.sp,
                    textDecoration = TextDecoration.Underline,
                    modifier = Modifier.clickable {
                        AppState.play("tap")
                        runAttempt { AppState.openUrl("https://github.com/mtpfan199-blip/vfast") }
                    },
                )
            }
            NekoSection("GHI CÔNG") {
                val credits = listOf(
                    "Husky" to "Spoof SNI (Magic V2ray)",
                    "Tnvan" to "Neko v2ray",
                    "Opus" to "Neko v2ray",
                    "carlelieser" to "Hotspot (Shizzi)",
                    "2dust" to "Xray Core (V2rayNG)",
                    "40hara" to "Artist",
                )
                for ((name, part) in credits) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("★ $name", color = c.text, fontFamily = NekoFont, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.width(10.dp))
                        Text(part, color = c.soft, fontFamily = NekoFont, fontSize = 18.sp)
                    }
                }
                Text(
                    "Neko v2ray © Tnvan & Opus · GPL-3.0 · github.com/KevinSamaVn/neko_v2ray",
                    color = c.soft, fontFamily = NekoFont, fontSize = 17.sp, lineHeight = 20.sp,
                )
            }
            Spacer(Modifier.size(12.dp))
        }
    }
}

@Composable
private fun SettingLine(name: String, detail: String, value: String, placeholder: String, onSave: (String) -> Unit) {
    var text by remember(value) { mutableStateOf(value) }
    var focused by remember { mutableStateOf(false) }
    fun commit() {
        val v = text.trim()
        if (v != value) onSave(v)
    }
    Column {
        NekoCaption(name, detail)
        NekoField(
            value = text,
            onChange = { text = it },
            placeholder = placeholder,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 6.dp)
                .onFocusChanged { st ->
                    if (focused && !st.isFocused) commit()
                    focused = st.isFocused
                },
            onDone = { commit() },
        )
    }
}
