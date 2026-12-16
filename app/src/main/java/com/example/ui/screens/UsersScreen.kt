package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.domain.model.AuthSession
import com.example.domain.model.UserAccount
import com.example.domain.model.UserRole
import com.example.ui.components.GlassmorphicCard
import com.example.ui.i18n.LocalAppStrings
import com.example.ui.theme.LocalSmartHomeColors

@Composable
fun UsersScreen(
    authSession: AuthSession,
    users: List<UserAccount>,
    onRefreshUsers: () -> Unit,
    onCreateUser: (String, String, UserRole, String) -> Unit,
    onUpdateUser: (String, String, UserRole, Boolean, String) -> Unit,
    onDeleteUser: (String) -> Unit,
) {
    val smartColors = LocalSmartHomeColors.current
    val strings = LocalAppStrings.current
    val isAdmin = !authSession.isOfflinePreview && (authSession.role == UserRole.ADMIN || authSession.canManageUsers)

    var showCreateDialog by remember { mutableStateOf(false) }
    var editingUser by remember { mutableStateOf<UserAccount?>(null) }

    LaunchedEffect(Unit) {
        if (!authSession.isOfflinePreview && isAdmin) {
            onRefreshUsers()
        }
    }

    Scaffold(
        containerColor = Color.Transparent,
        floatingActionButton = {
            if (isAdmin) {
                FloatingActionButton(
                    onClick = { showCreateDialog = true },
                    containerColor = smartColors.primaryAccent,
                    contentColor = smartColors.primaryBg,
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = strings.addUser)
                }
            }
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .testTag("users_screen"),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (!isAdmin) {
                item {
                    GlassmorphicCard(accentGlow = smartColors.warning) {
                        Text(
                            text = strings.adminRequiredNotice,
                            style = MaterialTheme.typography.bodyMedium,
                            color = smartColors.warning,
                        )
                    }
                }
            }

            if (users.isEmpty()) {
                item {
                    GlassmorphicCard {
                        Text(
                            text = if (authSession.isOfflinePreview) strings.offlinePreviewBanner else strings.adminRequiredNotice,
                            style = MaterialTheme.typography.bodyMedium,
                            color = smartColors.textSecondary,
                        )
                    }
                }
            } else {
                items(users, key = { it.id }) { user ->
                    val roleLabel = when (user.role) {
                        UserRole.ADMIN -> strings.roleAdmin
                        UserRole.USER -> strings.roleUser
                        UserRole.GUEST -> strings.roleGuest
                    }
                    GlassmorphicCard {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Person,
                                    contentDescription = null,
                                    tint = if (user.isActive) smartColors.primaryAccent else smartColors.offState,
                                )
                                Column {
                                    Text(
                                        text = user.displayName,
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                        color = smartColors.textPrimary,
                                    )
                                    Text(
                                        text = "@${user.username} • $roleLabel",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = smartColors.textSecondary,
                                    )
                                }
                            }
                            if (isAdmin) {
                                Row {
                                    IconButton(
                                        onClick = { editingUser = user },
                                        modifier = Modifier.minimumInteractiveComponentSize(),
                                    ) {
                                        Icon(Icons.Rounded.Edit, contentDescription = strings.editUser, tint = smartColors.textSecondary)
                                    }
                                    if (user.username != "admin") {
                                        IconButton(
                                            onClick = { onDeleteUser(user.id) },
                                            modifier = Modifier.minimumInteractiveComponentSize(),
                                        ) {
                                            Icon(Icons.Rounded.Delete, contentDescription = strings.deleteUser, tint = smartColors.error)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreateDialog) {
        UserFormDialog(
            initial = null,
            onDismiss = { showCreateDialog = false },
            onConfirm = { uname, dname, role, pass, _ ->
                onCreateUser(uname, dname, role, pass)
                showCreateDialog = false
            },
        )
    }

    editingUser?.let { target ->
        UserFormDialog(
            initial = target,
            isSelf = target.username == authSession.username,
            onDismiss = { editingUser = null },
            onConfirm = { _, dname, role, pass, active ->
                onUpdateUser(target.id, dname, role, active, pass)
                editingUser = null
            },
        )
    }
}

@Composable
private fun UserFormDialog(
    initial: UserAccount?,
    isSelf: Boolean = false,
    onDismiss: () -> Unit,
    onConfirm: (String, String, UserRole, String, Boolean) -> Unit,
) {
    val strings = LocalAppStrings.current
    var username by remember { mutableStateOf(initial?.username ?: "") }
    var displayName by remember { mutableStateOf(initial?.displayName ?: "") }
    var password by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }
    var formError by remember { mutableStateOf<String?>(null) }
    val isFa = strings.isRtl
    // The server refuses password resets for your own account here: it needs your current password (Settings).
    val passwordEditable = initial == null || !isSelf
    var role by remember { mutableStateOf(initial?.role ?: UserRole.USER) }
    var isActive by remember { mutableStateOf(initial?.isActive ?: true) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) strings.addUser else strings.editUser) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (initial == null) {
                    OutlinedTextField(
                        value = username,
                        onValueChange = { username = it },
                        label = { Text(strings.usernameLabel) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                OutlinedTextField(
                    value = displayName,
                    onValueChange = { displayName = it },
                    label = { Text(strings.displayNameLabel) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (passwordEditable) {
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it; formError = null },
                        label = { Text(if (initial == null) strings.passwordLabel else if (isFa) "رمز جدید (اختیاری)" else "New password (optional)") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = confirmPassword,
                        onValueChange = { confirmPassword = it; formError = null },
                        label = { Text(if (isFa) "تکرار رمز عبور" else "Confirm password") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                if (initial != null) {
                    Text(
                        text = if (!passwordEditable) {
                            if (isFa) "رمز خودتان را از «تنظیمات › تغییر رمز عبور» و با وارد کردن رمز فعلی عوض کنید."
                            else "Change your own password in Settings › Change password using your current password."
                        } else {
                            if (isFa) "رمز فعلی کاربر قابل مشاهده نیست. برای حفظ آن این فیلدها را خالی بگذارید."
                            else "The current password cannot be viewed. Leave these empty to keep it."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = LocalSmartHomeColors.current.textSecondary,
                    )
                }
                formError?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = LocalSmartHomeColors.current.error)
                }
                Text(strings.roleLabel, style = MaterialTheme.typography.labelMedium)
                UserRole.entries.forEach { itemRole ->
                    val label = when (itemRole) {
                        UserRole.ADMIN -> strings.roleAdmin
                        UserRole.USER -> strings.roleUser
                        UserRole.GUEST -> strings.roleGuest
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = role == itemRole, onClick = { role = itemRole })
                        Text(label, style = MaterialTheme.typography.bodyMedium)
                    }
                }
                if (initial != null) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(strings.activeUserLabel)
                        Switch(checked = isActive, onCheckedChange = { isActive = it })
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val passwordRequired = passwordEditable && (initial == null || password.isNotEmpty())
                    val problem: String? = when {
                        initial == null && username.isBlank() -> if (isFa) "نام کاربری را وارد کنید." else "Enter a username."
                        initial != null && displayName.isBlank() -> if (isFa) "نام نمایشی را وارد کنید." else "Enter a display name."
                        passwordRequired && password.length < 8 -> if (isFa) "رمز عبور باید حداقل ۸ نویسه باشد." else "The password must be at least 8 characters."
                        passwordRequired && password != confirmPassword -> if (isFa) "تکرار رمز عبور یکسان نیست." else "The passwords do not match."
                        else -> null
                    }
                    if (problem != null) {
                        formError = problem
                    } else {
                        onConfirm(username, displayName.ifBlank { username }, role, if (passwordEditable) password else "", isActive)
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
