package com.example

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
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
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
import com.example.ui.screens.TouchpadScreen
import com.example.ui.theme.LazybonesTheme

object NavRoutes {
    const val ROUTE_HOME = "home"
    const val ROUTE_DISCOVERY = "discovery"
    const val ROUTE_CONTROL = "control"
    const val ROUTE_SETTINGS = "settings"
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        setContent {
            LazybonesRoot()
        }
    }
}

@Composable
fun LazybonesRoot(viewModel: RemoteViewModel = viewModel()) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val connectionState by viewModel.connectionState.collectAsStateWithLifecycle()
    val savedTvs by viewModel.savedTvs.collectAsStateWithLifecycle()
    val discoveredDevices by viewModel.discoveredDevices.collectAsStateWithLifecycle()
    val isScanning by viewModel.isScanning.collectAsStateWithLifecycle()
    val scanMessage by viewModel.scanMessage.collectAsStateWithLifecycle()
    val activeMode by viewModel.activeMode.collectAsStateWithLifecycle()
    val touchpadPointerMode by viewModel.touchpadPointerMode.collectAsStateWithLifecycle()
    val showTextSheet by viewModel.showTextInputSheet.collectAsStateWithLifecycle()
    val showVoiceDialog by viewModel.showVoiceDialog.collectAsStateWithLifecycle()
    val voiceState by viewModel.voiceState.collectAsStateWithLifecycle()

    val navController = rememberNavController()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(Unit) {
        viewModel.uiMessages.collect { message ->
            snackbarHostState.showSnackbar(message)
        }
    }

    // Automatically open control mode after connecting from Discovery screen
    LaunchedEffect(connectionState) {
        if (connectionState is ConnectionState.Connected &&
            navController.currentDestination?.route == NavRoutes.ROUTE_DISCOVERY
        ) {
            navController.navigate(NavRoutes.ROUTE_CONTROL) {
                popUpTo(NavRoutes.ROUTE_HOME)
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
                    HomeScreen(
                        connectionState = connectionState,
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
                    DiscoveryScreen(
                        discoveredDevices = discoveredDevices,
                        isScanning = isScanning,
                        scanMessage = scanMessage,
                        connectionState = connectionState,
                        onStartScan = { viewModel.startDiscovery() },
                        onConnectDevice = { device ->
                            viewModel.connectToDevice(device)
                        },
                        onConnectManualIp = { ip, platform ->
                            viewModel.connectByManualIp(ip, platform)
                        },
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
                            onOpenDiscovery = { navController.navigate(NavRoutes.ROUTE_DISCOVERY) },
                            onOpenKeyboard = { viewModel.openTextInputSheet() },
                            onOpenVoice = { viewModel.openVoiceDialog() },
                            onBackHome = { navController.popBackStack() }
                        )
                        ControlMode.TOUCHPAD -> TouchpadScreen(
                            connectionState = connectionState,
                            activeMode = activeMode,
                            pointerMode = touchpadPointerMode,
                            settings = settings,
                            onSelectMode = { viewModel.selectMode(it) },
                            onSelectPointerMode = { viewModel.setTouchpadPointerMode(it) },
                            onMove = { dx, dy, holding -> viewModel.onTouchpadMove(dx, dy, holding) },
                            onTap = { viewModel.onTouchpadTap() },
                            onDoubleTap = { viewModel.onTouchpadDoubleTap() },
                            onTwoFingerScroll = { dx, dy -> viewModel.onTouchpadTwoFingerScroll(dx, dy) },
                            onCalibrate = { viewModel.resetTouchpadCalibration() },
                            onCommand = { cmd -> viewModel.sendCommand(cmd) },
                            onUpdateSettings = { viewModel.updateSettings(it) },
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
                        onResetSettings = { viewModel.resetAllSettings() },
                        onBack = { navController.popBackStack() }
                    )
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
