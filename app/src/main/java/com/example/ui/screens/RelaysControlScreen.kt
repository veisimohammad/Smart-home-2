package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Power
import androidx.compose.material.icons.rounded.PowerOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.domain.model.AuthSession
import com.example.domain.model.ConnectionStatus
import com.example.domain.model.RelayChannel
import com.example.domain.model.RelayIconType
import com.example.ui.components.ConnectionStatusPill
import com.example.ui.components.OfflinePreviewBanner
import com.example.ui.components.Physical3DActionButton
import com.example.ui.components.RelayIconMapper
import com.example.ui.components.RelayWallSwitchCard
import com.example.ui.i18n.LocalAppStrings
import com.example.ui.theme.LocalSmartHomeColors

@Composable
fun RelaysControlScreen(
    authSession: AuthSession,
    connectionStatus: ConnectionStatus,
    relays: List<RelayChannel>,
    languageCode: String,
    onToggleRelay: (Int) -> Unit,
    onMasterControl: (Boolean) -> Unit,
    onUpdateRelayMetadata: (Int, String, RelayIconType) -> Unit,
) {
    val smartColors = LocalSmartHomeColors.current
    val strings = LocalAppStrings.current

    var editingRelay by remember { mutableStateOf<RelayChannel?>(null) }
    var pendingMasterAction by remember { mutableStateOf<Boolean?>(null) }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .testTag("relays_screen")
    ) {
        val columns = when {
            maxWidth >= 900.dp -> 4
            maxWidth >= 600.dp -> 3
            else -> 2
        }

        LazyVerticalGrid(
            columns = GridCells.Fixed(columns),
            contentPadding = PaddingValues(14.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            if (authSession.isOfflinePreview) {
                item(span = { GridItemSpan(columns) }) {
                    OfflinePreviewBanner()
                }
            }

            // Header & Master Controls
            item(span = { GridItemSpan(columns) }) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = strings.relaysTitle,
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                            color = smartColors.textPrimary,
                        )
                        ConnectionStatusPill(status = connectionStatus)
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Physical3DActionButton(
                            text = strings.turnAllOn,
                            icon = Icons.Rounded.Power,
                            accentColor = smartColors.onState,
                            onClick = { pendingMasterAction = true },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("master_turn_all_on"),
                        )
                        Physical3DActionButton(
                            text = strings.turnAllOff,
                            icon = Icons.Rounded.PowerOff,
                            accentColor = smartColors.error,
                            onClick = { pendingMasterAction = false },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("master_turn_all_off"),
                        )
                    }
                }
            }

            // 16 Physical 3D Touch Switches
            items(
                items = relays,
                key = { it.channel },
            ) { relay ->
                RelayWallSwitchCard(
                    relay = relay,
                    languageCode = languageCode,
                    onToggle = { onToggleRelay(relay.channel) },
                    onEditClick = { editingRelay = relay },
                )
            }
        }
    }

    editingRelay?.let { target ->
        EditRelayDialog(
            relay = target,
            onDismiss = { editingRelay = null },
            onSave = { name, icon ->
                onUpdateRelayMetadata(target.channel, name, icon)
                editingRelay = null
            },
        )
    }

    pendingMasterAction?.let { turnOn ->
        AlertDialog(
            onDismissRequest = { pendingMasterAction = null },
            title = { Text(strings.confirmMasterActionTitle) },
            text = {
                Text(if (turnOn) strings.confirmMasterOnMsg else strings.confirmMasterOffMsg)
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onMasterControl(turnOn)
                        pendingMasterAction = null
                    }
                ) {
                    Text(strings.confirm)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingMasterAction = null }) {
                    Text(strings.cancel)
                }
            },
        )
    }
}

@Composable
private fun EditRelayDialog(
    relay: RelayChannel,
    onDismiss: () -> Unit,
    onSave: (String, RelayIconType) -> Unit,
) {
    val smartColors = LocalSmartHomeColors.current
    val strings = LocalAppStrings.current
    var name by remember { mutableStateOf(relay.customName) }
    var selectedIcon by remember { mutableStateOf(relay.icon) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("${strings.renameRelayTitle} (${relay.code})") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(strings.relayNameLabel) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    text = strings.selectIconLabel,
                    style = MaterialTheme.typography.labelMedium,
                    color = smartColors.textSecondary,
                )
                // 4x3 Icon Picker Grid
                val iconRows = RelayIconType.entries.chunked(4)
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    iconRows.forEach { rowIcons ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            rowIcons.forEach { iconType ->
                                val isSelected = selectedIcon == iconType
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(
                                            if (isSelected) smartColors.primaryAccent.copy(alpha = 0.2f)
                                            else smartColors.switchHousing
                                        )
                                        .border(
                                            width = if (isSelected) 1.5.dp else 1.dp,
                                            color = if (isSelected) smartColors.primaryAccent else smartColors.glassBorder,
                                            shape = RoundedCornerShape(12.dp),
                                        )
                                        .clickable { selectedIcon = iconType },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = RelayIconMapper.iconFor(iconType, isSelected),
                                        contentDescription = iconType.key,
                                        tint = if (isSelected) smartColors.primaryAccent else smartColors.textSecondary,
                                        modifier = Modifier.size(22.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(name, selectedIcon) }) {
                Text(strings.save)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(strings.cancel)
            }
        },
    )
}
