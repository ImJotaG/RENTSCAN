package com.imjotag.rentscan.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

object C {
    val Accent = Color(0xFFF26B1D)
    val Ink = Color(0xFF1B1F24)
    val Muted = Color(0xFF6B7280)
    val Line = Color(0xFFE6E8EB)
    val Soft = Color(0xFFF6F7F9)
    val Ok = Color(0xFF16A34A)
    val Warn = Color(0xFFD97706)
    val Bad = Color(0xFFDC2626)
}

@Composable
fun RentScanTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = lightColorScheme(
            primary = C.Accent,
            onPrimary = Color.White,
            background = Color.White,
            surface = Color.White,
            onSurface = C.Ink,
            surfaceVariant = C.Soft,
            outline = C.Line,
            error = C.Bad
        ),
        content = content
    )
}
