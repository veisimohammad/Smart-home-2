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
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import com.example.ui.components.TonalActionButton
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.material.icons.rounded.Lock

@Composable
fun SettingsScreen(
    authSession: AuthSession,
    preferences: AppPreferencesSnapshot,
    onSaveServerConfig: (ServerConfig, Boolean) -> Unit,
    onLanguageChange: (AppLanguage) -> Unit,
    onThemeChange: (Boolean) -> Unit,
    onNotificationPrefsChange: (NotificationPrefs) -> Unit,
    onActiveRelayCountChange: (Int) -> Unit,
    onChangePassword: suspend (String, String) -> Boolean,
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
    var showPasswordDialog by remember { mutableStateOf(false) }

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
                    onSaveServerConfig(ServerConfig(host = host.trim().ifEmpty { "192.168.1.100" }, port = port.toIntOrNull()?.coerceIn(1, 65535) ?: 8766, path = wsPath.trim().ifEmpty { "/ws" }, useWss = useWss, buildingName = buildingName.trim().ifEmpty { if (strings.isRtl) "ساختمان هوشمند" else "Smart Home Building" }), !authSession.isOfflinePreview)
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
                        Text(if (strings.isRtl) "تعداد کلیدهای فعال" else "Active switch count", style = MaterialTheme.typography.bodyMedium, color = smartColors.textPrimary)
                        Text(if (strings.isRtl) "قابل تنظیم از ۱ تا ۱۶ کلید" else "Configurable from 1 to 16 switches", style = MaterialTheme.typography.bodySmall, color = smartColors.textSecondary)
                    }
                    Box {
                        OutlinedTextField(
                            value = preferences.activeRelayCount.toString(),
                            onValueChange = {},
                            readOnly = true,
                            label = { Text(if (strings.isRtl) "تعداد" else "Count") },
                            singleLine = true,
                            modifier = Modifier.width(112.dp),
                            trailingIcon = {
                                IconButton(onClick = { relayCountMenuExpanded = true }) {
                                    Icon(Icons.Rounded.ArrowDropDown, contentDescription = if (strings.isRtl) "انتخاب تعداد کلید" else "Select switch count")
                                }
                            },
                        )
                        DropdownMenu(
                            expanded = relayCountMenuExpanded,
                            onDismissRequest = { relayCountMenuExpanded = false },
                        ) {
                            (1..16).forEach { count ->
                                DropdownMenuItem(
                                    text = { Text(if (strings.isRtl) "$count کلید" else "$count switches") },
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

        // Account actions: only "change password" and "log out".
        item {
            GlassmorphicCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    TonalActionButton(
                        text = if (strings.isRtl) "تغییر رمز عبور" else "Change password",
                        icon = Icons.Rounded.Lock,
                        accentColor = smartColors.primaryAccent,
                        onClick = { showPasswordDialog = true },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("change_password_button"),
                    )
                    TonalActionButton(
                        text = strings.logoutButton,
                        icon = Icons.Rounded.Logout,
                        accentColor = smartColors.error,
                        onClick = onLogout,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("logout_button"),
                    )
                }
            }
        }
    }

    if (showPasswordDialog) {
        ChangePasswordDialog(
            isFa = strings.isRtl,
            onDismiss = { showPasswordDialog = false },
            onSubmit = onChangePassword,
        )
    }
}

private const val MIN_PASSWORD_LENGTH = 8

