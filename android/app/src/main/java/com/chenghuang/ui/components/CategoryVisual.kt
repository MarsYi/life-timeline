package com.chenghuang.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

data class CategoryVisualStyle(
    val emoji: String,
    val background: Color,
    val border: Color,
    val accent: Color,
)

fun categoryVisual(name: String): CategoryVisualStyle {
    val n = name.trim()
    return when {
        n.contains("生日") || n.contains("诞辰") ->
            CategoryVisualStyle("🎂", Color(0xFFFFF3E8), Color(0xFFF6DDC6), Color(0xFFC2692B))
        n.contains("保养") || n.contains("车") ->
            CategoryVisualStyle("🚗", Color(0xFFEAF2FF), Color(0xFFD2DEF5), Color(0xFF2C5FE8))
        n.contains("证") ->
            CategoryVisualStyle("🪪", Color(0xFFFFF6E1), Color(0xFFF0DEB2), Color(0xFF9A6B00))
        n.contains("药") ->
            CategoryVisualStyle("💊", Color(0xFFE6F4EF), Color(0xFFBEE2D7), Color(0xFF0F7B63))
        n.contains("健康") || n.contains("医疗") ->
            CategoryVisualStyle("🩺", Color(0xFFE6F4F8), Color(0xFFBFE1EB), Color(0xFF0E7490))
        n.contains("家电") || n.contains("数码") || n.contains("电器") ->
            CategoryVisualStyle("🔌", Color(0xFFEEECFA), Color(0xFFD0CBF3), Color(0xFF5446B8))
        n.contains("居家") || n.contains("生活") ->
            CategoryVisualStyle("🏠", Color(0xFFF1F5E4), Color(0xFFD6E2B8), Color(0xFF5B7027))
        n.contains("工作") || n.contains("学习") ->
            CategoryVisualStyle("📘", Color(0xFFEAF1F8), Color(0xFFC7D8EA), Color(0xFF3F5F8A))
        n.contains("纪念") || n.contains("节日") || n.contains("恋爱") || n.contains("结婚") ->
            CategoryVisualStyle("💐", Color(0xFFF8EDFA), Color(0xFFE7D1EC), Color(0xFF9B4FB3))
        else ->
            CategoryVisualStyle("📌", Color(0xFFEEF5F0), Color(0xFFD4E3D7), Color(0xFF2F7D5B))
    }
}

@Composable
fun CategoryEmojiBadge(
    emoji: String,
    modifier: Modifier = Modifier,
    size: Dp = 30.dp,
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(size * 0.3f))
            .background(Color.White.copy(alpha = 0.78f)),
        contentAlignment = Alignment.Center,
    ) {
        Text(emoji, fontSize = (size.value * 0.54f).sp, lineHeight = (size.value * 0.64f).sp)
    }
}

@Composable
fun CategoryWatermark(
    emoji: String,
    modifier: Modifier = Modifier,
    size: Dp = 64.dp,
    alpha: Float = 0.9f,
    rotation: Float = -8f,
) {
    Box(
        modifier = modifier.graphicsLayer {
            this.alpha = alpha
            rotationZ = rotation
        },
        contentAlignment = Alignment.Center,
    ) {
        Text(emoji, fontSize = size.value.sp, lineHeight = (size.value * 1.12f).sp)
    }
}
