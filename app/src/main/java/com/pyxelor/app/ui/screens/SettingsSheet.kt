package com.pyxelor.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import com.pyxelor.app.core.nativebridge.GitNativeBridge
import com.pyxelor.app.core.security.BiometricGate
import com.pyxelor.app.core.security.SavedAccount
import com.pyxelor.app.core.security.TokenVault
import com.pyxelor.app.ui.i18n.AppLanguage
import com.pyxelor.app.ui.i18n.AppThemeMode
import com.pyxelor.app.ui.i18n.LocalAppStrings
import com.pyxelor.app.ui.theme.LocalPyxelorColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsSheet(
    accounts: List<SavedAccount>,
    vault: TokenVault,
    currentLanguage: AppLanguage,
    currentThemeMode: AppThemeMode,
    onLanguageChange: (AppLanguage) -> Unit,
    onThemeModeChange: (AppThemeMode) -> Unit,
    onAddAccount: () -> Unit,
    onRemoveAccount: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val colors = LocalPyxelorColors.current
    val strings = LocalAppStrings.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var biometricEnabled by remember { mutableStateOf(vault.isBiometricLockEnabled()) }
    var mirrorDefault by remember { mutableStateOf(vault.isMirrorDefault()) }
    var cacheSizeKb by remember {
        mutableLongStateOf(
            (context.cacheDir.walkTopDown().filter { it.isFile }.sumOf { it.length() }) / 1024L
        )
    }
    val engineVersion = remember { GitNativeBridge.safeEngineVersion() }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = colors.surface,
        contentColor = colors.textPrimary
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(strings.settingsTitle, style = MaterialTheme.typography.headlineSmall, color = colors.textPrimary)

            // Language & Theme selector
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(colors.elevated, RoundedCornerShape(14.dp))
                    .border(1.dp, colors.border, RoundedCornerShape(14.dp))
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(strings.languageLabel, style = MaterialTheme.typography.titleMedium, color = colors.textPrimary)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AppLanguage.entries.forEach { lang ->
                        FilterChip(
                            selected = currentLanguage == lang,
                            onClick = { onLanguageChange(lang) },
                            label = { Text(lang.displayName) }
                        )
                    }
                }

                HorizontalDivider(color = colors.border)

                Text(strings.themeLabel, style = MaterialTheme.typography.titleMedium, color = colors.textPrimary)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val modes = listOf(
                        AppThemeMode.SYSTEM to strings.themeSystem,
                        AppThemeMode.DARK to strings.themeDark,
                        AppThemeMode.LIGHT to strings.themeLight
                    )
                    modes.forEach { (mode, label) ->
                        FilterChip(
                            selected = currentThemeMode == mode,
                            onClick = { onThemeModeChange(mode) },
                            label = { Text(label) }
                        )
                    }
                }
            }

            // Accounts section
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(colors.elevated, RoundedCornerShape(14.dp))
                    .border(1.dp, colors.border, RoundedCornerShape(14.dp))
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(strings.connectedAccounts, style = MaterialTheme.typography.titleMedium, color = colors.textPrimary)
                    TextButton(onClick = onAddAccount) {
                        Text(strings.addToken, color = colors.accent)
                    }
                }
                accounts.forEach { acc ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text("@${acc.username}", color = colors.textPrimary)
                            Text(
                                text = if (acc.hasPushAccess) strings.readPushEnabled else strings.readOnlyToken,
                                style = MaterialTheme.typography.labelMedium,
                                color = if (acc.hasPushAccess) colors.diffAdded else colors.diffModified
                            )
                        }
                        TextButton(onClick = { onRemoveAccount(acc.username) }) {
                            Text(strings.remove, color = colors.diffRemoved)
                        }
                    }
                }
            }

            // Security Toggles
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(colors.elevated, RoundedCornerShape(14.dp))
                    .border(1.dp, colors.border, RoundedCornerShape(14.dp))
                    .padding(14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(strings.biometricGuard, style = MaterialTheme.typography.titleMedium, color = colors.textPrimary)
                    Text(strings.biometricGuardSub, style = MaterialTheme.typography.labelMedium, color = colors.textSecondary)
                }
                Switch(
                    checked = biometricEnabled,
                    onCheckedChange = { checked ->
                        val activity = context as? FragmentActivity
                        if (activity != null && BiometricGate.canAuthenticate(activity)) {
                            BiometricGate.authenticate(
                                activity = activity,
                                title = strings.biometricPromptTitle,
                                subtitle = strings.biometricPromptSub,
                                onSuccess = {
                                    biometricEnabled = checked
                                    vault.setBiometricLockEnabled(checked)
                                },
                                onError = {}
                            )
                        } else {
                            biometricEnabled = checked
                            vault.setBiometricLockEnabled(checked)
                        }
                    }
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(colors.elevated, RoundedCornerShape(14.dp))
                    .border(1.dp, colors.border, RoundedCornerShape(14.dp))
                    .padding(14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(strings.defaultMirrorMode, style = MaterialTheme.typography.titleMedium, color = colors.textPrimary)
                    Text(strings.defaultMirrorSub, style = MaterialTheme.typography.labelMedium, color = colors.textSecondary)
                }
                Switch(
                    checked = mirrorDefault,
                    onCheckedChange = {
                        mirrorDefault = it
                        vault.setMirrorDefault(it)
                    }
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(engineVersion, style = MaterialTheme.typography.labelMedium, color = colors.textSecondary, modifier = Modifier.weight(1f))
                TextButton(onClick = {
                    context.cacheDir.listFiles()?.forEach { it.deleteRecursively() }
                    cacheSizeKb = 0L
                }) {
                    Text(strings.clearCache(cacheSizeKb), color = colors.accent)
                }
            }
        }
    }
}
