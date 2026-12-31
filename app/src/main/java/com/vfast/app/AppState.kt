package com.vfast.app

import kotlinx.coroutines.flow.MutableStateFlow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class VpnStatus { DISCONNECTED, CONNECTING, CONNECTED, DISCONNECTING }

object AppState {
    val status = MutableStateFlow(VpnStatus.DISCONNECTED)
    val logs = MutableStateFlow<List<String>>(emptyList())
    val connectedAt = MutableStateFlow(0L)

    private val timeFmt = SimpleDateFormat("HH:mm:ss", Locale.US)

    fun setStatus(s: VpnStatus) {
        status.value = s
        connectedAt.value = if (s == VpnStatus.CONNECTED) System.currentTimeMillis() else 0L
    }

    @Synchronized
    fun log(line: String) {
        val stamped = "${timeFmt.format(Date())}  $line"
        val next = (logs.value + stamped).takeLast(120)
        logs.value = next
    }

    @Synchronized
    fun clearLogs() {
        logs.value = emptyList()
    }
}
