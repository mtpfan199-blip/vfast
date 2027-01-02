package com.vfast.app

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

enum class NekoKind { GOLD, SKY, PINK, MINT, PLAIN }

@Composable
fun NekoFrame(
    fill: Color,
    modifier: Modifier = Modifier,
    border: Color = LocalNekoColors.current.ink,
    pad: Dp = 0.dp,
    content: @Composable BoxScope.() -> Unit,
) {
    Box(modifier.background(border).padding(2.dp).background(fill).padding(pad), content = content)
}

@Composable
fun NekoPanel(
    fill: Color,
    modifier: Modifier = Modifier,
    border: Color = LocalNekoColors.current.ink,
    padH: Dp = 14.dp,
    padV: Dp = 12.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier.background(border).padding(2.dp).background(fill).padding(horizontal = padH, vertical = padV),
        content = content,
    )
}

@Composable
fun NekoButton(
    text: String,
    kind: NekoKind = NekoKind.GOLD,
    enabled: Boolean = true,
    small: Boolean = false,
    big: Boolean = false,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val c = LocalNekoColors.current
    val fill = when (kind) {
        NekoKind.GOLD -> c.gold
        NekoKind.SKY -> c.sky
        NekoKind.PINK -> c.pink
        NekoKind.MINT -> c.mint
        NekoKind.PLAIN -> c.card
    }
    val ink = if (kind == NekoKind.PLAIN) c.text else c.on
    val fontSize = when {
        big -> 30.sp
        small -> 17.sp
        else -> 20.sp
    }
    val lineHeight = when {
        big -> 34.sp
        small -> 20.sp
        else -> 24.sp
    }
    Box(
        modifier
            .alpha(if (enabled) 1f else 0.5f)
            .background(c.ink)
            .padding(2.dp)
            .background(fill)
            .clickable(enabled = enabled) {
                AppState.play("tap")
                onClick()
            }
            .padding(
                horizontal = when { big -> 16.dp; small -> 10.dp; else -> 14.dp },
                vertical = when { big -> 12.dp; small -> 5.dp; else -> 8.dp },
            ),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            color = ink,
            fontFamily = NekoFont,
            fontSize = fontSize,
            lineHeight = lineHeight,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
fun NekoChip(text: String, active: Boolean, onClick: () -> Unit) {
    val c = LocalNekoColors.current
    Box(
        Modifier
            .background(c.ink)
            .padding(1.5.dp)
            .background(if (active) c.gold else c.card)
            .clickable {
                AppState.play("select")
                onClick()
            }
            .padding(horizontal = 11.dp, vertical = 4.dp),
    ) {
        Text(
            text,
            color = if (active) c.on else c.text,
            fontFamily = NekoFont,
            fontSize = 18.sp,
            lineHeight = 21.sp,
            maxLines = 1,
        )
    }
}

@Composable
fun NekoField(
    value: String,
    onChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    singleLine: Boolean = true,
    minLines: Int = 1,
    numeric: Boolean = false,
    password: Boolean = false,
    onDone: (() -> Unit)? = null,
) {
    val c = LocalNekoColors.current
    BasicTextField(
        value = value,
        onValueChange = onChange,
        singleLine = singleLine,
        minLines = minLines,
        textStyle = TextStyle(color = c.text, fontFamily = NekoFont, fontSize = 20.sp, lineHeight = 23.sp),
        cursorBrush = SolidColor(c.accent),
        keyboardOptions = KeyboardOptions(
            keyboardType = when {
                numeric -> KeyboardType.Number
                password -> KeyboardType.Password
                else -> KeyboardType.Text
            },
            imeAction = if (singleLine) ImeAction.Done else ImeAction.Default,
        ),
        keyboardActions = KeyboardActions(onDone = { onDone?.invoke() }),
        modifier = modifier.background(c.field).border(2.dp, c.ink).padding(horizontal = 10.dp, vertical = 8.dp),
        decorationBox = { inner ->
            Box {
                if (value.isEmpty() && placeholder.isNotEmpty()) {
                    Text(placeholder, color = c.soft, fontFamily = NekoFont, fontSize = 20.sp, lineHeight = 23.sp)
                }
                inner()
            }
        },
    )
}

@Composable
fun NekoCaption(title: String, detail: String? = null) {
    val c = LocalNekoColors.current
    Column {
        Text(title, color = c.text, fontFamily = NekoFont, fontSize = 20.sp, lineHeight = 23.sp)
        if (!detail.isNullOrEmpty()) {
            Text(detail, color = c.soft, fontFamily = NekoFont, fontSize = 17.sp, lineHeight = 20.sp, modifier = Modifier.padding(top = 2.dp))
        }
    }
}

@Composable
fun NekoSwitch(checked: Boolean, enabled: Boolean = true) {
    val c = LocalNekoColors.current
    Box(
        Modifier
            .size(width = 52.dp, height = 28.dp)
            .alpha(if (enabled) 1f else 0.5f)
            .background(c.ink)
            .padding(2.dp)
            .background(if (checked) c.mint else c.soft.copy(alpha = 0.5f))
            .padding(horizontal = 4.dp),
        contentAlignment = if (checked) Alignment.CenterEnd else Alignment.CenterStart,
    ) {
        Box(Modifier.size(20.dp).background(Color.White).border(2.dp, c.ink))
    }
}

@Composable
fun NekoToggleRow(
    title: String,
    detail: String? = null,
    checked: Boolean,
    enabled: Boolean = true,
    onChange: (Boolean) -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .alpha(if (enabled) 1f else 0.5f)
            .clickable(enabled = enabled) {
                AppState.play(if (checked) "toggle_off" else "toggle_on")
                onChange(!checked)
            }
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, color = LocalNekoColors.current.text, fontFamily = NekoFont, fontSize = 20.sp, lineHeight = 23.sp)
            if (!detail.isNullOrEmpty()) {
                Text(detail, color = LocalNekoColors.current.soft, fontFamily = NekoFont, fontSize = 17.sp, lineHeight = 20.sp, modifier = Modifier.padding(top = 2.dp))
            }
        }
        Spacer(Modifier.width(12.dp))
        NekoSwitch(checked = checked, enabled = enabled)
    }
}

