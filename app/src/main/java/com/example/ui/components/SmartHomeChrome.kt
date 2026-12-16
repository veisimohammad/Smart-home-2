package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.domain.model.ConnectionStatus
import com.example.ui.i18n.LocalAppStrings
import com.example.ui.theme.LocalSmartHomeColors
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance

@Composable
fun GlassmorphicCard(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 24.dp,
    accentGlow: Color? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val smartColors = LocalSmartHomeColors.current
    val shape = RoundedCornerShape(cornerRadius)

    // Modern flat card: solid surface, hairline border, soft accent wash when highlighted.
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = shape,
        color = smartColors.cardGlassSurface,
        border = BorderStroke(
            width = 1.dp,
            color = if (accentGlow != null) accentGlow.copy(alpha = 0.28f)
            else smartColors.glassBorder.copy(alpha = if (smartColors.isDark) 0.7f else 1f),
        ),
        tonalElevation = 0.dp,
        shadowElevation = if (smartColors.isDark) 0.dp else 2.dp,
    ) {
        Column(
            modifier = Modifier
                .then(
                    if (accentGlow != null) {
                        Modifier.background(
                            Brush.linearGradient(
                                colors = listOf(
                                    accentGlow.copy(alpha = 0.16f),
                                    Color.Transparent,
                                ),
                                start = Offset.Zero,
                                end = Offset(600f, 600f),
                            )
                        )
                    } else Modifier
                )
                .padding(18.dp),
            content = content,
        )
    }
}

@Composable
fun Physical3DActionButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    accentColor: Color? = null,
    enabled: Boolean = true,
    isLoading: Boolean = false,
) {
    val smartColors = LocalSmartHomeColors.current
    val haptic = LocalHapticFeedback.current
    val activeAccent = accentColor ?: smartColors.primaryAccent
    var isPressed by remember { mutableStateOf(false) }

    val scale by animateFloatAsState(
        targetValue = if (isPressed && enabled) 0.965f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "btn3d_scale",
    )

    Box(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .height(52.dp)
            .scale(scale)
            .clip(RoundedCornerShape(18.dp))
            .background(
                brush = Brush.verticalGradient(
                    colors = if (enabled) {
                        listOf(
                            activeAccent,
                            activeAccent.copy(alpha = 0.82f),
                        )
                    } else {
                        listOf(
                            smartColors.switchHousing.copy(alpha = 0.6f),
                            smartColors.recessedSwitchSurface.copy(alpha = 0.6f),
                        )
                    }
                )
            )
            .border(
                width = 1.2.dp,
                brush = Brush.linearGradient(
                    colors = listOf(
                        if (enabled) activeAccent.copy(alpha = 0.75f) else smartColors.glassBorder,
                        smartColors.specularHighlight,
                        activeAccent.copy(alpha = 0.25f),
                    )
                ),
                shape = RoundedCornerShape(18.dp),
            )
            .semantics {
                role = Role.Button
                if (!enabled || isLoading) disabled()
                onClick {
                    if (!enabled || isLoading) false
                    else {
                        onClick()
                        true
                    }
                }
            }
            .pointerInput(enabled, isLoading) {
                detectTapGestures(
                    onPress = {
                        if (!enabled || isLoading) return@detectTapGestures
                        isPressed = true
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        val released = tryAwaitRelease()
                        isPressed = false
                        if (released) {
                            onClick()
                        }
                    }
                )
            }
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            if (isLoading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(20.dp),
                    color = smartColors.primaryBg,
                    strokeWidth = 2.2.dp,
                )
                Spacer(modifier = Modifier.width(10.dp))
            } else if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (enabled) smartColors.primaryBg else smartColors.textMuted,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
            }
            Text(
                text = text,
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                color = if (enabled) smartColors.primaryBg else smartColors.textMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
fun ConnectionStatusPill(
    status: ConnectionStatus,
    modifier: Modifier = Modifier,
) {
    val smartColors = LocalSmartHomeColors.current
    val strings = LocalAppStrings.current

    val (label, dotColor) = when (status) {
        ConnectionStatus.CONNECTED -> strings.connected to smartColors.onState
        ConnectionStatus.CONNECTING -> strings.connecting to smartColors.warning
        ConnectionStatus.RECONNECTING -> strings.reconnecting to smartColors.warning
        ConnectionStatus.ERROR -> strings.connectionError to smartColors.error
        ConnectionStatus.DISCONNECTED -> strings.disconnected to smartColors.offState
    }
    val animatedColor by animateColorAsState(targetValue = dotColor, label = "conn_dot")

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(50),
        color = smartColors.switchHousing.copy(alpha = 0.9f),
        border = BorderStroke(1.dp, animatedColor.copy(alpha = 0.45f)),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(animatedColor)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = smartColors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
fun OfflinePreviewBanner(
    modifier: Modifier = Modifier,
) {
    val smartColors = LocalSmartHomeColors.current
    val strings = LocalAppStrings.current
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = smartColors.warning.copy(alpha = 0.16f),
        border = BorderStroke(1.dp, smartColors.warning.copy(alpha = 0.5f)),
        shape = RoundedCornerShape(12.dp),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.WifiOff,
                contentDescription = null,
                tint = smartColors.warning,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = strings.offlinePreviewBanner,
                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                color = smartColors.warning,
            )
        }
    }
}

