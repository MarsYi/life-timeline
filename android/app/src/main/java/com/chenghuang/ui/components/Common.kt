package com.chenghuang.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chenghuang.ui.theme.LtAccent
import com.chenghuang.ui.theme.LtAmber
import com.chenghuang.ui.theme.LtFaint
import com.chenghuang.ui.theme.LtInk
import com.chenghuang.ui.theme.LtInk2
import com.chenghuang.ui.theme.LtLine
import com.chenghuang.ui.theme.LtMuted
import com.chenghuang.ui.theme.LtRed
import com.chenghuang.ui.theme.LtSurface
import com.chenghuang.util.statusMeta
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

val CardShape = RoundedCornerShape(12.dp)
val ControlShape = RoundedCornerShape(8.dp)

@Composable
fun CompactTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String? = null,
    enabled: Boolean = true,
    readOnly: Boolean = false,
    singleLine: Boolean = true,
    minLines: Int = 1,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    suffix: String? = null,
    height: Int = 44,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    val borderColor = when {
        focused && enabled -> LtAccent
        else -> LtLine
    }
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier,
        enabled = enabled,
        readOnly = readOnly,
        singleLine = singleLine,
        minLines = minLines,
        textStyle = TextStyle(
            color = if (enabled) LtInk else LtMuted,
            fontSize = 13.5.sp,
            lineHeight = 19.sp,
        ),
        cursorBrush = SolidColor(LtAccent),
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions,
        visualTransformation = visualTransformation,
        interactionSource = interactionSource,
        decorationBox = { innerTextField ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = height.dp)
                    .background(Color.White, ControlShape)
                    .border(1.dp, borderColor, ControlShape)
                    .padding(horizontal = 11.dp, vertical = if (singleLine) 0.dp else 8.dp),
                verticalAlignment = if (singleLine) Alignment.CenterVertically else Alignment.Top,
            ) {
                if (leading != null) {
                    leading()
                    Spacer(Modifier.width(7.dp))
                }
                Box(
                    modifier = Modifier.weight(1f),
                    contentAlignment = if (singleLine) Alignment.CenterStart else Alignment.TopStart,
                ) {
                    if (value.isEmpty() && !placeholder.isNullOrBlank()) {
                        Text(placeholder, fontSize = 13.sp, color = LtFaint, lineHeight = 19.sp)
                    }
                    innerTextField()
                }
                if (suffix != null) {
                    Spacer(Modifier.width(6.dp))
                    Text(suffix, fontSize = 12.sp, color = LtMuted)
                }
                if (trailing != null) {
                    Spacer(Modifier.width(6.dp))
                    trailing()
                }
            }
        },
    )
}

fun statusColor(status: String): Color = Color(statusMeta(status).color)

@Composable
fun LtCard(
    modifier: Modifier = Modifier,
    padding: PaddingValues = PaddingValues(12.dp),
    color: Color = LtSurface,
    borderColor: Color = LtLine,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = CardShape,
        color = color,
        border = BorderStroke(1.dp, borderColor),
    ) {
        Column(modifier = Modifier.padding(padding), content = content)
    }
}

@Composable
fun StatusPill(status: String, label: String = statusMeta(status).label) {
    val color = statusColor(status)
    val bg = if (status == "later" || status == "projected") Color(0xFFF0F0ED) else color.copy(alpha = 0.10f)
    Text(
        text = label,
        color = color,
        fontSize = 10.5.sp,
        fontWeight = FontWeight.Medium,
        modifier = Modifier
            .background(bg, RoundedCornerShape(50))
            .padding(horizontal = 6.dp, vertical = 2.dp),
    )
}

@Composable
fun SoftChip(
    text: String,
    color: Color = LtMuted,
    bg: Color = Color(0xFFF1F1EE),
    modifier: Modifier = Modifier,
) {
    Text(
        text = text,
        color = color,
        fontSize = 10.5.sp,
        fontWeight = FontWeight.Medium,
        modifier = modifier
            .background(bg, RoundedCornerShape(50))
            .padding(horizontal = 6.dp, vertical = 2.dp),
    )
}

