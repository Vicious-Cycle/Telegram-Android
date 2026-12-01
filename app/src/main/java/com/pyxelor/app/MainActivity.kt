package com.pyxelor.app

import android.app.Activity
import android.content.Intent
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import com.pyxelor.app.core.git.GitHubSyncEngine
import com.pyxelor.app.core.mcp.McpLocalServer
import com.pyxelor.app.core.mcp.McpToolEngine
import com.pyxelor.app.ui.screens.AiAgentScreen
import com.pyxelor.app.core.network.GitHubApiClient
import com.pyxelor.app.core.security.TokenVault
import com.pyxelor.app.core.storage.RepoStore
import com.pyxelor.app.core.storage.SavedRepo
import com.pyxelor.app.ui.i18n.AppLanguage
import com.pyxelor.app.ui.i18n.AppThemeMode
import com.pyxelor.app.ui.i18n.LocalAppStrings
import com.pyxelor.app.ui.icons.PyxelorIcons
import com.pyxelor.app.ui.screens.RepoDetailScreen
import com.pyxelor.app.ui.screens.SettingsSheet
import com.pyxelor.app.ui.screens.ZipToRepoSheet
import com.pyxelor.app.ui.theme.LocalPyxelorColors
import com.pyxelor.app.ui.theme.PyxelorTheme
import kotlinx.coroutines.launch

private enum class RepoFilter {
    ALL,
    PINNED,
    PRIVATE
}

class MainActivity : FragmentActivity() {

    private val sharedZipUri = mutableStateOf<Uri?>(null)
    private val pickedZipEvent = mutableStateOf<Pair<Long, Uri>?>(null)
    private val pickerErrorEvent = mutableStateOf<Pair<Long, String>?>(null)

