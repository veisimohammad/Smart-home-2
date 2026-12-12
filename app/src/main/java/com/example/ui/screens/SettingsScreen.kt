package com.example.ui.screens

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Logout
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.data.local.prefs.AppPreferencesSnapshot
import com.example.domain.model.AppLanguage
import com.example.domain.model.AuthSession
import com.example.domain.model.NotificationPrefs
import com.example.domain.model.ServerConfig
import com.example.ui.components.GlassmorphicCard
import com.example.ui.components.Physical3DActionButton
import com.example.ui.i18n.LocalAppStrings
import com.example.ui.theme.LocalSmartHomeColors

@Composable
fun SettingsScreen(
    authSession: AuthSession,
    preferences: AppPreferencesSnapshot,
    onSaveServerConfig: (ServerConfig, Boolean) -> Unit,
    onLanguageChange: (AppLanguage) -> Unit,
    onThemeChange: (Boolean) -> Unit,
    onNotificationPrefsChange: (NotificationPrefs) -> Unit,
    onActiveRelayCountChange: (Int) -> Unit,
    onChangePassword: (String, String) -> Unit,
    onLogout: () -> Unit,
) {
    val smartColors = LocalSmartHomeColors.current
    val strings = LocalAppStrings.current

    var relayCountMenuExpanded by remember { mutableStateOf(false) }
    var host by remember(preferences.serverConfig.host) { mutableStateOf(preferences.serverConfig.host) }
    var port by remember(preferences.serverConfig.port) { mutableStateOf(preferences.serverConfig.port.toString()) }
    var wsPath by remember(preferences.serverConfig.path) { mutableStateOf(preferences.serverConfig.path) }
    var useWss by remember(preferences.serverConfig.useWss) { mutableStateOf(preferences.serverConfig.useWss) }
    var buildingName by remember(preferences.serverConfig.buildingName) { mutableStateOf(preferences.serverConfig.buildingName) }
    var savedBanner by remember { mutableStateOf(false) }
    var currentPassword by remember { mutableStateOf("") }
    var newPassword by remember { mutableStateOf("") }
    var confirmNewPassword by remember { mutableStateOf("") }
    var passwordValidation by remember { mutableStateOf<String?>(null) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("settings_screen"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Text(
                text = strings.settingsTitle,
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                color = smartColors.textPrimary,
            )
        }

        // Server connection settings remain in Settings, not on the Login screen.
        if (authSession.role.key == "admin") item {
            GlassmorphicCard(accentGlow = smartColors.primaryAccent) {
                Text(text = strings.serverConfigSection, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = smartColors.primaryAccent)
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedTextField(value = buildingName, onValueChange = { buildingName = it }, label = { Text(strings.buildingNameLabel) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(value = host, onValueChange = { host = it }, label = { Text(strings.serverIpLabel) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Spacer(modifier = Modifier.height(8.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = port, onValueChange = { port = it.filter { ch -> ch.isDigit() } }, label = { Text(strings.serverPortLabel) }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.weight(1f))
                    OutlinedTextField(value = wsPath, onValueChange = { wsPath = it }, label = { Text(strings.wsPathLabel) }, singleLine = true, modifier = Modifier.weight(1f))
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text(strings.useWssLabel, style = MaterialTheme.typography.bodyMedium, color = smartColors.textPrimary)
                    Switch(checked = useWss, onCheckedChange = { useWss = it })
                }
                if (savedBanner) { Spacer(modifier = Modifier.height(6.dp)); Text(strings.settingsSaved, style = MaterialTheme.typography.bodySmall, color = smartColors.onState) }
                Spacer(modifier = Modifier.height(10.dp))
                Physical3DActionButton(text = strings.reconnectServer, icon = Icons.Rounded.Save, accentColor = smartColors.primaryAccent, onClick = {
                    onSaveServerConfig(ServerConfig(host = host.trim().ifEmpty { "192.168.1.100" }, port = port.toIntOrNull()?.coerceIn(1, 65535) ?: 8766, path = wsPath.trim().ifEmpty { "/ws" }, useWss = useWss, buildingName = buildingName.trim().ifEmpty { "ساختمان هوشمند رایان و رایمون" }), !authSession.isOfflinePreview)
                    savedBanner = true
                }, modifier = Modifier.fillMaxWidth())
            }
        }
        // Active relay count is independently configurable.
        if (authSession.role.key == "admin") item {
            GlassmorphicCard(accentGlow = smartColors.primaryAccent) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("تعداد کلیدهای فعال", style = MaterialTheme.typography.bodyMedium, color = smartColors.textPrimary)
                        Text("قابل تنظیم از ۱ تا ۱۶ کلید", style = MaterialTheme.typography.bodySmall, color = smartColors.textSecondary)
                    }
                    Box {
                        OutlinedTextField(
                            value = preferences.activeRelayCount.toString(),
                            onValueChange = {},
                            readOnly = true,
                            label = { Text("تعداد") },
                            singleLine = true,
                            modifier = Modifier.width(112.dp),
                            trailingIcon = {
                                IconButton(onClick = { relayCountMenuExpanded = true }) {
                                    Icon(Icons.Rounded.ArrowDropDown, contentDescription = "انتخاب تعداد کلید")
                                }
                            },
                        )
                        DropdownMenu(
                            expanded = relayCountMenuExpanded,
                            onDismissRequest = { relayCountMenuExpanded = false },
                        ) {
                            (1..16).forEach { count ->
                                DropdownMenuItem(
                                    text = { Text("$count کلید") },
                                    onClick = {
                                        relayCountMenuExpanded = false
                                        onActiveRelayCountChange(count)
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }

        // Appearance & Language
        item {
            GlassmorphicCard {
                Text(
                    text = strings.appearanceSection,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = smartColors.textPrimary,
                )
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(strings.languageLabel, style = MaterialTheme.typography.bodyMedium, color = smartColors.textPrimary)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = preferences.language == AppLanguage.PERSIAN,
                            onClick = { onLanguageChange(AppLanguage.PERSIAN) },
                            label = { Text(strings.persianOption) },
                        )
                        FilterChip(
                            selected = preferences.language == AppLanguage.ENGLISH,
                            onClick = { onLanguageChange(AppLanguage.ENGLISH) },
                            label = { Text(strings.englishOption) },
                        )
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(strings.darkThemeLabel, style = MaterialTheme.typography.bodyMedium, color = smartColors.textPrimary)
                    Switch(checked = preferences.darkTheme, onCheckedChange = onThemeChange)
                }
            }
        }

        // Notification Preferences
        item {
            val np = preferences.notificationPrefs
            GlassmorphicCard {
                Text(
                    text = strings.notificationsSection,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = smartColors.textPrimary,
                )
                Spacer(modifier = Modifier.height(8.dp))
                PrefSwitchRow(strings.notifRelays, np.relayChanges) {
                    onNotificationPrefsChange(np.copy(relayChanges = it))
                }
                PrefSwitchRow(strings.notifSecurity, np.securityEvents) {
                    onNotificationPrefsChange(np.copy(securityEvents = it))
                }
                PrefSwitchRow(strings.notifSensors, np.sensorAlerts) {
                    onNotificationPrefsChange(np.copy(sensorAlerts = it))
                }
                PrefSwitchRow(strings.notifConnection, np.connectionChanges) {
                    onNotificationPrefsChange(np.copy(connectionChanges = it))
                }
                PrefSwitchRow(strings.notifFailedCmds, np.failedCommands) {
                    onNotificationPrefsChange(np.copy(failedCommands = it))
                }
            }
        }

        // Self-service password change.
        item {
            GlassmorphicCard(accentGlow = smartColors.primaryAccent) {
                Text(
                    text = if (strings.isRtl) "تغییر رمز عبور" else "Change password",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = smartColors.primaryAccent,
                )
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(
                    value = currentPassword,
                    onValueChange = { currentPassword = it; passwordValidation = null },
                    label = { Text(if (strings.isRtl) "رمز فعلی" else "Current password") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = newPassword,
                    onValueChange = { newPassword = it; passwordValidation = null },
                    label = { Text(if (strings.isRtl) "رمز جدید (حداقل ۸ نویسه)" else "New password (at least 8 characters)") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = confirmNewPassword,
                    onValueChange = { confirmNewPassword = it; passwordValidation = null },
                    label = { Text(if (strings.isRtl) "تکرار رمز جدید" else "Confirm new password") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth(),
                )
                passwordValidation?.let {
                    Text(it, color = smartColors.error, style = MaterialTheme.typography.bodySmall)
                }
                Spacer(modifier = Modifier.height(8.dp))
                Physical3DActionButton(
                    text = if (strings.isRtl) "ذخیره رمز جدید" else "Save new password",
                    icon = Icons.Rounded.Save,
                    accentColor = smartColors.primaryAccent,
                    onClick = {
                        when {
                            currentPassword.isBlank() -> passwordValidation = if (strings.isRtl) "رمز فعلی را وارد کنید." else "Enter your current password."
                            newPassword.length < 8 -> passwordValidation = if (strings.isRtl) "رمز جدید باید حداقل ۸ نویسه باشد." else "New password must be at least 8 characters."
                            newPassword != confirmNewPassword -> passwordValidation = if (strings.isRtl) "تکرار رمز جدید مطابقت ندارد." else "New passwords do not match."
                            else -> {
                                onChangePassword(currentPassword, newPassword)
                                currentPassword = ""
                                newPassword = ""
                                confirmNewPassword = ""
                                passwordValidation = null
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        // Account & Version + Logout
        item {
            GlassmorphicCard {
                Text(
                    text = strings.accountSection,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = smartColors.textPrimary,
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "${authSession.displayName} (@${authSession.username}) • ${authSession.role.key}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = smartColors.textSecondary,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "${strings.appVersionLabel}: ${BuildConfig.VERSION_NAME}",
                    style = MaterialTheme.typography.bodySmall,
                    color = smartColors.textMuted,
                )
                Spacer(modifier = Modifier.height(12.dp))
                Physical3DActionButton(
                    text = strings.logoutButton,
                    icon = Icons.Rounded.Logout,
                    accentColor = smartColors.error,
                    onClick = onLogout,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("logout_button"),
                )
            }
        }
    }
}

@Composable
private fun PrefSwitchRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    val smartColors = LocalSmartHomeColors.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = smartColors.textPrimary)
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