@Composable
fun SelectPill(
    text: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Text(
        text = text,
        color = if (selected) Color.White else LtInk2,
        fontSize = 12.5.sp,
        fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(if (selected) LtAccent else LtSurface)
            .border(1.dp, if (selected) LtAccent else LtLine, RoundedCornerShape(50))
            .clickable(onClick = onClick)
            .padding(horizontal = 11.dp, vertical = 5.dp),
    )
}

@Composable
fun StatusDot(color: Color, size: Int = 8) {
    Box(
        modifier = Modifier
            .size(size.dp)
            .background(color, CircleShape),
    )
}

@Composable
fun OfflineBanner(savedAt: Long?, modifier: Modifier = Modifier) {
    val text = if (savedAt != null) {
        "离线 · 显示 ${formatTime(savedAt)} 的缓存数据"
    } else {
        "离线 · 显示缓存数据"
    }
    Surface(
        color = Color(0xFFFFF6E5),
        shape = ControlShape,
        border = BorderStroke(1.dp, Color(0xFFF0DDB8)),
        modifier = modifier.fillMaxWidth(),
    ) {
        Text(
            text = text,
            color = LtAmber,
            fontSize = 11.5.sp,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
        )
    }
}

@Composable
fun ErrorBanner(text: String, modifier: Modifier = Modifier, onRetry: (() -> Unit)? = null) {
    Surface(
        color = LtRed.copy(alpha = 0.07f),
        shape = ControlShape,
        border = BorderStroke(1.dp, LtRed.copy(alpha = 0.25f)),
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = text,
                color = Color(0xFFB3261E),
                fontSize = 11.5.sp,
                lineHeight = 16.sp,
                modifier = Modifier.weight(1f),
            )
            if (onRetry != null) {
                TextButton(onClick = onRetry, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)) {
                    Text("重试", fontSize = 11.5.sp)
                }
            }
        }
    }
}

@Composable
fun LoadingBox(modifier: Modifier = Modifier, text: String? = null) {
    Column(
        modifier = modifier.fillMaxWidth().padding(vertical = 22.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        CircularProgressIndicator(color = LtAccent, strokeWidth = 2.dp, modifier = Modifier.size(22.dp))
        if (text != null) {
            Spacer(Modifier.height(8.dp))
            Text(text, color = LtMuted, fontSize = 12.sp)
        }
    }
}

@Composable
fun EmptyState(
    title: String,
    description: String? = null,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(title, color = LtInk, fontSize = 14.5.sp, fontWeight = FontWeight.Medium)
        if (!description.isNullOrBlank()) {
            Spacer(Modifier.height(5.dp))
            Text(description, color = LtMuted, fontSize = 12.sp, textAlign = TextAlign.Center, lineHeight = 18.sp)
        }
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.height(12.dp))
            Button(
                onClick = onAction,
                shape = ControlShape,
                colors = ButtonDefaults.buttonColors(containerColor = LtAccent),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 0.dp),
                modifier = Modifier.height(38.dp),
            ) { Text(actionLabel, fontSize = 13.sp) }
        }
    }
}

@Composable
fun ConfirmDialog(
    title: String,
    message: String,
    confirmText: String = "确定",
    dismissText: String = "取消",
    danger: Boolean = false,
    loading: Boolean = false,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = { if (!loading) onDismiss() },
        containerColor = LtSurface,
        shape = CardShape,
        title = { Text(title, fontWeight = FontWeight.SemiBold, fontSize = 16.sp) },
        text = { Text(message, color = Color(0xFF35393F), fontSize = 13.5.sp, lineHeight = 20.sp) },
        confirmButton = {
            TextButton(
                onClick = onConfirm,
                enabled = !loading,
                colors = ButtonDefaults.textButtonColors(contentColor = if (danger) LtRed else LtAccent),
            ) { Text(if (loading) "处理中…" else confirmText) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !loading) { Text(dismissText, color = LtMuted) }
        },
    )
}

fun formatTime(millis: Long): String =
    SimpleDateFormat("MM-dd HH:mm", Locale.CHINA).format(Date(millis))

fun formatFullTime(millis: Long): String =
    SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.CHINA).format(Date(millis))
