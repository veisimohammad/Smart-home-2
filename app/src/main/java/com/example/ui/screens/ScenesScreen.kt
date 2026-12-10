package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Celebration
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DirectionsWalk
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FlightTakeoff
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.NightsStay
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PowerOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.domain.model.AuthSession
import com.example.domain.model.RelayChannel
import com.example.domain.model.SceneExecutionProgress
import com.example.domain.model.SmartScene
import com.example.ui.components.GlassmorphicCard
import com.example.ui.components.OfflinePreviewBanner
import com.example.ui.components.Physical3DActionButton
import com.example.ui.i18n.LocalAppStrings
import com.example.ui.theme.LocalSmartHomeColors
import java.util.UUID

@Composable
fun ScenesScreen(
    authSession: AuthSession,
    scenes: List<SmartScene>,
    relays: List<RelayChannel>,
    sceneProgress: SceneExecutionProgress?,
    onExecuteScene: (SmartScene) -> Unit,
    onSaveScene: (SmartScene) -> Unit,
    onDeleteScene: (String) -> Unit,
    onClearProgress: () -> Unit,
) {
    val smartColors = LocalSmartHomeColors.current
    val strings = LocalAppStrings.current

    var editingScene by remember { mutableStateOf<SmartScene?>(null) }
    var creatingNew by remember { mutableStateOf(false) }

    Scaffold(
        containerColor = Color.Transparent,
        floatingActionButton = {
            FloatingActionButton(
                onClick = { creatingNew = true },
                containerColor = smartColors.primaryAccent,
                contentColor = smartColors.primaryBg,
                modifier = Modifier.testTag("add_scene_fab"),
            ) {
                Icon(Icons.Rounded.Add, contentDescription = strings.createScene)
            }
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .testTag("scenes_screen"),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (authSession.isOfflinePreview) {
                item { OfflinePreviewBanner() }
            }

            item {
                Text(
                    text = strings.scenesTitle,
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color = smartColors.textPrimary,
                )
            }

            if (sceneProgress != null) {
                item {
                    GlassmorphicCard(accentGlow = smartColors.primaryAccent) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = sceneProgress.sceneName,
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = smartColors.primaryAccent,
                            )
                            if (!sceneProgress.isRunning) {
                                TextButton(onClick = onClearProgress) {
                                    Text(strings.cancel)
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        if (sceneProgress.isRunning) {
                            val ratio = if (sceneProgress.totalCount > 0) {
                                sceneProgress.completedCount.toFloat() / sceneProgress.totalCount
                            } else 0f
                            LinearProgressIndicator(
                                progress = { ratio },
                                color = smartColors.primaryAccent,
                                trackColor = smartColors.switchHousing,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "${strings.sceneRunning} (${sceneProgress.completedCount}/${sceneProgress.totalCount})",
                                style = MaterialTheme.typography.bodySmall,
                                color = smartColors.textSecondary,
                            )
                        } else {
                            Text(
                                text = sceneProgress.statusMessage ?: strings.sceneResultFormat.format(
                                    sceneProgress.succeededChannels.size,
                                    sceneProgress.failedChannels.size,
                                    sceneProgress.totalCount,
                                ),
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (sceneProgress.failedChannels.isEmpty() && sceneProgress.statusMessage == null) {
                                    smartColors.onState
                                } else {
                                    smartColors.error
                                },
                            )
                            if (sceneProgress.failedChannels.isNotEmpty()) {
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = "${strings.sceneFailedChannels}: ${sceneProgress.failedChannels.joinToString(", ") { "RELAY_%02d".format(it) }}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = smartColors.error,
                                )
                            }
                        }
                    }
                }
            }

            items(scenes, key = { it.id }) { scene ->
                val sceneIcon = when (scene.iconKey) {
                    "home" -> Icons.Rounded.Home
                    "away" -> Icons.Rounded.DirectionsWalk
                    "sleep" -> Icons.Rounded.NightsStay
                    "party" -> Icons.Rounded.Celebration
                    "vacation" -> Icons.Rounded.FlightTakeoff
                    "all_off" -> Icons.Rounded.PowerOff
                    else -> Icons.Rounded.AutoAwesome
                }
                val onCount = scene.relayTargets.values.count { it }
                val offCount = scene.relayTargets.values.count { !it }

                GlassmorphicCard(
                    accentGlow = smartColors.primaryAccent,
                    modifier = Modifier.testTag("scene_card_${scene.id}"),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(
                                imageVector = sceneIcon,
                                contentDescription = null,
                                tint = smartColors.primaryAccent,
                                modifier = Modifier.size(28.dp),
                            )
                            Column {
                                Text(
                                    text = scene.name,
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                    color = smartColors.textPrimary,
                                )
                                Text(
                                    text = "${strings.stateOn}: $onCount • ${strings.stateOff}: $offCount",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = smartColors.textSecondary,
                                )
                            }
                        }

                        Row {
                            IconButton(
                                onClick = { editingScene = scene },
                                modifier = Modifier.minimumInteractiveComponentSize(),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Edit,
                                    contentDescription = strings.editScene,
                                    tint = smartColors.textSecondary,
                                )
                            }
                            if (!scene.isBuiltIn) {
                                IconButton(
                                    onClick = { onDeleteScene(scene.id) },
                                    modifier = Modifier.minimumInteractiveComponentSize(),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Delete,
                                        contentDescription = strings.deleteScene,
                                        tint = smartColors.error,
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    Physical3DActionButton(
                        text = strings.executeScene,
                        icon = Icons.Rounded.PlayArrow,
                        accentColor = smartColors.onState,
                        onClick = { onExecuteScene(scene) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("execute_scene_${scene.id}"),
                    )
                }
            }
        }
    }

    if (creatingNew || editingScene != null) {
        SceneEditorDialog(
            initial = editingScene,
            relays = relays,
            onDismiss = {
                creatingNew = false
                editingScene = null
            },
            onSave = { saved ->
                onSaveScene(saved)
                creatingNew = false
                editingScene = null
            },
        )
    }
}

@Composable
private fun SceneEditorDialog(
    initial: SmartScene?,
    relays: List<RelayChannel>,
    onDismiss: () -> Unit,
    onSave: (SmartScene) -> Unit,
) {
    val smartColors = LocalSmartHomeColors.current
    val strings = LocalAppStrings.current
    var name by remember { mutableStateOf(initial?.name ?: "") }
    val targetStates = remember {
        mutableStateMapOf<Int, Boolean?>().apply {
            (1..16).forEach { ch -> this[ch] = initial?.relayTargets?.get(ch) }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) strings.createScene else strings.editScene) },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(strings.sceneNameLabel) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    text = strings.selectRelayTargets,
                    style = MaterialTheme.typography.labelMedium,
                    color = smartColors.textSecondary,
                )
                relays.forEach { relay ->
                    val current = targetStates[relay.channel]
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(smartColors.switchHousing.copy(alpha = 0.6f))
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "${relay.code} • ${relay.customName}",
                            style = MaterialTheme.typography.bodySmall,
                            color = smartColors.textPrimary,
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            StateChoiceChip(
                                label = strings.stateOn,
                                selected = current == true,
                                color = smartColors.onState,
                                onClick = { targetStates[relay.channel] = if (current == true) null else true },
                            )
                            StateChoiceChip(
                                label = strings.stateOff,
                                selected = current == false,
                                color = smartColors.error,
                                onClick = { targetStates[relay.channel] = if (current == false) null else false },
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val mapped = targetStates.entries.mapNotNull { (k, v) -> v?.let { k to it } }.toMap()
                    if (name.isNotBlank() && mapped.isNotEmpty()) {
                        onSave(
                            SmartScene(
                                id = initial?.id ?: "scene_${UUID.randomUUID()}",
                                name = name.trim(),
                                iconKey = initial?.iconKey ?: "custom",
                                relayTargets = mapped,
                                isBuiltIn = initial?.isBuiltIn ?: false,
                            )
                        )
                    }
                }
            ) {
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

@Composable
private fun StateChoiceChip(
    label: String,
    selected: Boolean,
    color: Color,
    onClick: () -> Unit,
) {
    val smartColors = LocalSmartHomeColors.current
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(if (selected) color.copy(alpha = 0.25f) else Color.Transparent)
            .border(1.dp, if (selected) color else smartColors.glassBorder, RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 4.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = if (selected) color else smartColors.textSecondary,
        )
    }
}
