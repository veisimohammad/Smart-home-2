package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.ToggleableState
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.example.domain.model.RelayChannel
import com.example.ui.i18n.LocalAppStrings
import com.example.ui.i18n.PersianCalendarUtil
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.LocalSmartHomeColors
import kotlin.math.roundToInt

/**
 * Custom-drawn 3D Physical Capacitive Touch Wall Switch Card for each of the 16 Relay Channels.
 * Strictly renders confirmed hardware state only; pressing enters pending state until server confirmation.
 */
@Composable
fun RelayWallSwitchCard(
    relay: RelayChannel,
    languageCode: String,
    onToggle: () -> Unit,
    onEditClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val smartColors = LocalSmartHomeColors.current
    val strings = LocalAppStrings.current
    val haptic = LocalHapticFeedback.current

    val isOn = relay.confirmedState == true
    val isUnknown = relay.confirmedState == null
    var isPressed by remember { mutableStateOf(false) }

    // Error shake feedback when lastError appears
    val errorShake = remember { Animatable(0f) }
    LaunchedEffect(relay.lastError) {
        if (!relay.lastError.isNullOrEmpty()) {
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            val offsets = listOf(-8f, 8f, -6f, 6f, -3f, 0f)
            offsets.forEach { target ->
                errorShake.animateTo(target, tween(45))
            }
        }
    }

    // Physical spring-based press depression & ON/OFF surface travel
    val pressScale by animateFloatAsState(
        targetValue = when {
            isPressed -> 0.965f
            isOn -> 1.0f
            else -> 0.99f
        },
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "switch_scale",
    )

    val padElevationFraction by animateFloatAsState(
        targetValue = when {
            isPressed -> 0.05f
            isOn -> 1.0f
            else -> 0.25f
        },
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMediumLow,
        ),
        label = "pad_elevation",
    )

    val padOffsetY by animateDpAsState(
        targetValue = when {
            isPressed -> 3.dp
            isOn -> (-1.5).dp
            else -> 1.5.dp
        },
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "pad_offset_y",
    )

    val glowAlpha by animateFloatAsState(
        targetValue = when {
            relay.isPending -> 0.55f
            isOn -> 0.9f
            else -> 0.0f
        },
        animationSpec = tween(320, easing = FastOutSlowInEasing),
        label = "glow_alpha",
    )

    val statusColor by animateColorAsState(
        targetValue = when {
            !relay.lastError.isNullOrEmpty() -> smartColors.error
            relay.isPending -> smartColors.warning
            isOn -> smartColors.onState
            isUnknown -> smartColors.offState.copy(alpha = 0.65f)
            else -> smartColors.offState
        },
        animationSpec = tween(260),
        label = "status_color",
    )

    val accentGlowColor by animateColorAsState(
        targetValue = when {
            !relay.lastError.isNullOrEmpty() -> smartColors.error
            relay.isPending -> smartColors.primaryAccent
            isOn -> smartColors.onState
            else -> smartColors.primaryAccent
        },
        animationSpec = tween(260),
        label = "accent_glow",
    )

    val infiniteTransition = rememberInfiniteTransition(label = "pending_sweep")
    val pendingAngle by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(1100, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "pending_angle",
    )

    val stateLabel = when {
        relay.isPending -> strings.statePending
        isUnknown -> strings.stateUnknown
        isOn -> strings.stateOn
        else -> strings.stateOff
    }

    val cdText = "${relay.customName} - $stateLabel"

    Box(
        modifier = modifier
            .offset { IntOffset(errorShake.value.roundToInt(), 0) }
            .fillMaxWidth()
            .testTag("relay_card_${relay.channel}")
    ) {
        // Outer Housing Canvas (3D Wall Frame + Inner Recessed Well)
        Canvas(
            modifier = Modifier
                .matchParentSize()
        ) {
            val outerCorner = 24.dp.toPx()
            val housingInset = 3.dp.toPx()

            // Flat modern card body with hairline border
            drawRoundRect(
                color = smartColors.switchHousing,
                size = size,
                cornerRadius = CornerRadius(outerCorner, outerCorner),
            )

            // Soft ambient wash when ON / pending
            if (glowAlpha > 0.02f) {
                drawRoundRect(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            accentGlowColor.copy(alpha = 0.22f * glowAlpha),
                            Color.Transparent,
                        ),
                        center = Offset(size.width / 2f, size.height * 0.55f),
                        radius = size.maxDimension * 0.75f,
                    ),
                    size = size,
                    cornerRadius = CornerRadius(outerCorner, outerCorner),
                )
            }

            drawRoundRect(
                color = if (glowAlpha > 0.02f) accentGlowColor.copy(alpha = 0.45f * glowAlpha + 0.1f)
                else smartColors.glassBorder,
                topLeft = Offset(0.5.dp.toPx(), 0.5.dp.toPx()),
                size = Size(size.width - 1.dp.toPx(), size.height - 1.dp.toPx()),
                cornerRadius = CornerRadius(outerCorner, outerCorner),
                style = Stroke(width = 1.dp.toPx()),
            )
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            // Top Bezel Header: Channel code, sync badge, edit button
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        if (relay.isSynced) {
                            Icon(
                                imageVector = Icons.Rounded.Sync,
                                contentDescription = strings.syncedLabel,
                                tint = smartColors.onState.copy(alpha = 0.8f),
                                modifier = Modifier.size(12.dp),
                            )
                        }
                    }
                    Text(
                        text = relay.customName,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = smartColors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                IconButton(
                    onClick = onEditClick,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .size(36.dp)
                        .testTag("edit_relay_${relay.channel}"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Edit,
                        contentDescription = strings.renameRelayTitle,
                        tint = smartColors.textSecondary,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }

            // Central 3D Recessed Well & Tactile Capacitive Switch Pad
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(84.dp)
                    .minimumInteractiveComponentSize()
                    .testTag("relay_switch_${relay.channel}")
                    .semantics(mergeDescendants = true) {
                        contentDescription = cdText
                        stateDescription = stateLabel
                        role = Role.Switch
                        toggleableState = when {
                            isUnknown -> ToggleableState.Indeterminate
                            isOn -> ToggleableState.On
                            else -> ToggleableState.Off
                        }
                        // Expose the custom-drawn switch as an actionable control to TalkBack
                        // and other accessibility services, not just as descriptive text.
                        onClick(label = strings.toggleRelay) {
                            if (relay.isPending) {
                                false
                            } else {
                                onToggle()
                                true
                            }
                        }
                    }
                    .pointerInput(relay.channel, relay.isPending) {
                        detectTapGestures(
                            onPress = {
                                isPressed = true
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                val released = tryAwaitRelease()
                                isPressed = false
                                if (released && !relay.isPending) {
                                    onToggle()
                                }
                            }
                        )
                    },
                contentAlignment = Alignment.Center,
            ) {
                // Recessed Switch Well + Raised Tactile Touch Pad Canvas
                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .scale(pressScale)
                        .offset(y = padOffsetY)
                ) {
                    val padRadius = 18.dp.toPx()

                    // Flat toggle tile: tinted + outlined when ON, quiet recessed when OFF
                    drawRoundRect(
                        brush = if (isOn || relay.isPending) {
                            Brush.verticalGradient(
                                colors = listOf(
                                    statusColor.copy(alpha = 0.26f),
                                    statusColor.copy(alpha = 0.08f),
                                ),
                            )
                        } else {
                            Brush.verticalGradient(
                                colors = listOf(
                                    smartColors.recessedSwitchSurface,
                                    smartColors.recessedSwitchSurface,
                                ),
                            )
                        },
                        size = size,
                        cornerRadius = CornerRadius(padRadius, padRadius),
                    )
                    if (isOn || relay.isPending) {
                        drawRoundRect(
                            color = statusColor.copy(alpha = 0.6f * glowAlpha.coerceAtLeast(0.4f)),
                            topLeft = Offset(0.75.dp.toPx(), 0.75.dp.toPx()),
                            size = Size(size.width - 1.5.dp.toPx(), size.height - 1.5.dp.toPx()),
                            cornerRadius = CornerRadius(padRadius, padRadius),
                            style = Stroke(width = 1.5.dp.toPx()),
                        )
                    }

                    // Slim status bar at the bottom of the tile
                    val ledWidth = 34.dp.toPx()
                    val ledHeight = 4.dp.toPx()
                    val ledX = (size.width - ledWidth) / 2f
                    val ledY = size.height - 14.dp.toPx()
                    drawRoundRect(
                        color = statusColor,
                        topLeft = Offset(ledX, ledY),
                        size = Size(ledWidth, ledHeight),
                        cornerRadius = CornerRadius(ledHeight / 2f, ledHeight / 2f),
                    )

                    // Pending ring around central icon
                    if (relay.isPending) {
                        val ringRadius = 21.dp.toPx()
                        val center = Offset(size.width / 2f, size.height / 2f - 6.dp.toPx())
                        drawArc(
                            color = smartColors.primaryAccent,
                            startAngle = pendingAngle,
                            sweepAngle = 110f,
                            useCenter = false,
                            topLeft = Offset(center.x - ringRadius, center.y - ringRadius),
                            size = Size(ringRadius * 2f, ringRadius * 2f),
                            style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round),
                        )
                    }
                }

                // Illuminated Equipment Icon + State Badge
                Column(
                    modifier = Modifier
                        .scale(pressScale)
                        .offset(y = padOffsetY - 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Icon(
                        imageVector = RelayIconMapper.iconFor(relay.icon, isOn),
                        contentDescription = null,
                        tint = when {
                            relay.isPending -> smartColors.primaryAccent
                            isOn -> smartColors.onState
                            else -> smartColors.offState
                        },
                        modifier = Modifier.size(32.dp),
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = stateLabel,
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = when {
                            relay.isPending -> smartColors.warning
                            isOn -> smartColors.onState
                            else -> smartColors.textSecondary
                        },
                    )
                }
            }

            // Bottom Footer: Error notice OR Last Update timestamp
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (!relay.lastError.isNullOrEmpty()) {
                    Icon(
                        imageVector = Icons.Rounded.ErrorOutline,
                        contentDescription = null,
                        tint = smartColors.error,
                        modifier = Modifier.size(13.dp),
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = relay.lastError,
                        style = MaterialTheme.typography.bodySmall,
                        color = smartColors.error,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                } else {
                    Text(
                        text = if (relay.isSynced) strings.syncedLabel else strings.notSyncedLabel,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (relay.isSynced) smartColors.primaryAccent else smartColors.textMuted,
                    )
                    Text(
                        text = PersianCalendarUtil.formatTimeOnly(relay.lastUpdatedAt, languageCode),
                        style = MaterialTheme.typography.labelSmall,
                        color = smartColors.textMuted,
                    )
                }
            }
        }
    }
}
