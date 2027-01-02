package com.vfast.app

import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.URLConnection
import java.security.SecureRandom
import java.util.Locale

sealed class Dlg {
    data class Menu(val server: Server) : Dlg()
    data class DeleteServer(val server: Server) : Dlg()
    object Together : Dlg()
    data class ChangeAddress(val ids: List<String>? = null) : Dlg()
    object Add : Dlg()
    object SignIn : Dlg()
    object SignOut : Dlg()
    data class Edit(val server: Server) : Dlg()
    data class Avatar(val account: AccountView) : Dlg()
    data class ChangeAvatar(val account: AccountView) : Dlg()
    object LinkPicture : Dlg()
    data class Order(val order: JSONObject) : Dlg()
    object ExportLog : Dlg()
    data class Update(val release: Release) : Dlg()
    data class Guide(val steps: List<String>, val index: Int, val before: String, val remember: List<String>) : Dlg()
    data class DeleteSubscription(val sub: Subscription) : Dlg()
}

private fun closeDlg() {
    AppState.play("close")
    AppState.closeDialog()
}

private fun failure(t: Throwable): String = t.message ?: "Có lỗi xảy ra."

@Composable
fun NekoDialogHost() {
    val dlg by AppState.dialog.collectAsState()
    val d = dlg ?: return
    val dismiss = {
        if (d is Dlg.Guide) finishGuide(d) else closeDlg()
    }
    Dialog(
        onDismissRequest = dismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .padding(12.dp)
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                    if (d is Dlg.Guide) advanceGuide(d) else closeDlg()
                },
            contentAlignment = Alignment.Center,
        ) {
            Box(
                Modifier.clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                    if (d is Dlg.Guide) advanceGuide(d)
                },
                contentAlignment = Alignment.Center,
            ) {
                when (d) {
                    is Dlg.Menu -> MenuDialog(d.server)
                    is Dlg.DeleteServer -> DeleteServerDialog(d.server)
                    Dlg.Together -> TogetherDialog()
                    is Dlg.ChangeAddress -> ChangeAddressDialog(d.ids)
                    Dlg.Add -> AddDialog()
                    Dlg.SignIn -> SignInDialog()
                    Dlg.SignOut -> SignOutDialog()
                    is Dlg.Edit -> EditDialog(d.server)
                    is Dlg.Avatar -> AvatarDialog(d.account)
                    is Dlg.ChangeAvatar -> ChangeAvatarDialog(d.account)
                    Dlg.LinkPicture -> LinkPictureDialog()
                    is Dlg.Order -> OrderDialog(d.order)
                    Dlg.ExportLog -> ExportLogDialog()
                    is Dlg.Update -> UpdateDialog(d.release)
                    is Dlg.Guide -> GuideDialog(d)
                    is Dlg.DeleteSubscription -> DeleteSubscriptionDialog(d.sub)
                }
            }
        }
    }
}

private fun finishGuide(d: Dlg.Guide) {
    if (d.remember.isNotEmpty()) AppState.markGuideSeen(d.remember)
    AppState.view.value = d.before
    AppState.play("close")
    AppState.closeDialog()
}

private fun advanceGuide(d: Dlg.Guide) {
    if (d.index + 1 >= d.steps.size) {
        finishGuide(d)
    } else {
        AppState.play("swipe")
        AppState.openDialog(d.copy(index = d.index + 1))
    }
}

@Composable
private fun DialogCard(content: @Composable ColumnScope.() -> Unit) {
    val c = LocalNekoColors.current
    Box(Modifier.widthIn(max = 560.dp).fillMaxWidth().verticalScroll(rememberScrollState())) {
        NekoPanel(fill = c.card, modifier = Modifier.fillMaxWidth(), padH = 16.dp, padV = 14.dp) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
        }
    }
}

@Composable
private fun DialogTitle(text: String) {
    Text(text, color = LocalNekoColors.current.accent, fontFamily = NekoFont, fontSize = 26.sp, lineHeight = 30.sp)
}

@Composable
private fun DialogNote(text: String, modifier: Modifier = Modifier) {
    Text(text, color = LocalNekoColors.current.soft, fontFamily = NekoFont, fontSize = 19.sp, lineHeight = 22.sp, modifier = modifier)
}

@Composable
private fun Problem(text: String) {
    if (text.isNotEmpty()) {
        Text(text, color = LocalNekoColors.current.bad, fontFamily = NekoFont, fontSize = 20.sp, lineHeight = 23.sp)
    }
}