@Composable
fun NekoSection(title: String, content: @Composable ColumnScope.() -> Unit) {
    val c = LocalNekoColors.current
    Column(Modifier.fillMaxWidth().padding(bottom = 16.dp)) {
        NekoFrame(fill = c.gold, modifier = Modifier.fillMaxWidth()) {
            Text(
                title,
                color = c.on,
                fontFamily = NekoFont,
                fontSize = 22.sp,
                lineHeight = 26.sp,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            )
        }
        Spacer(Modifier.height(6.dp))
        NekoPanel(fill = c.card, modifier = Modifier.fillMaxWidth(), padH = 14.dp, padV = 14.dp) {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp), content = content)
        }
    }
}

@Composable
fun DelayTag(ms: Long?) {
    if (ms == null) return
    val (bg, fg) = when {
        ms < 0 || ms > 999 -> Color(0xFFFFE0E4) to Color(0xFFB3152F)
        ms >= 400 -> Color(0xFFFFF2C4) to Color(0xFF855000)
        else -> Color(0xFFDDFBE9) to Color(0xFF0B6B43)
    }
    Text(
        if (ms < 0) "LỖI" else "$ms ms",
        color = fg,
        fontFamily = NekoFont,
        fontSize = 18.sp,
        lineHeight = 21.sp,
        maxLines = 1,
        modifier = Modifier.background(bg, RoundedCornerShape(5.dp)).padding(horizontal = 7.dp),
    )
}

@Composable
fun NekoPill(text: String, fill: Color, fg: Color = LocalNekoColors.current.on) {
    Text(
        text,
        color = fg,
        fontFamily = NekoFont,
        fontSize = 16.sp,
        lineHeight = 19.sp,
        modifier = Modifier.background(fill).padding(horizontal = 7.dp),
    )
}

@Composable
fun OptionTag(text: String, color: Color) {
    Text(
        text,
        color = color,
        fontFamily = NekoFont,
        fontSize = 15.sp,
        lineHeight = 18.sp,
        modifier = Modifier.border(2.dp, color).padding(horizontal = 5.dp),
    )
}

@Composable
fun NekoLinkText(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val c = LocalNekoColors.current
    Text(
        text,
        color = c.accent,
        fontFamily = NekoFont,
        fontSize = 19.sp,
        lineHeight = 22.sp,
        modifier = modifier
            .clickable {
                AppState.play("tap")
                onClick()
            }
            .padding(vertical = 2.dp),
    )
}

@Composable
fun NekoNote(text: String, color: Color? = null, modifier: Modifier = Modifier) {
    Text(
        text,
        color = color ?: LocalNekoColors.current.soft,
        fontFamily = NekoFont,
        fontSize = 17.sp,
        lineHeight = 20.sp,
        modifier = modifier,
    )
}

@Composable
fun NekoLine(text: String, color: Color? = null, size: Int = 20, modifier: Modifier = Modifier, maxLines: Int = 1, weight: FontWeight = FontWeight.Normal) {
    Text(
        text,
        color = color ?: LocalNekoColors.current.text,
        fontFamily = NekoFont,
        fontSize = size.sp,
        lineHeight = (size + 3).sp,
        fontWeight = weight,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier,
    )
}

@Composable
fun NekoRule(color: Color? = null) {
    Box(Modifier.fillMaxWidth().height(1.dp).background(color ?: LocalNekoColors.current.ink.copy(alpha = 0.25f)))
}
