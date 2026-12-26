package com.example

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.core.model.ConnectionState
import com.example.core.model.ControlMode
import com.example.ui.RemoteViewModel
import com.example.ui.components.PairingDialog
import com.example.ui.components.TextInputBottomSheet
import com.example.ui.components.VoiceControlDialog
import com.example.ui.screens.ClassicRemoteScreen
import com.example.ui.screens.DiscoveryScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.components.UpdateDialog
import com.example.update.UpdateState
import android.widget.Toast
import com.example.ui.screens.TouchpadScreen
import com.example.ui.theme.LazybonesTheme
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

object NavRoutes {
    const val ROUTE_HOME = "home"
    const val ROUTE_DISCOVERY = "discovery"
    const val ROUTE_CONTROL = "control"
    const val ROUTE_SETTINGS = "settings"
}

class MainActivity : ComponentActivity() {

    companion object {
        /** Действие, которое отправляет виджет: открыть приложение сразу на экране пульта. */
        const val ACTION_OPEN_REMOTE = "com.example.action.OPEN_REMOTE"
    }

    private var openRemoteSignal by mutableIntStateOf(0)

    /** Задаётся из Compose, пока кнопки громкости должны управлять ТВ (экран пульта, ТВ подключён). */
    @Volatile var volumeKeyHandler: ((up: Boolean, repeat: Boolean) -> Unit)? = null

    private fun isVolumeKey(code: Int) =
        code == android.view.KeyEvent.KEYCODE_VOLUME_UP || code == android.view.KeyEvent.KEYCODE_VOLUME_DOWN

    override fun onKeyDown(keyCode: Int, event: android.view.KeyEvent): Boolean {
        val handler = volumeKeyHandler
        if (handler != null && isVolumeKey(keyCode)) {
            handler(keyCode == android.view.KeyEvent.KEYCODE_VOLUME_UP, event.repeatCount > 0)
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onKeyUp(keyCode: Int, event: android.view.KeyEvent): Boolean {
        if (volumeKeyHandler != null && isVolumeKey(keyCode)) return true
        return super.onKeyUp(keyCode, event)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.action == ACTION_OPEN_REMOTE) openRemoteSignal++
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null && intent?.action == ACTION_OPEN_REMOTE) openRemoteSignal++
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        setContent {
            LazybonesRoot(openRemoteSignal = openRemoteSignal)
        }
    }
}