/**
 * Bulk relay button that reuses the look of the relay tiles:
 * [isOn] = true -> the green "ON" tile style, false -> the quiet recessed "OFF" tile style.
 */
@Composable
fun RelayStateButton(
    text: String,
    icon: ImageVector,
    isOn: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val colors = LocalSmartHomeColors.current
    val haptic = LocalHapticFeedback.current
    val shape = RoundedCornerShape(18.dp)
    val accent = colors.onState

    val fill = if (isOn) {
        Brush.verticalGradient(listOf(accent.copy(alpha = 0.26f), accent.copy(alpha = 0.08f)))
    } else {
        Brush.verticalGradient(listOf(colors.recessedSwitchSurface, colors.recessedSwitchSurface))
    }
    val contentColor = when {
        !enabled -> colors.textMuted
        isOn -> readableOn(accent.copy(alpha = 0.17f).compositeOver(colors.cardGlassSurface), accent)
        else -> colors.textSecondary
    }
    val iconColor = if (enabled && !isOn) colors.offState else contentColor

    Row(
        modifier = modifier
            .heightIn(min = 52.dp)
            .clip(shape)
            .background(fill)
            .border(
                width = if (isOn) 1.5.dp else 1.dp,
                color = if (isOn) accent.copy(alpha = 0.6f) else colors.glassBorder,
                shape = shape,
            )
            .semantics { role = Role.Button }
            .clickable(enabled = enabled) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            }
            .padding(horizontal = 14.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(imageVector = icon, contentDescription = null, tint = iconColor, modifier = Modifier.size(20.dp))
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
            color = contentColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Soft tonal button: tinted background + outline + accent label (label contrast is kept at WCAG AA). */
@Composable
fun TonalActionButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    accentColor: Color? = null,
    enabled: Boolean = true,
) {
    val colors = LocalSmartHomeColors.current
    val haptic = LocalHapticFeedback.current
    val accent = accentColor ?: colors.primaryAccent
    val shape = RoundedCornerShape(18.dp)
    val label = if (enabled) {
        readableOn(accent.copy(alpha = 0.14f).compositeOver(colors.cardGlassSurface), accent)
    } else {
        colors.textMuted
    }

    Row(
        modifier = modifier
            .heightIn(min = 52.dp)
            .clip(shape)
            .background(if (enabled) accent.copy(alpha = 0.14f) else colors.recessedSwitchSurface)
            .border(1.dp, if (enabled) accent.copy(alpha = 0.55f) else colors.glassBorder, shape)
            .semantics { role = Role.Button }
            .clickable(enabled = enabled) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            }
            .padding(horizontal = 14.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(imageVector = icon, contentDescription = null, tint = label, modifier = Modifier.size(20.dp))
            Spacer(modifier = Modifier.width(8.dp))
        }
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
            color = label,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private fun contrastRatio(a: Color, b: Color): Float {
    val la = a.luminance()
    val lb = b.luminance()
    return (maxOf(la, lb) + 0.05f) / (minOf(la, lb) + 0.05f)
}

/** Moves [foreground] toward black/white until it reaches [minRatio]:1 contrast on [background]. */
private fun readableOn(background: Color, foreground: Color, minRatio: Float = 4.5f): Color {
    val target = if (background.luminance() > 0.5f) Color.Black else Color.White
    var result = foreground
    var steps = 0
    while (contrastRatio(result, background) < minRatio && steps < 12) {
        result = lerp(result, target, 0.12f)
        steps++
    }
    return result
}
