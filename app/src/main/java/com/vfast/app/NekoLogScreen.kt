package com.vfast.app

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NekoLogScreen(modifier: Modifier = Modifier) {
    val c = LocalNekoColors.current
    val view by AppState.logs.collectAsState()
    var opened by remember { mutableStateOf(setOf<String>()) }
    LaunchedEffect(Unit) { AppState.readLogs() }
    val groups = remember(view) { NekoLog.group(view) }
    val bad = groups.filter { it.cause != null }
    val usual = groups.filter { it.cause == null }

    Box(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 14.dp),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(Modifier.widthIn(max = 760.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                if (bad.isNotEmpty()) "${bad.size} loại lỗi" else "Không có lỗi nào, Neko tự hào ghê~",
                color = if (bad.isNotEmpty()) c.bad else c.good,
                fontFamily = NekoFont,
                fontSize = 27.sp,
                lineHeight = 31.sp,
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                NekoButton(
                    "Tải lại",
                    kind = NekoKind.SKY,
                    small = true,
                    onClick = {
                        AppState.play("tap")
                        AppState.readLogs()
                    },
                )
                NekoButton(
                    "Xuất file .txt",
                    small = true,
                    onClick = { AppState.openDialog(Dlg.ExportLog) },
                )
                NekoButton(
                    "Xoá nhật ký",
                    kind = NekoKind.PINK,
                    small = true,
                    onClick = {
                        runAttempt {
                            AppState.clearLogs()
                            AppState.play("delete")
                            AppState.readLogs()
                        }
                    },
                )
            }

            for (g in bad) {
                val cause = g.cause ?: continue
                val open = g.key in opened
                NekoPanel(fill = c.card, modifier = Modifier.fillMaxWidth(), padH = 14.dp, padV = 12.dp) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                cause.title,
                                color = c.accent,
                                fontFamily = NekoFont,
                                fontSize = 22.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.weight(1f),
                            )
                            Text("×${g.count}", color = c.soft, fontFamily = NekoFont, fontSize = 20.sp)
                        }
                        Text(
                            g.lines[0].take(19),
                            color = c.soft,
                            fontFamily = NekoFont,
                            fontSize = 17.sp,
                        )
                        Text(
                            "Cách sửa: ${cause.fix}",
                            color = c.good,
                            fontFamily = NekoFont,
                            fontSize = 19.sp,
                            lineHeight = 22.sp,
                        )
                        Fold(
                            open = open,
                            onClick = { opened = if (open) opened - g.key else opened + g.key },
                            head = {
                                Text(
                                    g.lines[0].drop(NekoLog.STAMP),
                                    color = c.soft,
                                    fontFamily = NekoFont,
                                    fontSize = 18.sp,
                                    lineHeight = 21.sp,
                                )
                            },
                        )
                        if (open) {
                            val shown = g.lines.take(30)
                            val text = shown.joinToString("\n") + if (g.lines.size > shown.size) "\n" + "và ${g.lines.size - shown.size} dòng cũ hơn" else ""
                            LogBlock(text)
                        }
                    }
                }
            }

            val openUsual = "usual" in opened
            NekoPanel(fill = c.card, modifier = Modifier.fillMaxWidth(), padH = 14.dp, padV = 12.dp) {
                Fold(
                    open = openUsual,
                    onClick = { opened = if (openUsual) opened - "usual" else opened + "usual" },
                    head = {
                        Text(
                            "Nhật ký bình thường, ${view.usual.size} dòng",
                            color = c.text,
                            fontFamily = NekoFont,
                            fontSize = 20.sp,
                        )
                    },
                )
                if (openUsual) {
                    val text = usual.joinToString("\n") { g ->
                        g.lines[0] + if (g.lines.size > 1) "  (×${g.lines.size})" else ""
                    }.ifEmpty { "Chưa có dòng nào." }
                    LogBlock(text)
                }
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun Fold(open: Boolean, onClick: () -> Unit, head: @Composable () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable {
                AppState.play(if (open) "close" else "open")
                onClick()
            }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.weight(1f)) { head() }
        Text("▾", color = LocalNekoColors.current.accent, fontFamily = NekoFont, fontSize = 20.sp)
    }
}

@Composable
private fun LogBlock(text: String) {
    val c = LocalNekoColors.current
    Text(
        text,
        color = c.text,
        fontFamily = NekoFont,
        fontSize = 17.sp,
        lineHeight = 20.sp,
        modifier = Modifier
            .fillMaxWidth()
            .background(c.field)
            .padding(8.dp),
    )
}
