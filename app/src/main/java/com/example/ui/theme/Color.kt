package com.example.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

// Core Dark System Palette (from specification)
val PrimaryBackgroundDark = Color(0xFF101827)
val SecondaryBackgroundDark = Color(0xFF172438)
val SwitchHousingDark = Color(0xFF202F43)
val RaisedSwitchSurfaceDark = Color(0xFF2B3D52)
val RecessedSwitchSurfaceDark = Color(0xFF162131)

// Core Light System Palette
val PrimaryBackgroundLight = Color(0xFFF0F4F9)
val SecondaryBackgroundLight = Color(0xFFFFFFFF)
val SwitchHousingLight = Color(0xFFE1E8F0)
val RaisedSwitchSurfaceLight = Color(0xFFF7FAFC)
val RecessedSwitchSurfaceLight = Color(0xFFD5DFEA)

// Semantic Accents & States
val AccentTurquoise = Color(0xFF16D9D0)
val AccentTurquoiseDark = Color(0xFF0E9F98)
val StateOnEmerald = Color(0xFF35E58D)
val StateOnEmeraldDark = Color(0xFF1FA664)
val StateOffSlate = Color(0xFF718096)
val StateWarningAmber = Color(0xFFFFB547)
val StateErrorRed = Color(0xFFFF5555)

// Text & Border Tokens
val TextPrimaryDark = Color(0xFFF1F5F9)
val TextSecondaryDark = Color(0xFF94A3B8)
val TextMutedDark = Color(0xFF64748B)
val BorderGlassDark = Color(0xFF334760)
val HighlightSpecularDark = Color(0x28FFFFFF)
val ShadowDeepDark = Color(0xCC060B14)

val TextPrimaryLight = Color(0xFF0F172A)
val TextSecondaryLight = Color(0xFF475569)
val TextMutedLight = Color(0xFF64748B)
val BorderGlassLight = Color(0xFFCBD5E1)
val HighlightSpecularLight = Color(0xCCFFFFFF)
val ShadowDeepLight = Color(0x331E293B)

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
    switchHousingOuterRim = Color(0xFF283A52),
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
    cardGlassSurface = Color(0xCC172438),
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
    offState = StateOffSlate,
    warning = Color(0xFFD98200),
    error = Color(0xFFD93030),
    textPrimary = TextPrimaryLight,
    textSecondary = TextSecondaryLight,
    textMuted = TextMutedLight,
    glassBorder = BorderGlassLight,
    specularHighlight = HighlightSpecularLight,
    deepShadow = ShadowDeepLight,
    cardGlassSurface = Color(0xE6FFFFFF),
)

val LocalSmartHomeColors = staticCompositionLocalOf { DarkSmartHomeColors }
