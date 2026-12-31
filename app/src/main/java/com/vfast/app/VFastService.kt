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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import libv2ray.CoreCallbackHandler
import libv2ray.CoreController
import libv2ray.Libv2ray

class VFastService : VpnService() {

    companion object {
        private const val ACTION_CONNECT = "com.vfast.app.CONNECT"
        private const val ACTION_DISCONNECT = "com.vfast.app.DISCONNECT"
        private const val CHANNEL_ID = "vfast_tunnel"
        private const val NOTIF_ID = 42

        fun connect(ctx: Context, profile: Profile) {
            val i = Intent(ctx, VFastService::class.java)
                .setAction(ACTION_CONNECT)
                .putExtra("profile", profile.id)
            ContextCompat.startForegroundService(ctx, i)
        }

        fun disconnect(ctx: Context, manual: Boolean = true) {
            if (manual) AutoConnectService.pauseAuto(30_000)
            val i = Intent(ctx, VFastService::class.java).setAction(ACTION_DISCONNECT)
            ContextCompat.startForegroundService(ctx, i)
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var tun: ParcelFileDescriptor? = null
    private var controller: CoreController? = null
    private var guardJob: Job? = null
    private var current: Profile? = null

    private val callback = object : CoreCallbackHandler {
        override fun startup(): Long = 0L
        override fun shutdown(): Long = 0L
        override fun onEmitStatus(code: Long, message: String?): Long {
            if (!message.isNullOrBlank()) AppState.log(message)
            return 0L
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_CONNECT -> {
                startForegroundCompat("Đang kết nối…")
                val profileId = intent.getStringExtra("profile") ?: ""
                val profile = ProfileStore.load(this).firstOrNull { it.id == profileId }
                if (profile == null) {
                    AppState.log("Không tìm thấy cấu hình")
                    stopSelf()
                    return START_NOT_STICKY
                }
                scope.launch { connectProfile(profile) }
            }
            ACTION_DISCONNECT -> {
                startForegroundCompat("Đang ngắt kết nối…")
                scope.launch { stopTunnel() }
            }
            else -> {
                stopSelf()
            }
        }
        return START_STICKY
    }

    private fun startForegroundCompat(text: String) {
        val nm = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && nm.getNotificationChannel(CHANNEL_ID) == null) {
            val ch = NotificationChannel(CHANNEL_ID, "VFast tunnel", NotificationManager.IMPORTANCE_LOW)
            ch.setShowBadge(false)
            nm.createNotificationChannel(ch)
        }
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_lock_lock)
            .setContentTitle("VFast")
            .setContentText(text)
            .setContentIntent(open)
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
        val type = if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0
        ServiceCompat.startForeground(this, NOTIF_ID, notification, type)
    }

    private fun notifyStatus(text: String) {
        val nm = getSystemService(NotificationManager::class.java)
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val n: Notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_lock_lock)
            .setContentTitle("VFast")
            .setContentText(text)
            .setContentIntent(open)
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
        nm.notify(NOTIF_ID, n)
    }

    private suspend fun connectProfile(p: Profile) {
        current = p
        try {
            stopCoreOnly()
            AppState.setStatus(VpnStatus.CONNECTING)
            AppState.log("Bắt đầu kết nối ${p.name} (${p.address}:${p.port})")

            val config = XrayConfig.build(p, ProfileStore.lanShare(this))

            val builder = Builder()
                .setSession("VFast")
                .setMtu(1500)
                .addAddress("172.19.0.1", 30)
                .addRoute("0.0.0.0", 0)
                // Carry IPv6 inside the tunnel too, otherwise IPv6-capable networks
                // (Viettel 4G included) can leak traffic around the VPN.
                .addAddress("fc00::10:1:0:1", 126)
                .addRoute("::", 0)
                .addDnsServer("1.1.1.1")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) builder.setMetered(false)
            runCatching { builder.addDisallowedApplication(packageName) }
            val fd = builder.establish() ?: throw IllegalStateException("Không tạo được giao diện VPN")
            tun = fd

            Libv2ray.initCoreEnv(filesDir.absolutePath, "")
            val ctrl = CoreController(callback)
            ctrl.startLoop(config, fd.fd)
            controller = ctrl

            AppState.setStatus(VpnStatus.CONNECTED)
            AppState.log("Đã kết nối · core ${Libv2ray.checkVersionX()}")
            val lanNote = if (ProfileStore.lanShare(this)) " · LAN SOCKS5 :10808" else ""
            notifyStatus("Đang bảo vệ kết nối$lanNote")
            startGuard(p)
        } catch (t: Throwable) {
            AppState.log("Lỗi kết nối: ${t.message ?: t.javaClass.simpleName}")
            stopCoreOnly()
            AppState.setStatus(VpnStatus.DISCONNECTED)
            stopSelf()
        }
    }

    /** Xray reports the tunnel alive even when the path is dead; probe through the core and rebuild on stall. */
    private fun startGuard(p: Profile) {
        guardJob?.cancel()
        guardJob = scope.launch {
            var fails = 0
            while (isActive) {
                delay(20_000)
                val c = controller ?: continue
                val ok = runCatching { c.measureDelay("https://www.gstatic.com/generate_204") }.isSuccess
                if (ok) {
                    if (fails > 0) AppState.log("Đường truyền đã ổn định lại")
                    fails = 0
                } else {
                    fails++
                    AppState.log("Không có phản hồi qua tunnel ($fails/2)")
                    if (fails >= 2) {
                        fails = 0
                        AppState.log("Tự kết nối lại…")
                        connectProfile(p)
                    }
                }
            }
        }
    }

    private fun stopCoreOnly() {
        runCatching { controller?.stopLoop() }
        controller = null
        runCatching { tun?.close() }
        tun = null
    }

    private suspend fun stopTunnel() {
        guardJob?.cancel()
        guardJob = null
        current = null
        AppState.setStatus(VpnStatus.DISCONNECTING)
        AppState.log("Đang ngắt kết nối…")
        stopCoreOnly()
        AppState.setStatus(VpnStatus.DISCONNECTED)
        AppState.log("Đã ngắt")
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onRevoke() {
        AppState.setStatus(VpnStatus.DISCONNECTING)
        scope.launch { stopTunnel() }
        super.onRevoke()
    }

    override fun onDestroy() {
        guardJob?.cancel()
        stopCoreOnly()
        if (AppState.status.value != VpnStatus.DISCONNECTED) {
            AppState.setStatus(VpnStatus.DISCONNECTED)
        }
        scope.cancel()
        super.onDestroy()
    }
}
