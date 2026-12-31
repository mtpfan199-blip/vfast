package com.vfast.app

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.net.InetSocketAddress
import java.net.Socket

/**
 * Mirrors Neko's AutoConnectService: on mobile data pick the quickest server and dial,
 * on Wi-Fi drop the tunnel. Kept alive only while one of the two switches is on.
 */
class AutoConnectService : android.app.Service() {

    companion object {
        private const val CHANNEL_ID = "vfast_auto"
        private const val NOTIF_ID = 43

        @Volatile
        private var pausedUntil = 0L

        /** A manual stop must stay stopped; network callbacks see the VPN drop as a "new" mobile network. */
        fun pauseAuto(ms: Long) {
            pausedUntil = System.currentTimeMillis() + ms
        }

        fun sync(ctx: Context) {
            val want = ProfileStore.autoMobile(ctx) || ProfileStore.autoWifi(ctx)
            val i = Intent(ctx, AutoConnectService::class.java)
            if (want) {
                ContextCompat.startForegroundService(ctx, i)
            } else {
                ctx.stopService(i)
            }
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val cm by lazy { getSystemService(ConnectivityManager::class.java) }
    private var lastEvaluate = 0L

    private val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) = schedule()
        override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) = schedule()
        override fun onLost(network: Network) = schedule()
    }

    override fun onCreate() {
        super.onCreate()
        startForegroundCompat()
        val req = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .build()
        runCatching { cm.registerNetworkCallback(req, callback) }
        schedule()
    }

    private fun schedule() {
        val now = System.currentTimeMillis()
        if (now - lastEvaluate < 1500) return
        lastEvaluate = now
        scope.launch {
            delay(800)
            evaluate()
        }
    }

    private suspend fun evaluate() {
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return
        val wifi = caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
        val mobile = caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)
        if (wifi && ProfileStore.autoWifi(this)) {
            if (AppState.status.value != VpnStatus.DISCONNECTED) {
                AppState.log("Wi-Fi: tự ngắt theo cài đặt")
                VFastService.disconnect(this, manual = false)
            }
            return
        }
        if (mobile && ProfileStore.autoMobile(this)) {
            if (System.currentTimeMillis() < pausedUntil) return
            val status = AppState.status.value
            if (status == VpnStatus.CONNECTED || status == VpnStatus.CONNECTING) return
            val profiles = ProfileStore.load(this)
            if (profiles.isEmpty()) {
                AppState.log("Tự kết nối 4G: chưa có cấu hình")
                return
            }
            AppState.log("4G: đang đo máy chủ nhanh nhất…")
            val best = pickFastest(profiles)
            AppState.log("4G: chọn ${best.name}")
            VFastService.connect(this, best)
        }
    }

    private suspend fun pickFastest(list: List<Profile>): Profile {
        val timings = list.map { p ->
            scope.async {
                val ms = tcpDelay(p.address, p.port)
                p to ms
            }
        }.awaitAll()
        val reachable = timings.filter { it.second >= 0 }
        return (reachable.minByOrNull { it.second } ?: timings.minByOrNull { it.second }!!).first
    }

    private fun tcpDelay(host: String, port: Int): Int {
        val started = System.nanoTime()
        return try {
            Socket().use { s ->
                s.connect(InetSocketAddress(host, port), 2000)
                ((System.nanoTime() - started) / 1_000_000L).toInt()
            }
        } catch (_: Throwable) {
            -1
        }
    }

    private fun startForegroundCompat() {
        val nm = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && nm.getNotificationChannel(CHANNEL_ID) == null) {
            nm.createNotificationChannel(NotificationChannel(CHANNEL_ID, "VFast auto", NotificationManager.IMPORTANCE_LOW))
        }
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val n = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_lock_lock)
            .setContentTitle("VFast Auto")
            .setContentText("Đang theo dõi Wi-Fi / 4G")
            .setContentIntent(open)
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
        val type = if (Build.VERSION.SDK_INT >= 34) android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0
        ServiceCompat.startForeground(this, NOTIF_ID, n, type)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!ProfileStore.autoMobile(this) && !ProfileStore.autoWifi(this)) {
            stopSelf()
        } else {
            schedule()
        }
        return START_STICKY
    }

    override fun onDestroy() {
        runCatching { cm.unregisterNetworkCallback(callback) }
        scope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?) = null
}
