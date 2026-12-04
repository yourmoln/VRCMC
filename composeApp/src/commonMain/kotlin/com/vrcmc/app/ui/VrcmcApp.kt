package com.vrcmc.app

import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.backhandler.BackHandler
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class, ExperimentalComposeUiApi::class)
@Composable
fun VrcmcApp(
    onDarkThemeChanged: (Boolean) -> Unit = {},
    windowMinimized: Boolean = false,
    onUpdateStarted: () -> Unit = {},
) {
    val state = remember { AppState() }
    var screen by remember { mutableStateOf(AppScreen.CHAT) }
    var theme by remember { mutableStateOf(ThemeMode.fromStorage(loadStoredThemeMode())) }
    var themeColor by remember { mutableStateOf(ThemeColor.fromStorage(loadStoredThemeColor())) }
    var language by
        remember { mutableStateOf(appLanguageFromStorage(loadStoredAppLanguage())) }
    var showAddDevice by remember { mutableStateOf(false) }
    var showClearHistory by remember { mutableStateOf(false) }
    var availableUpdate by remember { mutableStateOf<AppRelease?>(null) }
    var updateInProgress by remember { mutableStateOf(false) }
    var updateProgress by remember { mutableStateOf<Float?>(null) }
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val localModel = remember(scope) { LocalSpeechModelController(scope) }
    val readAloud = remember(scope) { ReadAloudController(scope, state.readAloudConfig, state::addErrorLog) }
    val speechSnackbar = remember { SnackbarHostState() }
    DisposableEffect(readAloud) { onDispose { readAloud.stop() } }
    val focusManager = LocalFocusManager.current
    val uriHandler = LocalUriHandler.current
    val strings = localeStrings(language)
    LaunchedEffect(state, localModel) {
        snapshotFlow { state.voiceInputConfig }.collect(localModel::updateConfig)
    }
    LaunchedEffect(readAloud.failed) {
        if (readAloud.failed) speechSnackbar.showSnackbar(strings.readAloudFailed)
    }
    val japaneseDictionaryStatus = JapaneseDictionaryManager.status
    val dark =
        when (theme) {
            ThemeMode.SYSTEM -> isSystemInDarkTheme()
            ThemeMode.DARK -> true
            ThemeMode.LIGHT -> false
        }

    val listenPort = state.activeDevice()?.sendPort ?: defaultVrchatSendPort
    val listenAddress = state.activeDevice()?.address.orEmpty()

    suspend fun ensureJapaneseDictionaryAvailable() {
        if (!JapaneseDictionaryManager.ensureAvailable()) {
            val failure = JapaneseDictionaryManager.status as? JapaneseDictionaryStatus.Failed
            state.addErrorLog("Japanese dictionary download failed: ${failure?.detail.orEmpty()}")
        }
    }

    LaunchedEffect(state.simultaneousInterpretationEnabled, listenAddress, listenPort) {
        if (!state.simultaneousInterpretationEnabled) return@LaunchedEffect
        state.simultaneousListenerError = null
        if (listenAddress.isBlank()) return@LaunchedEffect
        vrchatMuteSelfEvents(listenAddress, listenPort)
            .distinctUntilChanged()
            .retryListenerFailures(
                onFailure = {
                    state.simultaneousListenerError = it.message ?: it::class.simpleName
                },
                onRetry = { state.simultaneousListenerError = null },
            )
            .collect(state::handleVrchatMuteSelf)
    }

    LaunchedEffect(Unit) {
        if (state.disableAutomaticUpdateCheck) return@LaunchedEffect
        withContext(Dispatchers.Default) { checkForAppUpdate() }.onSuccess { result ->
            if (
                result.updateAvailable &&
                    loadIgnoredUpdateVersion() != result.release.tagName
            ) {
                availableUpdate = result.release
            }
        }
    }

    LaunchedEffect(state.showJapaneseRomaji) {
        if (state.showJapaneseRomaji) ensureJapaneseDictionaryAvailable()
    }

    LaunchedEffect(theme, themeColor, language) {
        saveStoredThemeMode(theme.storageKey)
        saveStoredThemeColor(themeColor.storageKey)
        saveStoredAppLanguage(language.name)
    }

    LaunchedEffect(dark) { onDarkThemeChanged(dark) }

    BackHandler(enabled = screen != AppScreen.CHAT) { screen = AppScreen.CHAT }

    MaterialTheme(colorScheme = vrcmcColorScheme(themeColor, dark)) {
        val systemAudio = rememberSystemAudioListener(state, strings, dark)
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background,
        ) {
            BoxWithConstraints(Modifier.fillMaxSize()) {
                // Keep the drawer on compact layouts; tablets and desktop get persistent navigation.
                val expanded = maxWidth >= 720.dp
                Row(Modifier.fillMaxSize()) {
                    if (expanded) {
                        VrcmcNavigationDrawer(
                            selectedScreen = screen,
                            translationConfigured = state.isTranslationApiConfigured,
                            translationEnabled = state.translate,
                            onTranslationEnabledChange = state::updateTranslationEnabled,
                            strings = strings,
                            onSelect = { screen = it },
                        )
                    }
                    Box(Modifier.weight(1f).fillMaxHeight()) {
                    ModalNavigationDrawer(
                        drawerState = drawerState,
                        gesturesEnabled = !expanded,
                        drawerContent = {
                            if (!expanded) {
                                VrcmcNavigationDrawer(
                                    selectedScreen = screen,
                                    translationConfigured = state.isTranslationApiConfigured,
                                    translationEnabled = state.translate,
                                    onTranslationEnabledChange = state::updateTranslationEnabled,
                                    strings = strings,
                                    onSelect = { selectedScreen ->
                                        screen = selectedScreen
                                        scope.launch { drawerState.close() }
                                    },
                                )
                            }
                        },
                    ) {
                        Scaffold(
                            snackbarHost = { SnackbarHost(speechSnackbar) },
                            topBar = {
                                TopAppBar(
                                    colors =
                                        TopAppBarDefaults.topAppBarColors(
                                            titleContentColor = MaterialTheme.colorScheme.onSurface,
                                            navigationIconContentColor = MaterialTheme.colorScheme.onSurface,
                                            actionIconContentColor = MaterialTheme.colorScheme.onSurface,
                                        ),
                                    navigationIcon = {
                                        if (!expanded) {
                                            IconButton(
                                                onClick = {
                                                    focusManager.clearFocus()
                                                    scope.launch { drawerState.open() }
                                                }
                                            ) {
                                                Icon(Icons.Default.Menu, strings.openMenu)
                                            }
                                        }
                                    },
                                    title = {
                                        DeviceSelector(
                                            state = state,
                                            strings = strings,
                                            onAddDevice = { showAddDevice = true },
                                        )
                                    },
                                    actions = {
                                        if (screen == AppScreen.CHAT && systemAudio != null) {
                                            IconToggleButton(
                                                checked = systemAudio.isOpen,
                                                onCheckedChange = { systemAudio.toggle() },
                                            ) {
                                                Icon(
                                                    if (systemAudio.isOpen) Icons.Default.HearingDisabled else Icons.Default.Hearing,
                                                    if (systemAudio.isOpen) strings.stopListeningToOthers else strings.listenToOthers,
                                                )
                                            }
                                        }
                                        if (screen == AppScreen.CHAT && state.messages.isNotEmpty()) {
                                            IconButton({ showClearHistory = true }) {
                                                Icon(Icons.Default.DeleteSweep, strings.clearHistory)
                                            }
                                        }
                                    },
                                )
                            }
                        ) { padding ->
                            Box(
                                Modifier.padding(padding)
                                    .consumeWindowInsets(padding)
                                    .fillMaxSize()
                                    .widthIn(max = 1200.dp)
                                    .align(Alignment.Center),
                            ) {
                                ChatPage(
                                    state = state,
                                    strings = strings,
                                    onReadAloud = readAloud::enqueue,
                                    visible = screen == AppScreen.CHAT,
                                    animationsEnabled = !windowMinimized,
                                )
                                if (screen != AppScreen.CHAT) {
                                    Surface(
                                        modifier = Modifier.fillMaxSize(),
                                        color = MaterialTheme.colorScheme.background,
                                    ) {
                                        when (screen) {
                                            AppScreen.CHAT -> Unit
                                            AppScreen.DEVICES -> DeviceManagementPage(state, strings) { showAddDevice = true }
                                            AppScreen.API ->
                                                ApiPage(
                                                    state,
                                                    strings,
                                                    localModel::downloadModel,
                                                    localModel::cancelDownload,
                                                    localModel::deleteModel,
                                                )
                                            AppScreen.TRANSLATION_LANGUAGE -> TranslationLanguagePage(state, strings)
                                            AppScreen.SIMULTANEOUS_INTERPRETATION -> SimultaneousInterpretationPage(state, strings)
                                            AppScreen.HOTWORD_DICTIONARY -> HotwordDictionaryPage(state, strings)
                                            AppScreen.QUICK_START -> QuickStartPage(state, strings) { screen = AppScreen.CHAT }
                                            AppScreen.CONFIGURE_VRC -> ConfigureVrcPage(strings)
                                            AppScreen.PREFERENCES ->
                                                PreferencesPage(
                                                    theme = theme,
                                                    themeColor = themeColor,
                                                    language = language,
                                                    strings = strings,
                                                    setTheme = { theme = it },
                                                    setThemeColor = { themeColor = it },
                                                    setLanguage = { language = it },
                                                    showJapaneseRomaji =
                                                        state.showJapaneseRomaji,
                                                    setShowJapaneseRomaji =
                                                        state::updateShowJapaneseRomaji,
                                                    japaneseDictionaryStatus =
                                                        japaneseDictionaryStatus,
                                                    retryJapaneseDictionaryDownload = {
                                                        scope.launch {
                                                            ensureJapaneseDictionaryAvailable()
                                                        }
                                                    },
                                                    disableDynamicInputLimit = state.disableDynamicInputLimit,
                                                    setDisableDynamicInputLimit =
                                                        state::updateDisableDynamicInputLimit,
                                                    disableAutomaticUpdateCheck =
                                                        state.disableAutomaticUpdateCheck,
                                                    setDisableAutomaticUpdateCheck =
                                                        state::updateDisableAutomaticUpdateCheck,
                                                    showTypingStatus = state.showTypingStatus,
                                                    setShowTypingStatus = state::updateShowTypingStatus,
                                                    liveInputPreview = state.liveInputPreview,
                                                    setLiveInputPreview = state::updateLiveInputPreview,
                                                    liveInputPreviewDelaySeconds =
                                                        state.liveInputPreviewDelaySeconds,
                                                    setLiveInputPreviewDelaySeconds =
                                                        state::updateLiveInputPreviewDelaySeconds,
                                                    readAloudConfig = state.readAloudConfig,
                                                    setReadAloudConfig = {
                                                        readAloud.configure(it)
                                                        state.updateReadAloudConfig(it)
                                                    },
                                                    readAloudController = readAloud,
                                                )
                                            AppScreen.ABOUT -> AboutPage(state = state, strings = strings, onOpenLogs = { screen = AppScreen.ERROR_LOGS }, onUpdateAvailable = { availableUpdate = it })
                                            AppScreen.ERROR_LOGS -> ErrorLogsPage(state, strings)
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

        if (showAddDevice) {
            AddDeviceDialog(state, strings) { showAddDevice = false }
        }
        if (showClearHistory) {
            AlertDialog(
                onDismissRequest = { showClearHistory = false },
                icon = { Icon(Icons.Default.DeleteSweep, null) },
                title = { Text(strings.clearHistoryTitle) },
                text = { Text(strings.clearHistoryMessage) },
                confirmButton = {
                    TextButton(
                        onClick = {
                            state.clearChatHistory()
                            showClearHistory = false
                        }
                    ) {
                        Text(strings.delete, color = MaterialTheme.colorScheme.error)
                    }
                },
                dismissButton = {
                    TextButton({ showClearHistory = false }) { Text(strings.cancel) }
                },
            )
        }
        availableUpdate?.let { release ->
            val canDownloadUpdate = appUpdateDownloadUrl(release) != null
            AppUpdateDialog(
                release = release,
                strings = strings,
                onUpdate = {
                    if (canDownloadUpdate) {
                        updateInProgress = true
                        updateProgress = null
                        scope.launch {
                            try {
                                installAppUpdate(release) { updateProgress = it }
                                    .onSuccess {
                                        availableUpdate = null
                                        onUpdateStarted()
                                    }
                                    .onFailure {
                                        state.addErrorLog("App update failed: ${it.message}")
                                        uriHandler.openUri(release.htmlUrl)
                                        availableUpdate = null
                                    }
                            } finally {
                                updateInProgress = false
                                updateProgress = null
                            }
                        }
                    } else {
                        uriHandler.openUri(release.htmlUrl)
                        availableUpdate = null
                    }
                },
                onDismiss = { ignoreVersion ->
                    if (ignoreVersion) saveIgnoredUpdateVersion(release.tagName)
                    availableUpdate = null
                },
                canDownloadUpdate = canDownloadUpdate,
                updating = updateInProgress,
                progress = updateProgress,
            )
        }
    }
}