    private val openDocLauncher = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching {
                contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            pickedZipEvent.value = System.currentTimeMillis() to uri
        }
    }

    private val getContentLauncher = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            pickedZipEvent.value = System.currentTimeMillis() to uri
        }
    }

    private val startActivityLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val uri = result.data?.data
        if (result.resultCode == Activity.RESULT_OK && uri != null) {
            pickedZipEvent.value = System.currentTimeMillis() to uri
        }
    }

    fun launchZipFilePicker(chooserTitle: String) {
        val r1 = runCatching {
            openDocLauncher.launch(arrayOf("application/zip", "application/x-zip-compressed", "*/*"))
        }
        if (r1.isSuccess) return

        val r2 = runCatching {
            getContentLauncher.launch("*/*")
        }
        if (r2.isSuccess) return

        val r3 = runCatching {
            val intent = Intent(Intent.ACTION_GET_CONTENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "*/*"
            }
            startActivityLauncher.launch(Intent.createChooser(intent, chooserTitle))
        }
        if (r3.isFailure) {
            val err = r3.exceptionOrNull() ?: r2.exceptionOrNull() ?: r1.exceptionOrNull()
            val detail = "${err?.javaClass?.simpleName ?: "Error"}: ${err?.message ?: "No file picker"}"
            pickerErrorEvent.value = System.currentTimeMillis() to detail
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleIncomingIntent(intent)
        setContent {
            val context = LocalContext.current
            val vault = remember { TokenVault(context) }
            var language by remember { mutableStateOf(vault.getLanguage()) }
            var themeMode by remember { mutableStateOf(vault.getThemeMode()) }

            val systemDark = isSystemInDarkTheme()
            val isDark = when (themeMode) {
                AppThemeMode.SYSTEM -> systemDark
                AppThemeMode.DARK -> true
                AppThemeMode.LIGHT -> false
            }

            LaunchedEffect(isDark) {
                enableEdgeToEdge(
                    statusBarStyle = if (isDark) {
                        SystemBarStyle.dark(AndroidColor.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
                    },
                    navigationBarStyle = if (isDark) {
                        SystemBarStyle.dark(AndroidColor.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
                    }
                )
            }

            PyxelorTheme(darkTheme = isDark, language = language) {
                val colors = LocalPyxelorColors.current
                Surface(modifier = Modifier.fillMaxSize(), color = colors.background) {
                    PyxelorApp(
                        vault = vault,
                        currentLanguage = language,
                        currentThemeMode = themeMode,
                        isDark = isDark,
                        onLanguageChange = { lang ->
                            language = lang
                            vault.setLanguage(lang)
                        },
                        onThemeModeChange = { mode ->
                            themeMode = mode
                            vault.setThemeMode(mode)
                        },
                        onRequestZipPicker = { title -> launchZipFilePicker(title) },
                        pickedZipEvent = pickedZipEvent.value,
                        pickerErrorEvent = pickerErrorEvent.value,
                        incomingZipUri = sharedZipUri.value,
                        onClearIncomingZip = { sharedZipUri.value = null }
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent?.action == Intent.ACTION_SEND) {
            val uri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
            } else {
                @Suppress("DEPRECATION")
                intent.getParcelableExtra(Intent.EXTRA_STREAM)
            }
            if (uri != null) sharedZipUri.value = uri
        }
    }
}

@Composable
private fun PyxelorApp(
    vault: TokenVault,
    currentLanguage: AppLanguage,
    currentThemeMode: AppThemeMode,
    isDark: Boolean,
    onLanguageChange: (AppLanguage) -> Unit,
    onThemeModeChange: (AppThemeMode) -> Unit,
    onRequestZipPicker: (String) -> Unit,
    pickedZipEvent: Pair<Long, Uri>?,
    pickerErrorEvent: Pair<Long, String>?,
    incomingZipUri: Uri?,
    onClearIncomingZip: () -> Unit
) {
    val context = LocalContext.current
    val colors = LocalPyxelorColors.current
    val strings = LocalAppStrings.current
    val scope = rememberCoroutineScope()

    val repoStore = remember { RepoStore(context) }
    val apiClient = remember { GitHubApiClient() }
    val syncEngine = remember { GitHubSyncEngine() }

    var accounts by remember { mutableStateOf(vault.getAccounts()) }
    var activeAccountIndex by remember { mutableIntStateOf(0) }
    var repos by remember { mutableStateOf(repoStore.getSavedRepos()) }
    var searchQuery by remember { mutableStateOf("") }
    var activeFilter by remember { mutableStateOf(RepoFilter.ALL) }

    var showConnectDialog by remember { mutableStateOf(false) }
    var showSettingsSheet by remember { mutableStateOf(false) }
    var showAiScreen by rememberSaveable { mutableStateOf(false) }
    var showNewRepoDialog by remember { mutableStateOf(false) }
    var newRepoName by remember { mutableStateOf("") }
    var newRepoDesc by remember { mutableStateOf("") }
    var newRepoPrivate by remember { mutableStateOf(true) }

    var tokenInput by remember { mutableStateOf("") }
    var connectError by remember { mutableStateOf<String?>(null) }
    var isLoading by remember { mutableStateOf(false) }

    var activeRepoId by rememberSaveable { mutableStateOf<Long?>(null) }
    var zipTargetRepoId by rememberSaveable { mutableStateOf<Long?>(null) }
    var zipTargetBranch by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingZipUriString by rememberSaveable { mutableStateOf<String?>(null) }
    var toastMsg by remember { mutableStateOf<String?>(null) }

    val activeRepo = remember(activeRepoId, repos) { repos.firstOrNull { it.id == activeRepoId } }
    val zipTargetRepo = remember(zipTargetRepoId, repos) { repos.firstOrNull { it.id == zipTargetRepoId } }
    val pendingZipUri = remember(pendingZipUriString) { pendingZipUriString?.let { runCatching { Uri.parse(it) }.getOrNull() } }

    LaunchedEffect(pickedZipEvent) {
        if (pickedZipEvent != null) {
            pendingZipUriString = pickedZipEvent.second.toString()
        }
    }

    LaunchedEffect(pickerErrorEvent) {
        if (pickerErrorEvent != null) {
            toastMsg = pickerErrorEvent.second
        }
    }

    fun launchSafeZipPicker(repo: SavedRepo, branch: String) {
        zipTargetRepoId = repo.id
        zipTargetBranch = branch
        onRequestZipPicker(strings.zipButton)
    }

    LaunchedEffect(incomingZipUri) {
        if (incomingZipUri != null) {
            pendingZipUriString = incomingZipUri.toString()
            if (zipTargetRepoId == null) {
                zipTargetRepoId = repos.firstOrNull()?.id
            }
        }
    }

    val currentAccount = accounts.getOrNull(activeAccountIndex) ?: accounts.firstOrNull()
    val activeToken = currentAccount?.token.orEmpty()
    val activeUsername = currentAccount?.username.orEmpty()

    val mcpToolEngine = remember(syncEngine, repoStore) {
        McpToolEngine(syncEngine, repoStore) {
            vault.getAccounts().firstOrNull()?.token.orEmpty()
        }
    }
    val mcpServer = remember(mcpToolEngine) { McpLocalServer(mcpToolEngine) }

    LaunchedEffect(Unit) {
        if (vault.isMcpServerEnabled()) {
            mcpServer.start(scope)
        }
    }

    if (showAiScreen && activeToken.isNotEmpty()) {
        AiAgentScreen(
            vault = vault,
            toolEngine = mcpToolEngine,
            mcpServer = mcpServer,
            activeRepoFullName = activeRepo?.fullName,
            onClose = { showAiScreen = false }
        )
        return
    }

    AnimatedContent(targetState = activeRepo, label = "mainNav") { selectedRepo ->
        if (selectedRepo != null && activeToken.isNotEmpty()) {
            RepoDetailScreen(
                repo = selectedRepo,
                token = activeToken,
                biometricLockEnabled = vault.isBiometricLockEnabled(),
                syncEngine = syncEngine,
                onBack = { activeRepoId = null },
                onDropZipClick = { branch -> launchSafeZipPicker(selectedRepo, branch) },
                onOpenAiClick = { showAiScreen = true }
            )
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Clean, uncrowded Top Bar
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Image(
                            painter = painterResource(id = R.drawable.pyxelor_logo),
                            contentDescription = strings.appName,
                            modifier = Modifier.size(32.dp).clip(RoundedCornerShape(9.dp))
                        )
                        Text(strings.appName, style = MaterialTheme.typography.headlineSmall, color = colors.textPrimary)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = {
                                onThemeModeChange(if (isDark) AppThemeMode.LIGHT else AppThemeMode.DARK)
                            }
                        ) {
                            val themeIcon = remember(colors, isDark) {
                                if (isDark) PyxelorIcons.sun(colors.diffModified) else PyxelorIcons.moon(colors.accent)
                            }
                            Image(imageVector = themeIcon, contentDescription = strings.themeLabel, modifier = Modifier.size(20.dp))
                        }
                        if (activeToken.isNotEmpty()) {
                            TextButton(
                                onClick = { showAiScreen = true },
                                contentPadding = PaddingValues(horizontal = 6.dp)
                            ) {
                                Text("AI", color = colors.accent)
                            }
                            IconButton(onClick = { showNewRepoDialog = true }) {
                                val plusIcon = remember(colors) { PyxelorIcons.plus(colors.accent) }
                                Image(imageVector = plusIcon, contentDescription = strings.addRepo, modifier = Modifier.size(20.dp))
                            }
                            IconButton(
                                onClick = {
                                    scope.launch {
                                        isLoading = true
                                        apiClient.discoverAccountAndRepos(activeToken).onSuccess { res ->
                                            repoStore.saveDiscoveredRepos(res.repos)
                                            repos = repoStore.getSavedRepos()
                                            toastMsg = strings.syncedRepos(repos.size)
                                        }
                                        isLoading = false
                                    }
                                }
                            ) {
                                val syncIcon = remember(colors) { PyxelorIcons.sync(colors.textSecondary) }
                                Image(imageVector = syncIcon, contentDescription = strings.sync, modifier = Modifier.size(19.dp))
                            }
                        }
                        FilledTonalButton(
                            onClick = {
                                if (accounts.isEmpty()) showConnectDialog = true else showSettingsSheet = true
                            },
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            val label = currentAccount?.let { "@${it.username}" } ?: strings.connect
                            Text(label, color = colors.accent, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }

                if (accounts.isEmpty()) {
                    Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(colors.surface, RoundedCornerShape(20.dp))
                                .border(1.dp, colors.border, RoundedCornerShape(20.dp))
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Image(
                                painter = painterResource(id = R.drawable.pyxelor_logo),
                                contentDescription = null,
                                modifier = Modifier.size(64.dp).clip(RoundedCornerShape(16.dp))
                            )
                            Text(strings.welcomeTitle, style = MaterialTheme.typography.headlineSmall, color = colors.textPrimary)
                            Text(
                                text = strings.welcomeSubtitle,
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.textSecondary
                            )
                            Button(
                                onClick = { showConnectDialog = true },
                                modifier = Modifier.fillMaxWidth().height(48.dp),
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = colors.onAccent)
                            ) {
                                Text(strings.connectTokenButton)
                            }
                        }
                    }
                } else {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = { Text(strings.searchReposHint(repos.size)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp)
                    )

                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(RepoFilter.entries) { filter ->
                            val filterLabel = when (filter) {
                                RepoFilter.ALL -> strings.filterAll
                                RepoFilter.PINNED -> strings.filterPinned
                                RepoFilter.PRIVATE -> strings.filterPrivate
                            }
                            FilterChip(
                                selected = activeFilter == filter,
                                onClick = { activeFilter = filter },
                                label = { Text(filterLabel) }
                            )
                        }
                    }

                    if (isLoading) {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = colors.accent)
                    }

                    if (toastMsg != null) {
                        Text(toastMsg.orEmpty(), color = colors.diffAdded, style = MaterialTheme.typography.labelMedium)
                    }

                    val filtered = repos.filter { repo ->
                        val matchesQuery = searchQuery.isBlank() || repo.fullName.contains(searchQuery, ignoreCase = true)
                        val matchesFilter = when (activeFilter) {
                            RepoFilter.ALL -> true
                            RepoFilter.PINNED -> repo.isPinned
                            RepoFilter.PRIVATE -> repo.isPrivate
                        }
                        matchesQuery && matchesFilter
                    }

                    LazyColumn(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(filtered, key = { it.id }) { repo ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(colors.surface)
                                    .border(1.dp, colors.border, RoundedCornerShape(16.dp))
                                    .clickable { activeRepoId = repo.id }
                                    .padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                // Modern squircle icon container for Public (Globe) vs Private (Shield-Lock)
                                val iconBg = if (repo.isPrivate) colors.diffModifiedBg else colors.accentSoft
                                val repoIcon = remember(colors, repo.isPrivate) {
                                    if (repo.isPrivate) PyxelorIcons.privateRepo(colors.diffModified, colors.diffModifiedBg)
                                    else PyxelorIcons.publicRepo(colors.accent, colors.accentSoft)
                                }
                                Box(
                                    modifier = Modifier
                                        .size(40.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(iconBg),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Image(imageVector = repoIcon, contentDescription = null, modifier = Modifier.size(22.dp))
                                }

                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Text(
                                            text = repo.name,
                                            style = MaterialTheme.typography.titleMedium,
                                            color = colors.textPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false)
                                        )
                                        if (repo.isPinned) {
                                            val starIcon = remember(colors) { PyxelorIcons.star(colors.diffModified, filled = true) }
                                            Image(imageVector = starIcon, contentDescription = null, modifier = Modifier.size(14.dp))
                                        }
                                    }
                                    Text(
                                        text = "${repo.owner} • ${repo.defaultBranch} • ${repo.language ?: "Repo"}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = colors.textSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }

                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                                    IconButton(onClick = { repos = repoStore.togglePin(repo.id) }) {
                                        val starIcon = remember(colors, repo.isPinned) {
                                            PyxelorIcons.star(if (repo.isPinned) colors.diffModified else colors.textSecondary, filled = repo.isPinned)
                                        }
                                        Image(imageVector = starIcon, contentDescription = strings.pin, modifier = Modifier.size(18.dp))
                                    }
                                    Button(
                                        onClick = { launchSafeZipPicker(repo, repo.defaultBranch) },
                                        shape = RoundedCornerShape(10.dp),
                                        colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = colors.onAccent),
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                                    ) {
                                        val icon = remember(colors) { PyxelorIcons.zipDrop(colors.onAccent, colors.onAccent.copy(alpha = 0.2f)) }
                                        Image(imageVector = icon, contentDescription = strings.zipButton, modifier = Modifier.size(17.dp))
                                        Spacer(Modifier.width(5.dp))
                                        Text(strings.zipButton)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showConnectDialog) {
        AlertDialog(
            onDismissRequest = { if (accounts.isNotEmpty()) showConnectDialog = false },
            containerColor = colors.surface,
            title = { Text(strings.connectDialogTitle, color = colors.textPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = tokenInput,
                        onValueChange = { tokenInput = it; connectError = null },
                        label = { Text(strings.tokenFieldLabel) },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation()
                    )
                    if (connectError != null) {
                        Text(connectError.orEmpty(), color = colors.diffRemoved, style = MaterialTheme.typography.labelMedium)
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        scope.launch {
                            isLoading = true
                            connectError = null
                            apiClient.discoverAccountAndRepos(tokenInput).onSuccess { res ->
                                vault.saveAccount(res.account)
                                repoStore.saveDiscoveredRepos(res.repos)
                                accounts = vault.getAccounts()
                                activeAccountIndex = 0
                                repos = repoStore.getSavedRepos()
                                tokenInput = ""
                                showConnectDialog = false
                            }.onFailure { err ->
                                connectError = err.message ?: strings.invalidToken
                            }
                            isLoading = false
                        }
                    },
                    enabled = !isLoading && tokenInput.isNotBlank(),
                    colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = colors.onAccent)
                ) {
                    Text(if (isLoading) strings.loading else strings.connect)
                }
            },
            dismissButton = {
                if (accounts.isNotEmpty()) {
                    TextButton(onClick = { showConnectDialog = false }) { Text(strings.cancel) }
                }
            }
        )
    }

    if (showNewRepoDialog && activeToken.isNotEmpty()) {
        AlertDialog(
            onDismissRequest = { showNewRepoDialog = false },
            containerColor = colors.surface,
            title = { Text(strings.createRepoTitle, color = colors.textPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = newRepoName,
                        onValueChange = { newRepoName = it },
                        label = { Text(strings.repoNameLabel) },
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = newRepoDesc,
                        onValueChange = { newRepoDesc = it },
                        label = { Text(strings.descriptionOptionalLabel) },
                        singleLine = true
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(strings.privateRepoSwitch, color = colors.textPrimary)
                        Switch(checked = newRepoPrivate, onCheckedChange = { newRepoPrivate = it })
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        scope.launch {
                            apiClient.createRepository(activeToken, newRepoName, newRepoDesc, newRepoPrivate)
                                .onSuccess { created ->
                                    apiClient.discoverAccountAndRepos(activeToken).onSuccess { res ->
                                        repoStore.saveDiscoveredRepos(res.repos)
                                        repos = repoStore.getSavedRepos()
                                    }
                                    toastMsg = strings.createdRepo(created.fullName)
                                    newRepoName = ""
                                    newRepoDesc = ""
                                    showNewRepoDialog = false
                                }
                                .onFailure { err ->
                                    toastMsg = err.message ?: strings.failedCreateRepo
                                }
                        }
                    },
                    enabled = newRepoName.isNotBlank(),
                    colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = colors.onAccent)
                ) {
                    Text(strings.create)
                }
            },
            dismissButton = {
                TextButton(onClick = { showNewRepoDialog = false }) { Text(strings.cancel) }
            }
        )
    }

    if (showSettingsSheet) {
        SettingsSheet(
            accounts = accounts,
            vault = vault,
            currentLanguage = currentLanguage,
            currentThemeMode = currentThemeMode,
            onLanguageChange = onLanguageChange,
            onThemeModeChange = onThemeModeChange,
            onAddAccount = {
                showSettingsSheet = false
                showConnectDialog = true
            },
            onRemoveAccount = { uname ->
                vault.removeAccount(uname)
                accounts = vault.getAccounts()
                activeAccountIndex = 0
                if (accounts.isEmpty()) showSettingsSheet = false
            },
            onDismiss = { showSettingsSheet = false }
        )
    }

    val targetRepo = zipTargetRepo
    val uriToPush = pendingZipUri
    if (targetRepo != null && uriToPush != null && activeToken.isNotEmpty()) {
        ZipToRepoSheet(
            repo = targetRepo,
            branchOverride = zipTargetBranch,
            defaultMirror = vault.isMirrorDefault(),
            username = activeUsername,
            token = activeToken,
            zipUri = uriToPush,
            syncEngine = syncEngine,
            onDismiss = {
                pendingZipUriString = null
                onClearIncomingZip()
            },
            onPushSuccess = { sha ->
                toastMsg = strings.pushedCleanly(sha, targetRepo.name)
                pendingZipUriString = null
                onClearIncomingZip()
            },
            onQueuedBackground = {
                toastMsg = strings.queuedBackground(targetRepo.name)
                pendingZipUriString = null
                onClearIncomingZip()
            }
        )
    }
}