@Composable
fun LazybonesRoot(openRemoteSignal: Int = 0, viewModel: RemoteViewModel = viewModel()) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val connectionState by viewModel.connectionState.collectAsStateWithLifecycle()
    val savedTvs by viewModel.savedTvs.collectAsStateWithLifecycle()
    val discoveredDevices by viewModel.discoveredDevices.collectAsStateWithLifecycle()
    val isScanning by viewModel.isScanning.collectAsStateWithLifecycle()
    val scanMessage by viewModel.scanMessage.collectAsStateWithLifecycle()
    val activeMode by viewModel.activeMode.collectAsStateWithLifecycle()
    val touchpadPointerMode by viewModel.touchpadPointerMode.collectAsStateWithLifecycle()
    val showTextSheet by viewModel.showTextInputSheet.collectAsStateWithLifecycle()
    val updateState by viewModel.updateState.collectAsStateWithLifecycle()
    val dismissedUpdate by viewModel.dismissedUpdate.collectAsStateWithLifecycle()
    val scanLog by viewModel.scanLog.collectAsStateWithLifecycle()
    val appContext = androidx.compose.ui.platform.LocalContext.current
    val installUpdate: (java.io.File) -> Unit = { file ->
        runCatching {
            if (viewModel.canInstallUpdates()) {
                appContext.startActivity(viewModel.installIntent(file))
            } else {
                appContext.startActivity(viewModel.unknownSourcesIntent())
                Toast.makeText(
                    appContext,
                    "Разрешите установку из Lazybones, вернитесь назад и нажмите «Установить» ещё раз",
                    Toast.LENGTH_LONG
                ).show()
            }
        }.onFailure {
            Toast.makeText(appContext, "Не удалось открыть установщик: ${it.message}", Toast.LENGTH_LONG).show()
        }
    }
    val showVoiceDialog by viewModel.showVoiceDialog.collectAsStateWithLifecycle()
    val voiceState by viewModel.voiceState.collectAsStateWithLifecycle()

    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val activity = androidx.compose.ui.platform.LocalContext.current as? MainActivity
    val onControlScreen = backStackEntry?.destination?.route == NavRoutes.ROUTE_CONTROL
    val volumeKeysActive = settings.volumeKeysControlTv && onControlScreen &&
        connectionState is ConnectionState.Connected
    androidx.compose.runtime.SideEffect {
        activity?.volumeKeyHandler =
            if (volumeKeysActive) { up, repeat -> viewModel.onPhoneVolumeKey(up, repeat) } else null
    }
    androidx.compose.runtime.DisposableEffect(Unit) {
        onDispose { activity?.volumeKeyHandler = null }
    }
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(Unit) {
        var snackbarJob: Job? = null
        viewModel.uiMessages.collect { message ->
            if (snackbarHostState.currentSnackbarData?.visuals?.message == message) {
                return@collect
            }
            snackbarJob?.cancel()
            snackbarHostState.currentSnackbarData?.dismiss()
            val long = message.length > 120
            snackbarJob = launch {
                snackbarHostState.showSnackbar(
                    message = message,
                    withDismissAction = long,
                    duration = if (long) SnackbarDuration.Indefinite else SnackbarDuration.Short
                )
            }
        }
    }

    // Automatically dismiss stale notices and open control mode after connecting
    LaunchedEffect(connectionState) {
        if (connectionState is ConnectionState.Connected) {
            snackbarHostState.currentSnackbarData?.dismiss()
            if (navController.currentDestination?.route == NavRoutes.ROUTE_DISCOVERY) {
                navController.navigate(NavRoutes.ROUTE_CONTROL) {
                    popUpTo(NavRoutes.ROUTE_HOME)
                }
            }
        }
    }

    LazybonesTheme(darkTheme = settings.darkThemeEnabled) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) }
        ) { innerPadding ->
            NavHost(
                navController = navController,
                startDestination = NavRoutes.ROUTE_HOME,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                composable(NavRoutes.ROUTE_HOME) {
                    val tvInfo by viewModel.tvInfo.collectAsStateWithLifecycle()
                    HomeScreen(
                        connectionState = connectionState,
                        tvInfo = tvInfo,
                        savedTvs = savedTvs,
                        onOpenDiscovery = {
                            navController.navigate(NavRoutes.ROUTE_DISCOVERY)
                        },
                        onOpenMode = { mode ->
                            viewModel.selectMode(mode)
                            navController.navigate(NavRoutes.ROUTE_CONTROL)
                        },
                        onOpenSettings = {
                            navController.navigate(NavRoutes.ROUTE_SETTINGS)
                        },
                        onConnectSavedTv = { tv ->
                            viewModel.connectToDevice(tv)
                        },
                        onDeleteSavedTv = { id ->
                            viewModel.removeSavedTv(id)
                        },
                        onDisconnect = { viewModel.disconnect() },
                        onRetryConnect = { viewModel.retryConnection() }
                    )
                }

                composable(NavRoutes.ROUTE_DISCOVERY) {
                    val noRemoteService by viewModel.noRemoteService.collectAsStateWithLifecycle()
                    DiscoveryScreen(
                        discoveredDevices = discoveredDevices,
                        isScanning = isScanning,
                        scanMessage = scanMessage,
                        scanLog = scanLog,
                        connectionState = connectionState,
                        onStartScan = { viewModel.startDiscovery() },
                        onConnectDevice = { device ->
                            viewModel.connectToDevice(device)
                        },
                        onConnectManualIp = { ip, platform ->
                            viewModel.connectByManualIp(ip, platform)
                        },
                        noRemoteService = noRemoteService,
                        onDismissNoRemoteService = { viewModel.dismissNoRemoteService() },
                        onBack = {
                            viewModel.stopDiscovery()
                            navController.popBackStack()
                        }
                    )
                }

                composable(NavRoutes.ROUTE_CONTROL) {
                    when (activeMode) {
                        ControlMode.CLASSIC_REMOTE -> ClassicRemoteScreen(
                            connectionState = connectionState,
                            activeMode = activeMode,
                            onSelectMode = { viewModel.selectMode(it) },
                            onCommand = { cmd, heavy -> viewModel.sendCommand(cmd, heavy) },
                            onRepeat = { viewModel.sendRepeatCommand(it) },
                            onLongPressCommand = { viewModel.longPressCommand(it) },
                            onOpenDiscovery = { navController.navigate(NavRoutes.ROUTE_DISCOVERY) },
                            onOpenKeyboard = { viewModel.openTextInputSheet() },
                            onOpenVoice = { viewModel.openVoiceDialog() },
                            onBackHome = { navController.popBackStack() }
                        )
                        ControlMode.TOUCHPAD -> TouchpadScreen(
                            connectionState = connectionState,
                            activeMode = activeMode,
                            pointerMode = touchpadPointerMode,
                            onSelectMode = { viewModel.selectMode(it) },
                            onSelectPointerMode = { viewModel.setTouchpadPointerMode(it) },
                            onMove = { dx, dy, holding -> viewModel.onTouchpadMove(dx, dy, holding) },
                            onTap = { viewModel.onTouchpadTap() },
                            onDoubleTap = { viewModel.onTouchpadDoubleTap() },
                            onLongPress = { viewModel.onTouchpadLongPress() },
                            onTwoFingerScroll = { dx, dy -> viewModel.onTouchpadTwoFingerScroll(dx, dy) },
                            onGestureStart = { viewModel.onTouchpadGestureStart() },
                            onCommand = { cmd -> viewModel.sendCommand(cmd) },
                            onOpenDiscovery = { navController.navigate(NavRoutes.ROUTE_DISCOVERY) },
                            onOpenKeyboard = { viewModel.openTextInputSheet() },
                            onBackHome = { navController.popBackStack() }
                        )
                    }
                }

                composable(NavRoutes.ROUTE_SETTINGS) {
                    SettingsScreen(
                        settings = settings,
                        savedTvs = savedTvs,
                        onUpdateSettings = { viewModel.updateSettings(it) },
                        onDeleteSavedTv = { viewModel.removeSavedTv(it) },
                        savedMac = { viewModel.savedMac(it) },
                        onSetMac = { tv, text -> viewModel.setSavedMac(tv, text) },
                        onResetSettings = { viewModel.resetAllSettings() },
                        updateState = updateState,
                        onCheckUpdates = { viewModel.checkForUpdates() },
                        onDownloadUpdate = { viewModel.downloadUpdate(it) },
                        onInstallUpdate = installUpdate,
                        onBack = { navController.popBackStack() }
                    )
                }
            }

            // Запуск из виджета: сразу открываем классический пульт (после того как NavHost собран)
            LaunchedEffect(openRemoteSignal) {
                if (openRemoteSignal > 0) {
                    viewModel.selectDefaultMode()
                    if (connectionState is ConnectionState.Disconnected || connectionState is ConnectionState.Error) {
                        viewModel.retryConnection()
                    }
                    navController.navigate(NavRoutes.ROUTE_CONTROL) {
                        launchSingleTop = true
                        popUpTo(NavRoutes.ROUTE_HOME)
                    }
                }
            }
        }

        // Global Pairing Dialog (PIN or TV screen prompt)
        val pairing = connectionState as? ConnectionState.PairingRequired
        if (pairing != null) {
            PairingDialog(
                state = pairing,
                onSubmitPin = { viewModel.submitPairingPin(it) },
                onCancel = { viewModel.disconnect() }
            )
        }

        val shownUpdateVersion = when (val u = updateState) {
            is UpdateState.Available -> u.info.version
            is UpdateState.Downloading -> u.info.version
            is UpdateState.Ready -> u.info.version
            else -> null
        }
        if (shownUpdateVersion != null && shownUpdateVersion != dismissedUpdate) {
            UpdateDialog(
                state = updateState,
                currentVersion = BuildConfig.VERSION_NAME,
                onDownload = { viewModel.downloadUpdate(it) },
                onInstall = installUpdate,
                onLater = { viewModel.dismissUpdate(it) }
            )
        }

        if (showTextSheet) {
            TextInputBottomSheet(
                onDismiss = { viewModel.closeTextInputSheet() },
                onSendText = { viewModel.sendTextToTv(it) },
                onBackspace = { viewModel.sendBackspaceToTv() },
                onEnter = { viewModel.sendEnterToTv() }
            )
        }

        if (showVoiceDialog) {
            val connectedCaps = (connectionState as? ConnectionState.Connected)?.capabilities
            VoiceControlDialog(
                voiceState = voiceState,
                supportsTvAssistKey = connectedCaps?.supportsVoiceAssistKey ?: true,
                limitationNote = connectedCaps?.voiceLimitationNote,
                isPhoneRecognitionAvailable = viewModel.isVoiceAvailable,
                onDismiss = { viewModel.closeVoiceDialog() },
                onTriggerTvMic = { viewModel.triggerTvVoiceAssist() },
                onStartPhoneDictation = { lang -> viewModel.startPhoneVoiceDictation(lang) },
                onSendTranscript = { viewModel.sendVoiceTranscriptToTv(it) }
            )
        }
    }
}
