package com.example.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

// Core Dark System Palette (from specification)
val PrimaryBackgroundDark = Color(0xFF0A0F1C)
val SecondaryBackgroundDark = Color(0xFF111827)
val SwitchHousingDark = Color(0xFF1A2236)
val RaisedSwitchSurfaceDark = Color(0xFF243049)
val RecessedSwitchSurfaceDark = Color(0xFF0E1524)

// Core Light System Palette
val PrimaryBackgroundLight = Color(0xFFF4F6FB)
val SecondaryBackgroundLight = Color(0xFFFFFFFF)
val SwitchHousingLight = Color(0xFFE9EDF5)
val RaisedSwitchSurfaceLight = Color(0xFFFFFFFF)
val RecessedSwitchSurfaceLight = Color(0xFFDDE4EF)

// Semantic Accents & States
val AccentTurquoise = Color(0xFF2DD4BF)
val AccentTurquoiseDark = Color(0xFF0F766E) // light theme accent: 5.5:1 on white, 5.1:1 under light-on-accent button labels
val StateOnEmerald = Color(0xFF34D399)
val StateOnEmeraldDark = Color(0xFF047857) // light theme "on": 5.5:1 on white
val StateOffSlate = Color(0xFF718096)
val StateWarningAmber = Color(0xFFFFB547)
val StateErrorRed = Color(0xFFFF5555)

// Text & Border Tokens
val TextPrimaryDark = Color(0xFFF8FAFC)
val TextSecondaryDark = Color(0xFF94A3B8)
val TextMutedDark = Color(0xFF64748B)
val BorderGlassDark = Color(0xFF263149)
val HighlightSpecularDark = Color(0x28FFFFFF)
val ShadowDeepDark = Color(0xCC060B14)

val TextPrimaryLight = Color(0xFF0F172A)
val TextSecondaryLight = Color(0xFF475569)
val TextMutedLight = Color(0xFF64748B)
val BorderGlassLight = Color(0xFFE2E8F0)
val HighlightSpecularLight = Color(0xCCFFFFFF)
val ShadowDeepLight = Color(0x1A1E293B)

@Immutable
data class SmartHomeColors(
    val isDark: Boolean,
    val primaryBg: Color,
    val secondaryBg: Color,
    val switchHousing: Color,
    val switchHousingOuterRim: Color,
    val raisedSwitchSurface: Color,
    val recessedSwitchSurface: Color,
    val primaryAccent: Color,
    val onState: Color,
    val offState: Color,
    val warning: Color,
    val error: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color,
    val glassBorder: Color,
    val specularHighlight: Color,
    val deepShadow: Color,
    val cardGlassSurface: Color,
)

val DarkSmartHomeColors = SmartHomeColors(
    isDark = true,
    primaryBg = PrimaryBackgroundDark,
    secondaryBg = SecondaryBackgroundDark,
    switchHousing = SwitchHousingDark,
    switchHousingOuterRim = Color(0xFF222C45),
    raisedSwitchSurface = RaisedSwitchSurfaceDark,
    recessedSwitchSurface = RecessedSwitchSurfaceDark,
    primaryAccent = AccentTurquoise,
    onState = StateOnEmerald,
    offState = StateOffSlate,
    warning = StateWarningAmber,
    error = StateErrorRed,
    textPrimary = TextPrimaryDark,
    textSecondary = TextSecondaryDark,
    textMuted = TextMutedDark,
    glassBorder = BorderGlassDark,
    specularHighlight = HighlightSpecularDark,
    deepShadow = ShadowDeepDark,
    cardGlassSurface = Color(0xFF131B2E),
)

val LightSmartHomeColors = SmartHomeColors(
    isDark = false,
    primaryBg = PrimaryBackgroundLight,
    secondaryBg = SecondaryBackgroundLight,
    switchHousing = SwitchHousingLight,
    switchHousingOuterRim = Color(0xFFEDF2F7),
    raisedSwitchSurface = RaisedSwitchSurfaceLight,
    recessedSwitchSurface = RecessedSwitchSurfaceLight,
    primaryAccent = AccentTurquoiseDark,
    onState = StateOnEmeraldDark,
    offState = Color(0xFF64748B),
    warning = Color(0xFFB45309), // was D98200 (2.9:1 on white)
    error = Color(0xFFC62828),
    textPrimary = TextPrimaryLight,
    textSecondary = TextSecondaryLight,
    textMuted = TextMutedLight,
    glassBorder = BorderGlassLight,
    specularHighlight = HighlightSpecularLight,
    deepShadow = ShadowDeepLight,
    cardGlassSurface = Color(0xFFFFFFFF),
)

val LocalSmartHomeColors = staticCompositionLocalOf { DarkSmartHomeColors }