@Composable
private fun DialogButtons(content: @Composable RowScope.() -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(top = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

@Composable
private fun NekoCheck(checked: Boolean) {
    val c = LocalNekoColors.current
    Box(
        Modifier.size(22.dp).background(c.field).border(2.dp, c.ink),
        contentAlignment = Alignment.Center,
    ) {
        if (checked) {
            Box(Modifier.size(12.dp).background(c.accent))
        }
    }
}

@Composable
private fun LabeledField(
    label: String,
    value: String,
    onChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    numeric: Boolean = false,
    password: Boolean = false,
    placeholder: String = "",
    onDone: (() -> Unit)? = null,
) {
    Column(modifier) {
        Text(label, color = LocalNekoColors.current.soft, fontFamily = NekoFont, fontSize = 18.sp, lineHeight = 21.sp)
        NekoField(
            value = value,
            onChange = onChange,
            modifier = Modifier.fillMaxWidth().padding(top = 3.dp),
            placeholder = placeholder,
            numeric = numeric,
            password = password,
            onDone = onDone,
        )
    }
}

// ---------------------------------------------------------------- server menu

@Composable
private fun MenuDialog(server: Server) {
    val ctx = LocalContext.current
    DialogCard {
        DialogTitle(server.name)
        NekoButton("Sao chép link", kind = NekoKind.SKY, modifier = Modifier.fillMaxWidth()) {
            AppState.scope.launch {
                if (AppState.attempt {
                        val link = AppState.linkOf(server.id)
                        copyText(ctx, link)
                        AppState.closeDialog()
                    }) {
                }
            }
        }
        NekoButton("Sửa", modifier = Modifier.fillMaxWidth()) {
            AppState.openDialog(Dlg.Edit(server))
        }
        NekoButton("Xoá", kind = NekoKind.PINK, modifier = Modifier.fillMaxWidth()) {
            AppState.openDialog(Dlg.DeleteServer(server))
        }
        NekoButton("Đóng", kind = NekoKind.PLAIN, modifier = Modifier.fillMaxWidth()) { closeDlg() }
    }
}

@Composable
private fun DeleteServerDialog(server: Server) {
    DialogCard {
        DialogTitle("Xoá máy chủ này?")
        Text(server.name, color = LocalNekoColors.current.text, fontFamily = NekoFont, fontSize = 21.sp)
        DialogButtons {
            NekoButton("Đóng", kind = NekoKind.PLAIN, small = true, modifier = Modifier.weight(1f)) { closeDlg() }
            NekoButton("Xoá", kind = NekoKind.PINK, small = true, modifier = Modifier.weight(1f)) {
                AppState.play("close")
                AppState.closeDialog()
                AppState.scope.launch {
                    if (AppState.attempt { AppState.deleteServer(server.id) }) AppState.play("delete")
                }
            }
        }
    }
}

@Composable
private fun DeleteSubscriptionDialog(sub: Subscription) {
    DialogCard {
        DialogTitle("Xoá gói này và các máy chủ của nó?")
        Text(sub.name, color = LocalNekoColors.current.text, fontFamily = NekoFont, fontSize = 21.sp)
        DialogButtons {
            NekoButton("Đóng", kind = NekoKind.PLAIN, small = true, modifier = Modifier.weight(1f)) { closeDlg() }
            NekoButton("Xoá", kind = NekoKind.PINK, small = true, modifier = Modifier.weight(1f)) {
                AppState.play("close")
                AppState.closeDialog()
                AppState.scope.launch {
                    if (AppState.attempt { AppState.deleteSubscription(sub.id) }) AppState.play("delete")
                }
            }
        }
    }
}

// ---------------------------------------------------------------- together

@Composable
private fun TogetherDialog() {
    val s by AppState.state.collectAsState()
    val chosen = remember { mutableStateListOf<String>().apply { addAll(s.settings.together) } }
    var problem by remember { mutableStateOf("") }
    fun use(ids: List<String>) {
        problem = ""
        AppState.scope.launch {
            try {
                AppState.together(ids)
                AppState.play("success")
                AppState.closeDialog()
            } catch (t: Throwable) {
                AppState.play("error")
                problem = failure(t)
            }
        }
    }
    DialogCard {
        DialogTitle("Gộp tốc độ")
        DialogNote("Các kết nối được chia đều cho những máy chủ bạn chọn. Tải nhiều luồng nhanh hơn, còn một luồng đơn thì không. Trang web sẽ thấy nhiều IP, nên hãy tắt khi vào ngân hàng.")
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            for (sv in s.servers) {
                val id = sv.server.id
                val on = chosen.contains(id)
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable {
                            AppState.play("select")
                            if (on) chosen.remove(id) else chosen.add(id)
                        }
                        .padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    NekoCheck(on)
                    Text(
                        sv.server.name,
                        color = LocalNekoColors.current.text,
                        fontFamily = NekoFont,
                        fontSize = 20.sp,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    DelayTag(sv.delay)
                }
            }
        }
        Problem(problem)
        DialogButtons {
            NekoButton("Đóng", kind = NekoKind.PLAIN, small = true, modifier = Modifier.weight(1f)) { closeDlg() }
            if (sharedIds(s).isNotEmpty()) {
                NekoButton("Bỏ gộp", kind = NekoKind.PINK, small = true, modifier = Modifier.weight(1f)) { use(emptyList()) }
            }
            NekoButton("Gộp", small = true, modifier = Modifier.weight(1f)) { use(chosen.toList()) }
        }
    }
}

// ---------------------------------------------------------------- change address

private fun isMainProfile(s: Server): Boolean =
    s.proto == "vless" && s.opt("type") == "ws" && s.opt("security") == "tls"

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChangeAddressDialog(ids: List<String>?) {
    if (ids == null) ChangeAddressPick() else ChangeAddressInput(ids)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChangeAddressPick() {
    val s by AppState.state.collectAsState()
    val c = LocalNekoColors.current
    val chosen = remember { mutableStateListOf<String>() }
    fun toggle(id: String) {
        if (chosen.contains(id)) chosen.remove(id) else chosen.add(id)
    }
    val main = s.servers.filter { isMainProfile(it.server) }
    val other = s.servers.filter { !isMainProfile(it.server) }
    fun subName(sv: ServerView): String = s.subscriptions.firstOrNull { it.id == sv.server.sub }?.name ?: ""
    DialogCard {
        DialogTitle("Thay Đổi Address")
        DialogNote("Chọn các cấu hình muốn đổi address.")
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            for ((name, list) in listOf("VLESS / WS / TLS" to main, "Cấu hình khác" to other)) {
                if (list.isEmpty()) continue
                val allOn = list.all { chosen.contains(it.server.id) }
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable {
                            AppState.play("select")
                            if (allOn) list.forEach { chosen.remove(it.server.id) }
                            else list.forEach { if (!chosen.contains(it.server.id)) chosen.add(it.server.id) }
                        }
                        .padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    NekoCheck(allOn)
                    Text("$name (${list.size})", color = c.accent, fontFamily = NekoFont, fontSize = 21.sp, fontWeight = FontWeight.Bold)
                }
                for (sv in list) {
                    val id = sv.server.id
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable {
                                AppState.play("select")
                                toggle(id)
                            }
                            .padding(start = 22.dp, top = 5.dp, bottom = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        NekoCheck(chosen.contains(id))
                        Column(Modifier.weight(1f)) {
                            Text(
                                sv.server.name,
                                color = c.text,
                                fontFamily = NekoFont,
                                fontSize = 20.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            val detail = listOf(
                                maskAddress(sv.server.address),
                                subName(sv),
                                if (!isMainProfile(sv.server)) sv.server.summary() else "",
                            ).filter { it.isNotEmpty() }.joinToString(" · ")
                            Text(
                                detail,
                                color = c.soft,
                                fontFamily = NekoFont,
                                fontSize = 17.sp,
                                lineHeight = 20.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
        DialogButtons {
            NekoButton("Đóng", kind = NekoKind.PLAIN, small = true, modifier = Modifier.weight(1f)) { closeDlg() }
            NekoButton(
                "Tiếp tục (${chosen.size})",
                small = true,
                enabled = chosen.isNotEmpty(),
                modifier = Modifier.weight(1.4f),
            ) {
                AppState.openDialog(Dlg.ChangeAddress(chosen.toList()))
            }
        }
    }
}

@Composable
private fun ChangeAddressInput(ids: List<String>) {
    var address by remember { mutableStateOf("") }
    var problem by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val submit = {
        if (!busy) {
            busy = true
            problem = ""
            AppState.scope.launch {
                try {
                    val trimmed = address.trim()
                    val n = AppState.changeAddress(ids, trimmed)
                    AppState.play("success")
                    AppState.closeDialog()
                    AppState.toast("Đã đổi $n cấu hình sang $trimmed")
                } catch (t: Throwable) {
                    AppState.play("error")
                    problem = failure(t)
                }
                busy = false
            }
        }
    }
    DialogCard {
        DialogTitle("Thay Đổi Address")
        DialogNote("Nhập tên miền hoặc IP mới cho ${ids.size} cấu hình:")
        NekoField(value = address, onChange = { address = it }, placeholder = "www.speedtest.net", onDone = { submit() })
        Problem(problem)
        DialogButtons {
            NekoButton("Quay lại", kind = NekoKind.PLAIN, small = true, modifier = Modifier.weight(1f)) {
                AppState.openDialog(Dlg.ChangeAddress(null))
            }
            NekoButton("Xác nhận", small = true, enabled = !busy, modifier = Modifier.weight(1f)) { submit() }
        }
    }
}

// ---------------------------------------------------------------- add

@Composable
private fun AddDialog() {
    val s by AppState.state.collectAsState()
    var text by remember { mutableStateOf("") }
    var problem by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val submit = {
        if (!busy) {
            busy = true
            problem = "Đang tải…"
            AppState.scope.launch {
                try {
                    AppState.add(text)
                    AppState.play("success")
                    AppState.closeDialog()
                } catch (t: Throwable) {
                    AppState.play("error")
                    problem = failure(t)
                }
                busy = false
            }
        }
    }
    DialogCard {
        DialogTitle("Thêm máy chủ")
        DialogNote("Dán link máy chủ hoặc link đăng ký. Hỗ trợ vless, vmess, trojan, ss và link đăng ký.")
        NekoField(
            value = text,
            onChange = { text = it },
            modifier = Modifier.fillMaxWidth(),
            placeholder = "vless://…\nhttps://…",
            singleLine = false,
            minLines = 5,
        )
        Problem(problem)
        DialogButtons {
            if (s.account == null) {
                NekoButton("Đăng nhập Neko", kind = NekoKind.SKY, small = true, modifier = Modifier.weight(1.2f)) {
                    AppState.openDialog(Dlg.SignIn)
                }
            }
            NekoButton("Đóng", kind = NekoKind.PLAIN, small = true, modifier = Modifier.weight(1f)) { closeDlg() }
            NekoButton("Thêm", small = true, enabled = !busy, modifier = Modifier.weight(1f)) { submit() }
        }
    }
}

// ---------------------------------------------------------------- sign in / out

@Composable
private fun SignInDialog() {
    val s by AppState.state.collectAsState()
    var user by remember { mutableStateOf(s.account?.user ?: "") }
    var password by remember { mutableStateOf("") }
    var otp by remember { mutableStateOf("") }
    var otpShown by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val ctx = LocalContext.current
    val submit = {
        if (busy) {
            // ignore a second tap while the portal is answering
        } else if (user.trim().isEmpty() || password.isEmpty()) {
            problem = "Hãy nhập tài khoản và mật khẩu."
        } else {
            busy = true
            problem = "Đang đăng nhập…"
            AppState.scope.launch {
                try {
                    val r = AppState.signIn(user.trim(), password, if (otpShown) otp.trim() else "")
                    if (r.otp) {
                        problem = if (!otpShown) "" else r.message
                        otpShown = true
                        otp = ""
                    } else {
                        AppState.play("success")
                        AppState.closeDialog()
                        AppState.toast(
                            if (r.plans > 0) "Đã đăng nhập và đồng bộ ${r.plans} gói còn hạn."
                            else "Đã đăng nhập. Tài khoản chưa có gói nào còn hạn."
                        )
                    }
                } catch (t: Throwable) {
                    AppState.play("error")
                    val acc = AppState.state.value.account
                    if (acc != null && !acc.ended) {
                        AppState.closeDialog()
                        AppState.toast(failure(t))
                    } else {
                        problem = failure(t)
                    }
                }
                busy = false
            }
        }
    }
    DialogCard {
        DialogTitle("Đăng nhập Neko")
        DialogNote("Dùng tài khoản của you.nekovpn.org. App tự thêm các gói còn hạn của bạn. App không lưu mật khẩu.")
        LabeledField("Tài khoản hoặc email", user, { user = it })
        LabeledField("Mật khẩu", password, { password = it }, password = true, onDone = { submit() })
        if (otpShown) {
            LabeledField("Mã 2FA 6 số", otp, { otp = it }, numeric = true, onDone = { submit() })
        }
        Problem(problem)
        Text(
            "Tạo tài khoản hoặc quên mật khẩu",
            color = LocalNekoColors.current.accent,
            fontFamily = NekoFont,
            fontSize = 20.sp,
            textDecoration = TextDecoration.Underline,
            modifier = Modifier.clickable {
                AppState.play("tap")
                runAttempt { AppState.openUrl(Neko.PORTAL) }
            },
        )
        DialogButtons {
            NekoButton("Đóng", kind = NekoKind.PLAIN, small = true, modifier = Modifier.weight(1f)) { closeDlg() }
            NekoButton("Đăng nhập", kind = NekoKind.GOLD, small = true, enabled = !busy, modifier = Modifier.weight(1f)) { submit() }
        }
    }
}

@Composable
private fun SignOutDialog() {
    var problem by remember { mutableStateOf("") }
    fun leave(everywhere: Boolean) {
        problem = "Đang đăng xuất…"
        AppState.scope.launch {
            try {
                AppState.signOut(everywhere)
                AppState.play("delete")
                AppState.closeDialog()
            } catch (t: Throwable) {
                AppState.play("error")
                problem = failure(t)
            }
        }
    }
    DialogCard {
        DialogTitle("Đăng xuất tài khoản này?")
        DialogNote("Các gói do tài khoản thêm vào sẽ bị xoá khỏi app. Máy chủ và gói đăng ký bạn tự thêm vẫn còn.")
        Problem(problem)
        NekoButton("Đăng xuất máy này", kind = NekoKind.PINK, modifier = Modifier.fillMaxWidth()) { leave(false) }
        NekoButton("Đăng xuất mọi máy", kind = NekoKind.PINK, modifier = Modifier.fillMaxWidth()) { leave(true) }
        NekoButton("Đóng", kind = NekoKind.PLAIN, modifier = Modifier.fillMaxWidth()) { closeDlg() }
    }
}

// ---------------------------------------------------------------- edit server

private fun presetAddress(address: String): Boolean =
    address.trim().trimEnd('.').lowercase(Locale.US) == Neko.PRESET_DOMAIN

private class EditState(original: Server, decoy0: String) {
    val original: Server = original
    val work: Server = original.deepCopy()
    val decoy0: String = decoy0
    val wasPreset: Boolean = presetAddress(original.address)
    val tls: Boolean = original.options["security"] == "tls"

    var name by mutableStateOf(original.name)
    var address by mutableStateOf(original.address)
    var port by mutableStateOf(original.port.toString())
    var secret by mutableStateOf(original.secret)
    var sni by mutableStateOf(original.opt("sni"))
    var host by mutableStateOf(original.opt("host"))
    var path by mutableStateOf(original.opt("path"))
    var spoof by mutableStateOf(original.opt("spoof").ifEmpty { decoy0 })
    var spoofTTL by mutableStateOf(
        if (original.opt("spoof").isNotEmpty()) original.opt("spoofTTL")
        else if (decoy0.isNotEmpty() && wasPreset) "1" else ""
    )
    var spoofed by mutableStateOf(original.opt("spoof").isNotEmpty() || decoy0.isNotEmpty())
    var touched by mutableStateOf(false)
    var lastAddress by mutableStateOf(original.address)
    var problem by mutableStateOf("")
    var busy by mutableStateOf(false)
}

@Composable
private fun EditDialog(original: Server) {
    val autoSpoof = AppState.state.value.settings.autoSpoof
    val st = remember(original.id) {
        val view = AppState.state.value.servers.firstOrNull { it.server.id == original.id }
        EditState(original, view?.decoy?.ifEmpty { null } ?: NekoConfig.spoofName(original, autoSpoof))
    }
    fun setSpoof(on: Boolean) {
        st.spoofed = on
        if (on && st.spoof.trim().isEmpty() && presetAddress(st.address.ifEmpty { st.original.address })) {
            st.spoof = Neko.PRESET_DOMAIN
            st.spoofTTL = "1"
        }
    }
    fun keepSpoof() {
        val o = st.work.options
        val spoofName = st.spoof.trim()
        val ttl = st.spoofTTL.trim()
        val originalOptionSpoof = st.original.options["spoof"] ?: ""
        val automatic = if (presetAddress(st.work.address)) {
            spoofName.lowercase(Locale.US) == Neko.PRESET_DOMAIN && ttl == "1"
        } else {
            originalOptionSpoof.isEmpty() && st.decoy0.isNotEmpty() && st.original.address == st.work.address &&
                spoofName == st.decoy0 && ttl.isEmpty()
        }
        if (!st.spoofed && !st.touched && originalOptionSpoof.isEmpty()) return
        o.remove("spoof")
        o.remove("spoofTTL")
        if (!st.spoofed || o["spoofMethod"] == Neko.SPOOF_OFF) o.remove("spoofMethod")
        if (!st.spoofed) {
            o["spoofMethod"] = Neko.SPOOF_OFF
        } else if (!automatic) {
            if (spoofName.isNotEmpty()) o["spoof"] = spoofName
            if (spoofName.isNotEmpty() && ttl.isNotEmpty()) o["spoofTTL"] = ttl
        }
    }
    fun save() {
        if (st.busy) return
        st.busy = true
        st.problem = ""
        val w = st.work
        w.name = st.name.trim()
        w.address = st.address.trim()
        w.port = st.port.trim().toIntOrNull() ?: 0
        w.secret = st.secret.trim()
        val opts = w.options
        fun putOpt(key: String, value: String) {
            val v = value.trim()
            if (v.isNotEmpty()) opts[key] = v else opts.remove(key)
        }
        putOpt("sni", st.sni)
        putOpt("host", st.host)
        putOpt("path", st.path)
        if (st.tls) keepSpoof()
        AppState.scope.launch {
            try {
                AppState.editServer(w)
                AppState.play("success")
                AppState.closeDialog()
            } catch (t: Throwable) {
                AppState.play("error")
                st.problem = failure(t)
            }
            st.busy = false
        }
    }
    DialogCard {
        DialogTitle("Sửa máy chủ")
        LabeledField("Tên", st.name, { st.name = it })
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            LabeledField("Địa chỉ", st.address, {
                val now = it
                if (!st.touched && presetAddress(now) && !presetAddress(st.lastAddress) && st.tls) setSpoof(true)
                st.lastAddress = now
                st.address = now
            }, modifier = Modifier.weight(1.6f))
            LabeledField("Cổng", st.port, { st.port = it }, numeric = true, modifier = Modifier.weight(0.8f))
        }
        LabeledField(if (original.proto == "vless" || original.proto == "vmess") "UUID" else "Mật khẩu", st.secret, { st.secret = it })
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            LabeledField("SNI", st.sni, { st.sni = it }, modifier = Modifier.weight(1f))
            LabeledField("Host", st.host, { st.host = it }, modifier = Modifier.weight(1f))
        }
        LabeledField("Đường dẫn (path)", st.path, { st.path = it })
        if (st.tls) {
            NekoToggleRow(
                "SNI giả (Spoof SNI)",
                "Tên miền mà nhà mạng nhìn thấy. Phải khác với SNI thật.",
                st.spoofed,
            ) { on ->
                st.touched = true
                setSpoof(on)
            }
            if (st.spoofed) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    LabeledField("Tên miền giả", st.spoof, { st.spoof = it }, modifier = Modifier.weight(1.3f))
                    LabeledField("TTL gói giả (trống = tự đo)", st.spoofTTL, { st.spoofTTL = it }, numeric = true, modifier = Modifier.weight(1f))
                }
            }
        }
        Problem(st.problem)
        DialogButtons {
            NekoButton("Đóng", kind = NekoKind.PLAIN, small = true, modifier = Modifier.weight(1f)) { closeDlg() }
            NekoButton("Lưu", small = true, enabled = !st.busy, modifier = Modifier.weight(1f)) { save() }
        }
    }
}

// ---------------------------------------------------------------- avatar

@Composable
private fun AvatarDialog(account: AccountView) {
    val ctx = LocalContext.current
    val bytes by AppState.avatar.collectAsState()
    val link = if (account.image.isNotEmpty()) account.link else ""
    val seed = account.seed.ifEmpty { account.cat }
    DialogCard {
        DialogTitle("Avatar của bạn")
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            AccountAvatar(account, 260.dp)
        }
        NekoButton("Lưu ảnh về máy", kind = NekoKind.MINT, modifier = Modifier.fillMaxWidth()) {
            runAttempt {
                val raw = bytes
                val dataUrl = if (account.image.isNotEmpty() && raw != null) {
                    val kind = URLConnection.guessContentTypeFromStream(java.io.ByteArrayInputStream(raw)) ?: "image/png"
                    val mime = if (kind.startsWith("image/")) kind else "image/png"
                    "data:$mime;base64," + Base64.encodeToString(raw, Base64.NO_WRAP)
                } else {
                    if (seed.isEmpty()) throw NekoException(Neko.ERR_NO_PICTURE)
                    val bmp = withContext(Dispatchers.Default) { NekoCat.bitmap(seed, 600, 560) }
                    val out = ByteArrayOutputStream()
                    bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out)
                    "data:image/png;base64," + Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
                }
                val saved = AppState.saveAvatar(dataUrl)
                AppState.toast("Đã lưu: $saved")
            }
        }
        NekoButton("Sao chép link ảnh", kind = NekoKind.SKY, enabled = link.isNotEmpty(), modifier = Modifier.fillMaxWidth()) {
            AppState.play("tap")
            copyText(ctx, link)
        }
        if (link.isEmpty()) {
            Text(
                "Mèo pixel do Neko tự vẽ nên không có link nha.",
                color = LocalNekoColors.current.soft,
                fontFamily = NekoFont,
                fontSize = 18.sp,
                lineHeight = 21.sp,
            )
        }
        DialogButtons {
            NekoButton("Đóng", kind = NekoKind.PLAIN, small = true, modifier = Modifier.weight(1f)) { closeDlg() }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChangeAvatarDialog(account: AccountView) {
    val c = LocalNekoColors.current
    var kind by remember { mutableStateOf<String?>(null) }
    var value by remember { mutableStateOf("") }
    var previewSeed by remember { mutableStateOf("") }
    var previewBitmap by remember { mutableStateOf<ImageBitmap?>(null) }
    var previewRound by remember { mutableStateOf(0) }
    var link by remember { mutableStateOf(if (account.image.isNotEmpty()) account.link else "") }
    var problem by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var detailsOpen by remember { mutableStateOf(false) }

    fun fail(text: String) {
        problem = text
        AppState.play("error")
    }
    fun show(newKind: String, newValue: String, seed: String, bmp: ImageBitmap?, sound: String) {
        kind = newKind
        value = newValue
        previewSeed = seed
        previewBitmap = bmp
        previewRound++
        problem = ""
        AppState.play(sound)
    }
    val random = {
        val rnd = SecureRandom()
        val chars = CharArray(10) { Character.forDigit(rnd.nextInt(36), 36) }
        val seed = String(chars)
        show("rand", seed, seed, null, "select")
    }
    val reset = {
        show("reset", "", account.cat.ifEmpty { account.seed }, null, "select")
    }
    val look = {
        val text = link.trim()
        if (Regex("^https://[^\\s\"'<>\\\\`]{4,}$").matches(text)) {
            if (!busy) {
                busy = true
                problem = "Đang tải…"
                AppState.scope.launch {
                    try {
                        val raw = AppState.fetchPictureBytes(text)
                        val bmp = withContext(Dispatchers.Default) {
                            BitmapFactory.decodeByteArray(raw, 0, raw.size)?.asImageBitmap()
                        } ?: throw NekoException(Neko.ERR_NO_PICTURE)
                        busy = false
                        show("url", text, "", bmp, "success")
                    } catch (_: Throwable) {
                        busy = false
                        fail("Neko không tải được ảnh này. Link phải là ảnh trực tiếp (.jpg .png .gif .webp), không phải trang web chứa ảnh.")
                    }
                }
            }
        } else {
            fail("Link ảnh phải bắt đầu bằng https:// nha.")
        }
    }
    val save = {
        val k = kind
        if (k != null && !busy) {
            busy = true
            problem = "Đang tải…"
            AppState.scope.launch {
                try {
                    AppState.setAvatar(k, if (k == "url") value else value)
                    AppState.play("success")
                    AppState.closeDialog()
                    AppState.toast("Đã đổi avatar, trên web cũng đổi theo.")
                } catch (t: Throwable) {
                    busy = false
                    fail(failure(t))
                }
            }
        }
    }
    DialogCard {
        DialogTitle("Đổi avatar")
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Box(
                Modifier
                    .size(132.dp)
                    .background(c.card),
                contentAlignment = Alignment.Center,
            ) {
                val bmp = previewBitmap
                when {
                    bmp != null -> Image(bitmap = bmp, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                    previewSeed.isNotEmpty() -> NekoCatView(seed = previewSeed, modifier = Modifier.fillMaxSize())
                    else -> AccountAvatar(account, 132.dp)
                }
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            NekoButton("Random avatar mới", small = true, onClick = random)
            NekoButton("Về avatar mặc định", kind = NekoKind.MINT, small = true, onClick = reset)
        }
        Text("Hoặc dùng link ảnh trực tiếp", color = c.text, fontFamily = NekoFont, fontSize = 20.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            NekoField(
                value = link,
                onChange = { link = it },
                placeholder = "https://... (link ảnh .png .jpg .gif)",
                modifier = Modifier.weight(1f),
                onDone = { look() },
            )
            if (link.isNotEmpty()) {
                NekoButton("✕", kind = NekoKind.PLAIN, small = true) {
                    link = ""
                    problem = ""
                    AppState.play("close")
                }
            }
            NekoButton("Xem thử", kind = NekoKind.SKY, small = true, enabled = !busy, onClick = { look() })
        }
        Problem(problem)
        Text(
            "Lấy link ảnh thế nào?",
            color = c.accent,
            fontFamily = NekoFont,
            fontSize = 20.sp,
            textDecoration = TextDecoration.Underline,
            modifier = Modifier.clickable {
                AppState.play(if (detailsOpen) "close" else "open")
                detailsOpen = !detailsOpen
            },
        )
        if (detailsOpen) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                for ((i, step) in listOf(
                    "Mở Google, tìm ảnh muốn đặt làm avatar.",
                    "Bấm vào ảnh rồi chọn \"Mở hình ảnh trong thẻ mới\".",
                    "Copy link của thẻ mới đó rồi dán vào ô trên là xong nhé.",
                ).withIndex()) {
                    Text("${i + 1}. $step", color = c.text, fontFamily = NekoFont, fontSize = 19.sp, lineHeight = 22.sp)
                }
                Text("Ảnh từ Pinterest thì không lấy được nha.", color = c.soft, fontFamily = NekoFont, fontSize = 18.sp)
            }
        }
        Text(
            "Avatar hiện ở góc tài khoản của bạn. Khi bạn lọt Top băng thông hoặc Top nạp tiền, mọi người xem BXH đều thấy avatar này.",
            color = c.soft, fontFamily = NekoFont, fontSize = 17.sp, lineHeight = 20.sp,
        )
        Text(
            "⚠ Hệ thống AI Neko tự động quét ảnh và sẽ khoá tài khoản vĩnh viễn nếu bạn sử dụng ảnh 18+ hoặc ảnh có nội dung đồi trụy.",
            color = c.bad, fontFamily = NekoFont, fontSize = 17.sp, lineHeight = 20.sp,
        )
        DialogButtons {
            NekoButton("Đóng", kind = NekoKind.PLAIN, small = true, modifier = Modifier.weight(1f)) { closeDlg() }
            NekoButton(
                "Lưu avatar",
                kind = NekoKind.PINK,
                small = true,
                enabled = kind != null && !busy,
                modifier = Modifier.weight(1f),
                onClick = { save() },
            )
        }
    }
}

// ---------------------------------------------------------------- background link, order, export, update, guide

@Composable
private fun LinkPictureDialog() {
    var url by remember { mutableStateOf("") }
    var problem by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val submit = {
        if (!busy) {
            busy = true
            problem = ""
            AppState.scope.launch {
                try {
                    val raw = AppState.fetchPictureBytes(url.trim())
                    val bmp = withContext(Dispatchers.Default) { BitmapFactory.decodeByteArray(raw, 0, raw.size) }
                        ?: throw NekoException(Neko.ERR_NO_PICTURE)
                    AppState.setBackgroundBitmap(bmp)
                    AppState.play("success")
                    AppState.closeDialog()
                } catch (t: Throwable) {
                    AppState.play("error")
                    problem = failure(t)
                }
                busy = false
            }
        }
    }
    DialogCard {
        DialogTitle("Hình nền từ link")
        NekoField(value = url, onChange = { url = it }, placeholder = "https://…", modifier = Modifier.fillMaxWidth(), onDone = { submit() })
        Problem(problem)
        DialogButtons {
            NekoButton("Đóng", kind = NekoKind.PLAIN, small = true, modifier = Modifier.weight(1f)) { closeDlg() }
            NekoButton("Tải ảnh", small = true, enabled = !busy, modifier = Modifier.weight(1f)) { submit() }
        }
    }
}

@Composable
private fun OrderDialog(order: JSONObject) {
    DialogCard {
        DialogTitle(order.str("plan").ifEmpty { order.str("product") })
        OrderDetail(order)
        DialogButtons {
            NekoButton("Đóng", kind = NekoKind.PLAIN, small = true, modifier = Modifier.weight(1f)) { closeDlg() }
        }
    }
}

@Composable
private fun ExportLogDialog() {
    DialogCard {
        DialogTitle("Xuất file .txt")
        DialogNote("File có thể ghi tên máy chủ và trang bạn đã mở, chỉ nên gửi cho người bạn tin tưởng.")
        NekoButton("Lưu về máy", modifier = Modifier.fillMaxWidth()) {
            AppState.scope.launch {
                AppState.attempt {
                    val path = AppState.saveLog()
                    AppState.toast("Đã lưu: $path")
                    AppState.closeDialog()
                }
            }
        }
        NekoButton("Chia sẻ sang ứng dụng khác", kind = NekoKind.SKY, modifier = Modifier.fillMaxWidth()) {
            runAttempt {
                AppState.shareLog()
                AppState.closeDialog()
            }
        }
        DialogButtons {
            NekoButton("Đóng", kind = NekoKind.PLAIN, small = true, modifier = Modifier.weight(1f)) { closeDlg() }
        }
    }
}

@Composable
private fun UpdateDialog(release: Release) {
    val s by AppState.state.collectAsState()
    val progress by AppState.download.collectAsState()
    var busy by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf("") }
    DialogCard {
        DialogTitle("Đã có Neko v2ray ${release.version}")
        Text(
            "Bạn đang dùng bản ${s.version}. Cập nhật phiên bản mới nhất để sử dụng nhé, máy chủ và cài đặt vẫn giữ nguyên.",
            color = LocalNekoColors.current.text, fontFamily = NekoFont, fontSize = 20.sp, lineHeight = 23.sp,
        )
        if (release.notes.isNotEmpty()) {
            val c = LocalNekoColors.current
            Text(
                release.notes,
                color = c.text,
                fontFamily = NekoFont,
                fontSize = 18.sp,
                lineHeight = 21.sp,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(c.field)
                    .border(2.dp, c.ink.copy(alpha = 0.3f))
                    .padding(10.dp),
            )
        }
        if (busy) {
            val pct = progress.coerceIn(0, 100)
            Text("Đang tải ${maxOf(0, pct)}%", color = LocalNekoColors.current.soft, fontFamily = NekoFont, fontSize = 19.sp)
            val c = LocalNekoColors.current
            Box(Modifier.fillMaxWidth().height(14.dp).background(c.ink)) {
                Box(Modifier.fillMaxWidth((maxOf(0, pct) / 100f)).height(14.dp).background(c.accent))
            }
        }
        if (problem.isNotEmpty()) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(problem, color = LocalNekoColors.current.bad, fontFamily = NekoFont, fontSize = 20.sp, modifier = Modifier.weight(1f, fill = false))
                Text(
                    "Mở trang tải",
                    color = LocalNekoColors.current.accent,
                    fontFamily = NekoFont,
                    fontSize = 20.sp,
                    textDecoration = TextDecoration.Underline,
                    modifier = Modifier.clickable {
                        AppState.play("tap")
                        runAttempt { AppState.openUrl(AppState.releasePageUrl()) }
                    },
                )
            }
        }
        DialogButtons {
            NekoButton("Để sau", kind = NekoKind.PLAIN, small = true, enabled = !busy, modifier = Modifier.weight(1f)) {
                AppState.closeDialog()
                runTask { AppState.later() }
            }
            NekoButton("Cập nhật ngay", kind = NekoKind.GOLD, small = true, enabled = !busy, modifier = Modifier.weight(1.1f)) {
                busy = true
                problem = ""
                AppState.scope.launch {
                    try {
                        AppState.installUpdate()
                        AppState.play("close")
                        AppState.closeDialog()
                    } catch (t: Throwable) {
                        AppState.play("error")
                        problem = failure(t)
                    }
                    busy = false
                }
            }
        }
    }
}

@Composable
private fun GuideDialog(d: Dlg.Guide) {
    val c = LocalNekoColors.current
    val part = Guide.part(d.steps[d.index])
    LaunchedEffect(d.index) {
        AppState.view.value = part.where
    }
    Box(
        Modifier
            .widthIn(max = 470.dp)
            .fillMaxWidth()
            .background(c.ink)
            .padding(3.dp)
            .background(c.card)
            .padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(part.title, color = c.accent, fontFamily = NekoFont, fontSize = 26.sp, lineHeight = 30.sp, modifier = Modifier.weight(1f))
                Text("${d.index + 1}/${d.steps.size}", color = c.soft, fontFamily = NekoFont, fontSize = 20.sp)
            }
            Text(part.text, color = c.text, fontFamily = NekoFont, fontSize = 21.sp, lineHeight = 25.sp)
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (d.index + 1 >= d.steps.size) "Bấm để xong" else "Bấm để tiếp tục",
                    color = c.soft, fontFamily = NekoFont, fontSize = 18.sp, modifier = Modifier.weight(1f),
                )
                Text("▸", color = c.accent, fontFamily = NekoFont, fontSize = 24.sp)
            }
        }
    }
}
