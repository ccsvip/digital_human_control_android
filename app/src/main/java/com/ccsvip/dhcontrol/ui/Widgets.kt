package com.ccsvip.dhcontrol.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun Panel(
    title: String,
    modifier: Modifier = Modifier,
    action: @Composable (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(Card)
            .border(1.dp, Line.copy(alpha = 0.6f), RoundedCornerShape(16.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(title, color = TextMain, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
            action?.invoke()
        }
        content()
    }
}

@Composable
fun Pill(text: String, color: Color, modifier: Modifier = Modifier) {
    Text(
        text,
        modifier = modifier
            .clip(RoundedCornerShape(99.dp))
            .background(color.copy(alpha = 0.14f))
            .border(1.dp, color.copy(alpha = 0.28f), RoundedCornerShape(99.dp))
            .padding(horizontal = 10.dp, vertical = 5.dp),
        color = color,
        fontSize = 12.sp,
        fontWeight = FontWeight.Medium,
    )
}

@Composable
fun SoftButton(
    text: String,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    danger: Boolean = false,
    filled: Boolean = false,
    selected: Boolean = false,
    onClick: () -> Unit,
) {
    val minH: Dp
    val bg: Color
    val fg: Color
    val stroke: Color
    when {
        !enabled -> {
            minH = 44.dp
            bg = CardAlt.copy(alpha = 0.55f)
            fg = TextMuted.copy(alpha = 0.5f)
            stroke = Color.Transparent
        }
        filled && danger -> {
            minH = 48.dp
            bg = Coral
            fg = Color.White
            stroke = Color.Transparent
        }
        filled -> {
            minH = 48.dp
            bg = Cyan
            fg = OnCyan
            stroke = Color.Transparent
        }
        selected -> {
            minH = 44.dp
            bg = CyanDim
            fg = Cyan
            stroke = Cyan.copy(alpha = 0.55f)
        }
        danger -> {
            minH = 44.dp
            bg = Coral.copy(alpha = 0.14f)
            fg = Coral
            stroke = Coral.copy(alpha = 0.35f)
        }
        else -> {
            minH = 44.dp
            bg = CardAlt
            fg = TextMain
            stroke = Line.copy(alpha = 0.7f)
        }
    }
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(bg)
            .border(1.dp, stroke, RoundedCornerShape(12.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .defaultMinSize(minHeight = minH)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            color = fg,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
            maxLines = 1,
        )
    }
}

@Composable
fun FieldLabel(text: String) {
    Text(text, color = TextMuted, fontSize = 12.sp)
}