/** Same style as the user-management dialog: current password, new password, confirmation. */
@Composable
private fun ChangePasswordDialog(
    isFa: Boolean,
    onDismiss: () -> Unit,
    onSubmit: suspend (String, String) -> Boolean,
) {
    val smartColors = LocalSmartHomeColors.current
    val scope = rememberCoroutineScope()
    var current by remember { mutableStateOf("") }
    var newPassword by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var showPasswords by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(false) }
    var success by remember { mutableStateOf(false) }

    fun validate(): String? = when {
        current.isEmpty() -> if (isFa) "رمز عبور فعلی را وارد کنید." else "Enter your current password."
        newPassword.length < MIN_PASSWORD_LENGTH ->
            if (isFa) "رمز جدید باید حداقل ۸ نویسه باشد." else "The new password must be at least 8 characters."
        newPassword != confirm -> if (isFa) "تکرار رمز جدید مطابقت ندارد." else "The new passwords do not match."
        newPassword == current ->
            if (isFa) "رمز جدید باید با رمز فعلی متفاوت باشد." else "The new password must differ from the current one."
        else -> null
    }

    val visual = if (showPasswords) VisualTransformation.None else PasswordVisualTransformation()
    val keyboard = KeyboardOptions(keyboardType = KeyboardType.Password)

    AlertDialog(
        onDismissRequest = { if (!loading) onDismiss() },
        shape = RoundedCornerShape(28.dp),
        containerColor = smartColors.cardGlassSurface,
        title = {
            Text(
                text = if (isFa) "تغییر رمز عبور" else "Change password",
                color = smartColors.textPrimary,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (success) {
                    Text(
                        text = if (isFa) "رمز عبور تغییر کرد؛ از ورود بعدی رمز جدید لازم است."
                        else "Password changed. Use the new password the next time you sign in.",
                        color = smartColors.onState,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                } else {
                    OutlinedTextField(
                        value = current,
                        onValueChange = { current = it; error = null },
                        label = { Text(if (isFa) "رمز عبور فعلی" else "Current password") },
                        singleLine = true,
                        enabled = !loading,
                        visualTransformation = visual,
                        keyboardOptions = keyboard,
                        modifier = Modifier.fillMaxWidth().testTag("current_password_input"),
                    )
                    OutlinedTextField(
                        value = newPassword,
                        onValueChange = { newPassword = it; error = null },
                        label = { Text(if (isFa) "رمز جدید (حداقل ۸ نویسه)" else "New password (at least 8 characters)") },
                        singleLine = true,
                        enabled = !loading,
                        visualTransformation = visual,
                        keyboardOptions = keyboard,
                        modifier = Modifier.fillMaxWidth().testTag("new_password_input"),
                    )
                    OutlinedTextField(
                        value = confirm,
                        onValueChange = { confirm = it; error = null },
                        label = { Text(if (isFa) "تکرار رمز جدید" else "Confirm new password") },
                        singleLine = true,
                        enabled = !loading,
                        visualTransformation = visual,
                        keyboardOptions = keyboard,
                        modifier = Modifier.fillMaxWidth().testTag("confirm_password_input"),
                    )
                    TextButton(onClick = { showPasswords = !showPasswords }, enabled = !loading) {
                        Text(
                            text = if (showPasswords) (if (isFa) "پنهان کردن رمزها" else "Hide passwords")
                            else (if (isFa) "نمایش رمزها" else "Show passwords"),
                            color = smartColors.primaryAccent,
                        )
                    }
                    error?.let {
                        Text(it, color = smartColors.error, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        },
        confirmButton = {
            if (success) {
                TextButton(onClick = onDismiss) {
                    Text(if (isFa) "بستن" else "Close", color = smartColors.primaryAccent)
                }
            } else {
                TextButton(
                    enabled = !loading,
                    onClick = {
                        val problem = validate()
                        if (problem != null) {
                            error = problem
                        } else {
                            loading = true
                            error = null
                            scope.launch {
                                val ok = onSubmit(current, newPassword)
                                loading = false
                                if (ok) {
                                    success = true
                                } else {
                                    // Keep the typed values so the user can correct the current password.
                                    error = if (isFa) "رمز تغییر نکرد. رمز فعلی و اتصال به سرور را بررسی کنید."
                                    else "Password not changed. Check your current password and the connection."
                                }
                            }
                        }
                    },
                ) {
                    Text(
                        text = if (loading) (if (isFa) "در حال ذخیره…" else "Saving…") else (if (isFa) "ذخیره" else "Save"),
                        color = smartColors.primaryAccent,
                    )
                }
            }
        },
        dismissButton = {
            if (!success) {
                TextButton(onClick = onDismiss, enabled = !loading) {
                    Text(if (isFa) "انصراف" else "Cancel", color = smartColors.textSecondary)
                }
            }
        },
    )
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
