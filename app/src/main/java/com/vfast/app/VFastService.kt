package com.vfast.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout

/**
 * The Android network adapter of Neko. Windows binds a Wintun adapter and lets the engine own it;
 * here the app is a VpnService, builds the tun interface once per tunnel and hands its descriptor to
 * Xray. The descriptor is kept across core restarts, so replacing servers never drops the adapter.
 */
class VFastService : VpnService() {
    companion object {
        const val ACTION_CONNECT = "com.vfast.app.CONNECT"
        const val ACTION_DISCONNECT = "com.vfast.app.DISCONNECT"
        private const val CHANNEL_ID = "neko_tunnel"
        private const val NOTIF_ID = 42

        @Volatile
        var active: VFastService? = null
            private set

        @Volatile
        private var ready: CompletableDeferred<VFastService>? = null

        /** Starts the foreground service and waits until it can build the interface. */
        suspend fun ensureStarted(ctx: Context): VFastService {
            active?.let { return it }
            val waiter = CompletableDeferred<VFastService>()
            ready = waiter
            val intent = Intent(ctx, VFastService::class.java).setAction(ACTION_CONNECT)
            ContextCompat.startForegroundService(ctx, intent)
            return try {
                withTimeout(6_000) { waiter.await() }
            } finally {
                if (ready === waiter) ready = null
            }
        }

        fun requestDisconnect(ctx: Context) {
            if (active == null) return
            val intent = Intent(ctx, VFastService::class.java).setAction(ACTION_DISCONNECT)
            ctx.startService(intent)
        }
    }

    private var tun: ParcelFileDescriptor? = null
    private var leaving = false

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_CONNECT -> {
                startForegroundCompat(AppState.notificationText())
                active = this
                leaving = false
                ready?.complete(this)
                ready = null
                return START_NOT_STICKY
            }
            ACTION_DISCONNECT -> {
                AppState.scope.launch { AppState.disconnect() }
                return START_NOT_STICKY
            }
        }
        return START_NOT_STICKY
    }

    private fun notification(text: String, withDisconnect: Boolean): Notification {
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_lock_lock)
            .setContentTitle("Neko v2ray")
            .setContentText(text)
            .setContentIntent(open)
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
        if (withDisconnect) {
            val stop = PendingIntent.getService(
                this, 1, Intent(this, VFastService::class.java).setAction(ACTION_DISCONNECT),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            builder.addAction(android.R.drawable.ic_menu_close_clear_cancel, "Ngắt", stop)
        }
        return builder.build()
    }

    private fun startForegroundCompat(text: String) {
        val nm = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && nm.getNotificationChannel(CHANNEL_ID) == null) {
            val ch = NotificationChannel(CHANNEL_ID, "Neko v2ray", NotificationManager.IMPORTANCE_LOW)
            ch.setShowBadge(false)
            nm.createNotificationChannel(ch)
        }
        val type = if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0
        ServiceCompat.startForeground(this, NOTIF_ID, notification(text, true), type)
    }

    fun updateNotification(text: String) {
        if (active !== this) return
        runCatching {
            getSystemService(NotificationManager::class.java).notify(NOTIF_ID, notification(text, true))
        }
    }

    private fun dnsServer(preferred: String): String {
        val text = preferred.trim()
        if (text.isEmpty()) return "1.1.1.1"
        val numeric = Regex("^[0-9a-fA-F:.]+$")
        if (!numeric.matches(text)) return "1.1.1.1"
        return try {
            val addr = java.net.InetAddress.getByName(text)
            if (addr.hostAddress != null) text else "1.1.1.1"
        } catch (_: Throwable) {
            "1.1.1.1"
        }
    }

    /**
     * Builds the tun interface for these settings. The app itself and DirectApps bypass the VPN, so
     * Xray reaches the real network and the phone reaches Xray's probes directly.
     */
    fun openTun(settings: Settings): ParcelFileDescriptor? {
        closeTun()
        val builder = Builder()
            .setSession("Neko v2ray")
            .setMtu(1500)
            .addAddress("172.19.0.1", 30)
            .addRoute("0.0.0.0", 0)
            .addAddress("fc00::10:1:0:1", 126)
            .addRoute("::", 0)
            .addDnsServer(dnsServer(settings.remoteDNS))
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) builder.setMetered(false)
        runCatching { builder.addDisallowedApplication(packageName) }
        for (app in settings.directApps) {
            val name = app.trim()
            if (name.isEmpty() || name == packageName) continue
            runCatching { builder.addDisallowedApplication(name) }
        }
        val fd = try {
            builder.establish()
        } catch (_: Throwable) {
            null
        } ?: return null
        tun = fd
        return fd
    }

    fun currentTun(): ParcelFileDescriptor? = tun

    fun closeTun() {
        runCatching { tun?.close() }
        tun = null
    }

    /** Removes the notification and ends the service after the tunnel has been stopped. */
    fun finishService() {
        leaving = true
        closeTun()
        runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
        if (active === this) active = null
        stopSelf()
    }

    override fun onRevoke() {
        AppState.scope.launch { AppState.onRevoked() }
        super.onRevoke()
    }

    override fun onDestroy() {
        closeTun()
        if (active === this) {
            active = null
            NekoEngine.stop()
            if (!leaving) {
                AppState.scope.launch { AppState.onServiceLost() }
            }
        }
        super.onDestroy()
    }
}
