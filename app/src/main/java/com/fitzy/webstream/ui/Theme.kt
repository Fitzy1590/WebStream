package com.fitzy.webstream.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/** Tactical dark palette (Deep Slate / Cyber Teal / Emerald / Amber). */
object Palette {
    val Slate = Color(0xFF0F172A)
    val Panel = Color(0xFF1E293B)
    val PanelHigh = Color(0xFF273449)
    val Teal = Color(0xFF00F2FE)
    val TealDeep = Color(0xFF0B3B48)
    val Emerald = Color(0xFF10B981)
    val Amber = Color(0xFFF59E0B)
    val Text = Color(0xFFE2E8F0)
    val Muted = Color(0xFF94A3B8)
    val Outline = Color(0xFF475569)
}

private val Scheme = darkColorScheme(
    primary = Palette.Teal, onPrimary = Palette.Slate,
    primaryContainer = Palette.TealDeep, onPrimaryContainer = Palette.Teal,
    secondary = Palette.Emerald, onSecondary = Palette.Slate,
    tertiary = Palette.Amber, onTertiary = Palette.Slate,
    background = Palette.Slate, onBackground = Palette.Text,
    surface = Palette.Slate, onSurface = Palette.Text,
    surfaceVariant = Palette.Panel, onSurfaceVariant = Palette.Muted,
    surfaceContainerLowest = Palette.Slate, surfaceContainerLow = Palette.Panel, surfaceContainer = Palette.Panel,
    surfaceContainerHigh = Palette.PanelHigh, surfaceContainerHighest = Palette.PanelHigh,
    outline = Palette.Outline, outlineVariant = Palette.PanelHigh,
)

@Composable
fun WebStreamTheme(content: @Composable () -> Unit) = MaterialTheme(colorScheme = Scheme, content = content)
