package com.example.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Login
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.domain.model.AuthSession
import com.example.domain.model.ConnectionStatus
import com.example.domain.model.ServerConfig
import com.example.ui.components.ConnectionStatusPill
import com.example.ui.components.GlassmorphicCard
import com.example.ui.components.Physical3DActionButton
import com.example.ui.i18n.LocalAppStrings
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.LocalSmartHomeColors

@Composable
fun LoginScreen(
    authSession: AuthSession,
    connectionStatus: ConnectionStatus,
    serverConfig: ServerConfig,
    lastUsername: String,
    onLogin: (String, String) -> Unit,
    onEnterOfflinePreview: (String) -> Unit,
    onSaveServerConfig: (ServerConfig) -> Unit,
) {
    val smartColors = LocalSmartHomeColors.current
    val strings = LocalAppStrings.current

    var username by rememberSaveable(lastUsername) { mutableStateOf(lastUsername) }
    var password by rememberSaveable { mutableStateOf("") }
    var passwordVisible by rememberSaveable { mutableStateOf(false) }
    var showServerDialog by remember { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        smartColors.primaryBg,
                        smartColors.secondaryBg,
                        smartColors.primaryBg,
                    )
                )
            )
            .statusBarsPadding()
            .imePadding(),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 460.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            // Top bar with Server Status Pill and Server Config Button
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ConnectionStatusPill(status = connectionStatus)

                TextButton(
                    onClick = { showServerDialog = true },
                    modifier = Modifier.testTag("login_server_settings_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Dns,
                        contentDescription = strings.serverSettingsButton,
                        tint = smartColors.primaryAccent,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.size(6.dp))
                    Text(
                        text = "${serverConfig.host}:${serverConfig.port}",
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
                        color = smartColors.primaryAccent,
                    )
                }
            }

            // 3D Hardware Logo Emblem
            Box(
                modifier = Modifier
                    .size(112.dp)
                    .clip(RoundedCornerShape(28.dp))
                    .border(
                        width = 1.5.dp,
                        brush = Brush.linearGradient(
                            colors = listOf(
                                smartColors.primaryAccent.copy(alpha = 0.65f),
                                smartColors.specularHighlight,
                                smartColors.onState.copy(alpha = 0.45f),
                            )
                        ),
                        shape = RoundedCornerShape(28.dp),
                    ),
            ) {
                Image(
                    painter = painterResource(id = R.drawable.img_smart_home_emblem_1796889602554),
                    contentDescription = stringResource(R.string.cd_app_logo),
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }

            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = strings.appName,
                    style = MaterialTheme.typography.headlineLarge.copy(
                        fontFamily = JetBrainsMonoFamily,
                        fontWeight = FontWeight.Bold,
                    ),
                    color = smartColors.primaryAccent,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = strings.loginWelcome,
                    style = MaterialTheme.typography.titleLarge,
                    color = smartColors.textPrimary,
                    textAlign = TextAlign.Center,
                )
                Text(
                    text = strings.loginSubtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = smartColors.textSecondary,
                    textAlign = TextAlign.Center,
                )
            }

            // 3D Login Form Panel
            GlassmorphicCard(
                cornerRadius = 26.dp,
                accentGlow = smartColors.primaryAccent,
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    val fieldColors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = smartColors.primaryAccent,
                        unfocusedBorderColor = smartColors.glassBorder,
                        focusedLabelColor = smartColors.primaryAccent,
                        unfocusedLabelColor = smartColors.textSecondary,
                        cursorColor = smartColors.primaryAccent,
                        focusedTextColor = smartColors.textPrimary,
                        unfocusedTextColor = smartColors.textPrimary,
                    )

                    // Username BEFORE Password
                    OutlinedTextField(
                        value = username,
                        onValueChange = { username = it },
                        label = { Text(strings.usernameLabel) },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.Person,
                                contentDescription = null,
                                tint = smartColors.primaryAccent,
                            )
                        },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Text,
                            imeAction = ImeAction.Next,
                        ),
                        colors = fieldColors,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("username_input"),
                    )

                    // Password Field with Visibility Toggle
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        label = { Text(strings.passwordLabel) },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.Lock,
                                contentDescription = null,
                                tint = smartColors.primaryAccent,
                            )
                        },
                        trailingIcon = {
                            IconButton(
                                onClick = { passwordVisible = !passwordVisible },
                                modifier = Modifier.testTag("password_visibility_button"),
                            ) {
                                Icon(
                                    imageVector = if (passwordVisible) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                    contentDescription = strings.passwordLabel,
                                    tint = smartColors.textSecondary,
                                )
                            }
                        },
                        singleLine = true,
                        visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Password,
                            imeAction = ImeAction.Done,
                        ),
                        keyboardActions = KeyboardActions(
                            onDone = { onLogin(username, password) }
                        ),
                        colors = fieldColors,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("password_input"),
                    )

                    if (!authSession.errorMessage.isNullOrBlank()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(smartColors.error.copy(alpha = 0.14f))
                                .border(1.dp, smartColors.error.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                                .padding(horizontal = 12.dp, vertical = 10.dp)
                                .testTag("login_error_box"),
                        ) {
                            Text(
                                text = authSession.errorMessage,
                                style = MaterialTheme.typography.bodyMedium,
                                color = smartColors.error,
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(4.dp))

                    Physical3DActionButton(
                        text = strings.loginButton,
                        icon = Icons.Rounded.Login,
                        accentColor = smartColors.primaryAccent,
                        isLoading = authSession.isAuthenticating,
                        onClick = { onLogin(username, password) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("login_button"),
                    )
                }
            }

            // Explicit Offline UI Preview entry (never spoofs server confirmation)
            TextButton(
                onClick = { onEnterOfflinePreview(username) },
                modifier = Modifier.testTag("offline_preview_button"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.WifiOff,
                    contentDescription = null,
                    tint = smartColors.textSecondary,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.size(6.dp))
                Text(
                    text = strings.offlinePreviewButton,
                    style = MaterialTheme.typography.bodySmall,
                    color = smartColors.textSecondary,
                )
            }
        }
    }

    if (showServerDialog) {
        ServerEndpointDialog(
            initialConfig = serverConfig,
            onDismiss = { showServerDialog = false },
            onSave = { updated ->
                onSaveServerConfig(updated)
                showServerDialog = false
            },
        )
    }
}

@Composable
fun ServerEndpointDialog(
    initialConfig: ServerConfig,
    onDismiss: () -> Unit,
    onSave: (ServerConfig) -> Unit,
) {
    val strings = LocalAppStrings.current
    var host by remember { mutableStateOf(initialConfig.host) }
    var port by remember { mutableStateOf(initialConfig.port.toString()) }
    var path by remember { mutableStateOf(initialConfig.path) }
    var useWss by remember { mutableStateOf(initialConfig.useWss) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(strings.serverSettingsButton) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = host,
                    onValueChange = { host = it },
                    label = { Text(strings.serverIpLabel) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = port,
                    onValueChange = { port = it.filter { ch -> ch.isDigit() } },
                    label = { Text(strings.serverPortLabel) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = path,
                    onValueChange = { path = it },
                    label = { Text(strings.wsPathLabel) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(strings.useWssLabel, style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = useWss, onCheckedChange = { useWss = it })
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val parsedPort = port.toIntOrNull()?.coerceIn(1, 65535) ?: 8765
                    onSave(
                        initialConfig.copy(
                            host = host.trim().ifEmpty { "192.168.1.100" },
                            port = parsedPort,
                            path = path.trim().ifEmpty { "/ws" },
                            useWss = useWss,
                        )
                    )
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
