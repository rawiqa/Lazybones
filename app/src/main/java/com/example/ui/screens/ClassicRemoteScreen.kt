package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Dialpad
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.FastRewind
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.VolumeDown
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.core.model.ConnectionState
import com.example.core.model.ControlMode
import com.example.core.model.RemoteCommand
import com.example.ui.components.ConnectionStatusBadge
import com.example.ui.components.ModeSwitcherBar
import com.example.ui.components.RemoteTactileButton
import com.example.ui.theme.CoralRed

@Composable
fun ClassicRemoteScreen(
    connectionState: ConnectionState,
    activeMode: ControlMode,
    onSelectMode: (ControlMode) -> Unit,
    onCommand: (RemoteCommand, Boolean) -> Unit,
    onRepeat: (RemoteCommand) -> Unit,
    onLongPressCommand: (RemoteCommand) -> Unit,
    onOpenDiscovery: () -> Unit,
    onOpenKeyboard: () -> Unit,
    onOpenVoice: () -> Unit,
    onBackHome: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBackHome)

    var showNumpad by remember { mutableStateOf(false) }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 560.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Top bar with Back + Status Pill + Keyboard
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                IconButton(
                    onClick = onBackHome,
                    modifier = Modifier.testTag("remote_back_home_button")
                ) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "На главную")
                }
                ConnectionStatusBadge(
                    state = connectionState,
                    onClick = onOpenDiscovery,
                    modifier = Modifier.weight(1f)
                )
                IconButton(
                    onClick = onOpenKeyboard,
                    modifier = Modifier.testTag("remote_open_keyboard_button")
                ) {
                    Icon(
                        Icons.Default.Keyboard,
                        contentDescription = "Клавиатура",
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }

            ModeSwitcherBar(activeMode = activeMode, onSelectMode = onSelectMode)

            // Top Power / Settings / Menu / Mic row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                RemoteTactileButton(
                    onClick = { onCommand(RemoteCommand.POWER, true) },
                    testTag = "btn_power",
                    shape = CircleShape,
                    accentGlow = CoralRed,
                    borderColor = CoralRed.copy(alpha = 0.55f),
                    contentColor = CoralRed,
                    modifier = Modifier
                        .weight(1f)
                        .height(52.dp)
                ) {
                    Icon(Icons.Default.PowerSettingsNew, contentDescription = "Питание")
                }
                RemoteTactileButton(
                    onClick = { onCommand(RemoteCommand.SETTINGS, false) },
                    testTag = "btn_settings",
                    modifier = Modifier
                        .weight(1f)
                        .height(52.dp)
                ) {
                    Icon(Icons.Default.Settings, contentDescription = "Настройки ТВ")
                }
                RemoteTactileButton(
                    onClick = { onCommand(RemoteCommand.MENU, false) },
                    testTag = "btn_menu",
                    modifier = Modifier
                        .weight(1f)
                        .height(52.dp)
                ) {
                    Icon(Icons.Default.Menu, contentDescription = "Меню")
                }
                RemoteTactileButton(
                    onClick = onOpenVoice,
                    testTag = "btn_mic",
                    accentGlow = MaterialTheme.colorScheme.secondary,
                    contentColor = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier
                        .weight(1f)
                        .height(52.dp)
                ) {
                    Icon(Icons.Default.Mic, contentDescription = "Микрофон")
                }
            }

            // Central Ergonomic Circular D-Pad
            CircularDpadCluster(
                onUp = { onCommand(RemoteCommand.UP, false) },
                onDown = { onCommand(RemoteCommand.DOWN, false) },
                onLeft = { onCommand(RemoteCommand.LEFT, false) },
                onRight = { onCommand(RemoteCommand.RIGHT, false) },
                onOk = { onCommand(RemoteCommand.OK, true) },
                onOkLongPress = { onLongPressCommand(RemoteCommand.OK) },
                onRepeat = onRepeat
            )

            // Back / Home / Return / Numpad Toggle Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                RemoteTactileButton(
                    onClick = { onCommand(RemoteCommand.BACK, false) },
                    testTag = "btn_back",
                    modifier = Modifier
                        .weight(1f)
                        .height(54.dp)
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Назад", modifier = Modifier.size(20.dp))
                        Text("Назад", style = MaterialTheme.typography.labelSmall)
                    }
                }
                RemoteTactileButton(
                    onClick = { onCommand(RemoteCommand.HOME, true) },
                    testTag = "btn_home",
                    accentGlow = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .weight(1f)
                        .height(54.dp)
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Default.Home, contentDescription = "Домой", modifier = Modifier.size(20.dp))
                        Text("Домой", style = MaterialTheme.typography.labelSmall)
                    }
                }
                RemoteTactileButton(
                    onClick = { onCommand(RemoteCommand.RETURN_PREV, false) },
                    testTag = "btn_return",
                    modifier = Modifier
                        .weight(1f)
                        .height(54.dp)
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Default.History, contentDescription = "Возврат", modifier = Modifier.size(20.dp))
                        Text("Возврат", style = MaterialTheme.typography.labelSmall)
                    }
                }
                RemoteTactileButton(
                    onClick = { showNumpad = !showNumpad },
                    testTag = "btn_toggle_numpad",
                    containerColor = if (showNumpad) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                    contentColor = if (showNumpad) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier
                        .weight(1f)
                        .height(54.dp)
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Default.Dialpad, contentDescription = "Цифры 0-9", modifier = Modifier.size(20.dp))
                        Text("0–9", style = MaterialTheme.typography.labelSmall)
                    }
                }
            }

            // Expandable 0-9 Numeric Keypad
            AnimatedVisibility(visible = showNumpad) {
                NumericKeypadPanel(
                    onDigit = { cmd -> onCommand(cmd, false) },
                    onDel = { onCommand(RemoteCommand.DEL, false) },
                    onEnter = { onCommand(RemoteCommand.ENTER, true) }
                )
            }

            // Volume & Channel Rockers + Center Mute
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Volume Rocker Pillar
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier.weight(1f)
                ) {
                    Column(
                        modifier = Modifier.padding(6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        RemoteTactileButton(
                            onClick = { onCommand(RemoteCommand.VOL_UP, false) },
                            onRepeat = { onRepeat(RemoteCommand.VOL_UP) },
                            testTag = "btn_vol_up",
                            shape = RoundedCornerShape(18.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(54.dp)
                        ) {
                            Icon(Icons.AutoMirrored.Filled.VolumeUp, contentDescription = "Громкость +")
                        }
                        Text("VOL", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        RemoteTactileButton(
                            onClick = { onCommand(RemoteCommand.VOL_DOWN, false) },
                            onRepeat = { onRepeat(RemoteCommand.VOL_DOWN) },
                            testTag = "btn_vol_down",
                            shape = RoundedCornerShape(18.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(54.dp)
                        ) {
                            Icon(Icons.Default.VolumeDown, contentDescription = "Громкость -")
                        }
                    }
                }

                // Center Mute + Quick Keyboard
                Column(
                    modifier = Modifier.weight(0.9f),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    RemoteTactileButton(
                        onClick = { onCommand(RemoteCommand.MUTE, true) },
                        testTag = "btn_mute",
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(64.dp)
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(Icons.AutoMirrored.Filled.VolumeOff, contentDescription = "Без звука")
                            Text("Mute", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                    RemoteTactileButton(
                        onClick = onOpenKeyboard,
                        testTag = "btn_text_input_pill",
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(60.dp)
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(Icons.Default.Keyboard, contentDescription = "Текст")
                            Text("Текст", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }

                // Channel Rocker Pillar
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier.weight(1f)
                ) {
                    Column(
                        modifier = Modifier.padding(6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        RemoteTactileButton(
                            onClick = { onCommand(RemoteCommand.CH_UP, false) },
                            onRepeat = { onRepeat(RemoteCommand.CH_UP) },
                            testTag = "btn_ch_up",
                            shape = RoundedCornerShape(18.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(54.dp)
                        ) {
                            Icon(Icons.Default.Add, contentDescription = "Канал +")
                        }
                        Text("CH", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        RemoteTactileButton(
                            onClick = { onCommand(RemoteCommand.CH_DOWN, false) },
                            onRepeat = { onRepeat(RemoteCommand.CH_DOWN) },
                            testTag = "btn_ch_down",
                            shape = RoundedCornerShape(18.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(54.dp)
                        ) {
                            Icon(Icons.Default.Remove, contentDescription = "Канал -")
                        }
                    }
                }
            }

            // Media Transport Controls (Previous, Rewind, Play, Pause, Stop, FF, Next)
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.7f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        RemoteTactileButton(
                            onClick = { onCommand(RemoteCommand.PREVIOUS, false) },
                            testTag = "btn_media_prev",
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                        ) { Icon(Icons.Default.SkipPrevious, contentDescription = "Предыдущий") }
                        RemoteTactileButton(
                            onClick = { onCommand(RemoteCommand.REWIND, false) },
                            onRepeat = { onRepeat(RemoteCommand.REWIND) },
                            testTag = "btn_media_rew",
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                        ) { Icon(Icons.Default.FastRewind, contentDescription = "Перемотка назад") }
                        RemoteTactileButton(
                            onClick = { onCommand(RemoteCommand.FAST_FORWARD, false) },
                            onRepeat = { onRepeat(RemoteCommand.FAST_FORWARD) },
                            testTag = "btn_media_ff",
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                        ) { Icon(Icons.Default.FastForward, contentDescription = "Перемотка вперёд") }
                        RemoteTactileButton(
                            onClick = { onCommand(RemoteCommand.NEXT, false) },
                            testTag = "btn_media_next",
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                        ) { Icon(Icons.Default.SkipNext, contentDescription = "Следующий") }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        RemoteTactileButton(
                            onClick = { onCommand(RemoteCommand.PLAY, false) },
                            testTag = "btn_media_play",
                            accentGlow = MaterialTheme.colorScheme.primary,
                            modifier = Modifier
                                .weight(1f)
                                .height(50.dp)
                        ) { Icon(Icons.Default.PlayArrow, contentDescription = "Воспроизведение") }
                        RemoteTactileButton(
                            onClick = { onCommand(RemoteCommand.PAUSE, false) },
                            testTag = "btn_media_pause",
                            modifier = Modifier
                                .weight(1f)
                                .height(50.dp)
                        ) { Icon(Icons.Default.Pause, contentDescription = "Пауза") }
                        RemoteTactileButton(
                            onClick = { onCommand(RemoteCommand.STOP, false) },
                            testTag = "btn_media_stop",
                            modifier = Modifier
                                .weight(1f)
                                .height(50.dp)
                        ) { Icon(Icons.Default.Stop, contentDescription = "Стоп") }
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun CircularDpadCluster(
    onUp: () -> Unit,
    onDown: () -> Unit,
    onLeft: () -> Unit,
    onRight: () -> Unit,
    onOk: () -> Unit,
    onOkLongPress: () -> Unit,
    onRepeat: (RemoteCommand) -> Unit
) {
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier.size(228.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            MaterialTheme.colorScheme.surfaceVariant,
                            MaterialTheme.colorScheme.surface
                        )
                    )
                ),
            contentAlignment = Alignment.Center
        ) {
            RemoteTactileButton(
                onClick = onUp,
                onRepeat = { onRepeat(RemoteCommand.UP) },
                testTag = "btn_dpad_up",
                shape = CircleShape,
                containerColor = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 12.dp)
                    .size(56.dp)
            ) {
                Icon(Icons.Default.KeyboardArrowUp, contentDescription = "Вверх", modifier = Modifier.size(30.dp))
            }

            RemoteTactileButton(
                onClick = onDown,
                onRepeat = { onRepeat(RemoteCommand.DOWN) },
                testTag = "btn_dpad_down",
                shape = CircleShape,
                containerColor = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 12.dp)
                    .size(56.dp)
            ) {
                Icon(Icons.Default.KeyboardArrowDown, contentDescription = "Вниз", modifier = Modifier.size(30.dp))
            }

            RemoteTactileButton(
                onClick = onLeft,
                onRepeat = { onRepeat(RemoteCommand.LEFT) },
                testTag = "btn_dpad_left",
                shape = CircleShape,
                containerColor = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .padding(start = 12.dp)
                    .size(56.dp)
            ) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Влево", modifier = Modifier.size(30.dp))
            }

            RemoteTactileButton(
                onClick = onRight,
                onRepeat = { onRepeat(RemoteCommand.RIGHT) },
                testTag = "btn_dpad_right",
                shape = CircleShape,
                containerColor = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 12.dp)
                    .size(56.dp)
            ) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Вправо", modifier = Modifier.size(30.dp))
            }

            RemoteTactileButton(
                onClick = onOk,
                onLongPress = onOkLongPress,
                testTag = "btn_dpad_ok",
                shape = CircleShape,
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.primary,
                borderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.7f),
                accentGlow = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(76.dp)
            ) {
                Text(
                    text = "OK",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
private fun NumericKeypadPanel(
    onDigit: (RemoteCommand) -> Unit,
    onDel: () -> Unit,
    onEnter: () -> Unit
) {
    val rows = listOf(
        listOf("1" to RemoteCommand.DIGIT_1, "2" to RemoteCommand.DIGIT_2, "3" to RemoteCommand.DIGIT_3),
        listOf("4" to RemoteCommand.DIGIT_4, "5" to RemoteCommand.DIGIT_5, "6" to RemoteCommand.DIGIT_6),
        listOf("7" to RemoteCommand.DIGIT_7, "8" to RemoteCommand.DIGIT_8, "9" to RemoteCommand.DIGIT_9)
    )
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            rows.forEach { row ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    row.forEach { (label, cmd) ->
                        RemoteTactileButton(
                            onClick = { onDigit(cmd) },
                            testTag = "btn_digit_$label",
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                        ) {
                            Text(label, style = MaterialTheme.typography.titleLarge)
                        }
                    }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                RemoteTactileButton(
                    onClick = onDel,
                    testTag = "btn_numpad_del",
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                ) {
                    Text("DEL", style = MaterialTheme.typography.labelLarge)
                }
                RemoteTactileButton(
                    onClick = { onDigit(RemoteCommand.DIGIT_0) },
                    testTag = "btn_digit_0",
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                ) {
                    Text("0", style = MaterialTheme.typography.titleLarge)
                }
                RemoteTactileButton(
                    onClick = onEnter,
                    testTag = "btn_numpad_enter",
                    accentGlow = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                ) {
                    Text("ENTER", style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}
