package com.camshooter.mvp.ui

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp

object Tac {
    val Bg = Color(0xFF0A0D10)
    val Panel = Color(0xFF11161C)
    val Border = Color(0xFF26303D)
    val Accent = Color(0xFF00FF88)
    val Crit = Color(0xFFFFD166)
    val Danger = Color(0xFFFF3B30)
    val Text = Color(0xFFE6EDF3)
    val Muted = Color(0xFF8B949E)
}

val HudShadow = Shadow(
    color = Color.Black.copy(alpha = 0.90f),
    offset = Offset(0f, 2f),
    blurRadius = 4f
)

@Composable
fun HudText(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = Tac.Text,
    fontSize: TextUnit = 12.sp,
    fontWeight: FontWeight = FontWeight.Normal,
    textAlign: TextAlign? = null,
    maxLines: Int = Int.MAX_VALUE
) {
    Text(
        text = text,
        modifier = modifier,
        color = color,
        fontSize = fontSize,
        fontWeight = fontWeight,
        fontFamily = FontFamily.Monospace,
        textAlign = textAlign,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
        style = TextStyle(shadow = HudShadow)
    )
}

fun tacticalColorScheme(): ColorScheme = darkColorScheme(
    primary = Tac.Accent,
    onPrimary = Color.Black,
    secondary = Tac.Crit,
    onSecondary = Color.Black,
    error = Tac.Danger,
    onError = Color.White,
    background = Tac.Bg,
    onBackground = Tac.Text,
    surface = Tac.Panel,
    onSurface = Tac.Text,
    surfaceVariant = Color(0xFF161D26),
    onSurfaceVariant = Tac.Muted,
    outline = Tac.Border
)

@Composable
fun TacticalTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = tacticalColorScheme(),
        content = content
    )
}
