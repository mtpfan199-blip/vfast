package com.vfast.app

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * "Mở cùng Windows": this receiver is disabled by default and only enabled when the switch is on.
 * Android 15 may refuse a foreground service started from BOOT_COMPLETED; the failure is kept in
 * the log instead of crashing the receiver.
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action
        if (action != Intent.ACTION_BOOT_COMPLETED && action != Intent.ACTION_MY_PACKAGE_REPLACED &&
            action != "android.intent.action.QUICKBOOT_POWERON"
        ) return
        AppState.init(context.applicationContext)
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                AppState.bootConnect()
            } catch (t: Throwable) {
                NekoLog.note("boot: " + (t.message ?: t.javaClass.simpleName))
            } finally {
                pending.finish()
            }
        }
    }
}
