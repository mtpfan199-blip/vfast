package com.vfast.app

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import kotlinx.coroutines.launch

/** Runs an AppState call off the UI thread with Neko's one sound and one toast on failure. */
fun runAttempt(done: String? = null, block: suspend () -> Unit) {
    AppState.scope.launch { AppState.attempt(done, block) }
}

fun runTask(block: suspend () -> Unit) {
    AppState.scope.launch {
        try {
            block()
        } catch (t: Throwable) {
            AppState.play("error")
            AppState.toast(t.message ?: "Có lỗi xảy ra.")
        }
    }
}

fun copyText(ctx: Context, text: String) {
    try {
        val manager = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        manager.setPrimaryClip(ClipData.newPlainText("Neko", text))
        AppState.toast("Đã chép.")
    } catch (_: Throwable) {
        AppState.toast("Không chép được.")
    }
}

fun explain(text: String?): String = text ?: ""
