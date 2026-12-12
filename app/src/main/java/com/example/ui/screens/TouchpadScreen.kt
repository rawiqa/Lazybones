package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.VolumeDown
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.core.model.AppSettings
import com.example.core.model.ConnectionState
import com.example.core.model.ControlMode
import com.example.core.model.RemoteCommand
import com.example.core.model.TouchpadPointerMode
import com.example.ui.components.ConnectionStatusBadge
import com.example.ui.components.ModeSwitcherBar
import com.example.ui.components.RemoteTactileButton
import com.example.ui.theme.WarmAmber
import kotlin.math.abs

@Composable
fun TouchpadScreen(
    connectionState: ConnectionState,
    activeMode: ControlMode,
    pointerMode: TouchpadPointerMode,
    settings: AppSettings,
    onSelectMode: (ControlMode) -> Unit,
    onSelectPointerMode: (TouchpadPointerMode) -> Unit,
    onMove: (Float, Float, Boolean) -> Unit,
    onTap: () -> Unit,
    onDoubleTap: () -> Unit,
    onTwoFingerScroll: (Float, Float) -> Unit,
    onCalibrate: () -> Unit,
    onCommand: (RemoteCommand) -> Unit,
    onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit,
    onOpenDiscovery: () -> Unit,
    onOpenKeyboard: () -> Unit,
    onBackHome: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBackHome)

    var showTuning by remember { mutableStateOf(false) }
    var activeTouchPoint by remember { mutableStateOf<Offset?>(null) }
    var isHoldingDrag by remember { mutableStateOf(false) }

    val connected = connectionState as? ConnectionState.Connected
    val supportsCursor = connected?.capabilities?.supportsHardwareCursor == true

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 600.dp)
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                IconButton(
                    onClick = onBackHome,
                    modifier = Modifier.testTag("touchpad_back_home_button")
                ) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "На главную")
                }
                ConnectionStatusBadge(
                    state = connectionState,
                    onClick = onOpenDiscovery,
                    modifier = Modifier.weight(1f)
                )
                IconButton(
                    onClick = { showTuning = !showTuning },
                    modifier = Modifier.testTag("touchpad_tuning_toggle")
                ) {
                    Icon(Icons.Default.Tune, contentDescription = "Настройки тачпада")
                }
                IconButton(onClick = onOpenKeyboard) {
                    Icon(Icons.Default.Keyboard, contentDescription = "Клавиатура", tint = MaterialTheme.colorScheme.primary)
                }
            }

            ModeSwitcherBar(activeMode = activeMode, onSelectMode = onSelectMode)

            // Pointer Mode Switcher (Hardware Cursor vs Focus Navigation)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilterChip(
                    selected = pointerMode == TouchpadPointerMode.HARDWARE_CURSOR,
                    onClick = { onSelectPointerMode(TouchpadPointerMode.HARDWARE_CURSOR) },
                    label = { Text("Курсор", maxLines = 1) },
                    enabled = supportsCursor || connected == null,
                    modifier = Modifier.testTag("touchpad_mode_cursor_chip")
                )
                FilterChip(
                    selected = pointerMode == TouchpadPointerMode.FOCUS_NAVIGATION,
                    onClick = { onSelectPointerMode(TouchpadPointerMode.FOCUS_NAVIGATION) },
                    label = { Text("Навигация фокусом", maxLines = 1) },
                    modifier = Modifier.testTag("touchpad_mode_focus_chip")
                )
                Spacer(Modifier.weight(1f))
                TextButton(onClick = onCalibrate) {
                    Text("Сброс")
                }
            }

            if (connected != null && !supportsCursor) {
                Text(
                    text = "Авторежим фокуса: протокол ${connected.device.platform.displayName} управляется навигационными командами.",
                    style = MaterialTheme.typography.labelMedium,
                    color = WarmAmber
                )
            }

            // Expandable Sensitivity / Inversion Tuning Card
            AnimatedVisibility(visible = showTuning) {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Чувствительность", style = MaterialTheme.typography.bodyMedium)
                            Text(String.format("%.2f", settings.touchpadSensitivity), style = MaterialTheme.typography.labelMedium)
                        }
                        Slider(
                            value = settings.touchpadSensitivity,
                            onValueChange = { v -> onUpdateSettings { it.copy(touchpadSensitivity = v) } },
                            valueRange = 0.5f..2.8f
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Скорость курсора", style = MaterialTheme.typography.bodyMedium)
                            Text(String.format("%.2f", settings.touchpadSpeed), style = MaterialTheme.typography.labelMedium)
                        }
                        Slider(
                            value = settings.touchpadSpeed,
                            onValueChange = { v -> onUpdateSettings { it.copy(touchpadSpeed = v) } },
                            valueRange = 0.5f..2.8f
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Инверсия направления", style = MaterialTheme.typography.bodyMedium)
                            Switch(
                                checked = settings.touchpadInvertDirection,
                                onCheckedChange = { inv -> onUpdateSettings { it.copy(touchpadInvertDirection = inv) } }
                            )
                        }
                    }
                }
            }

            // Expansive Laptop-Grade Touchpad Surface
            var lastTapUpTime by remember { mutableStateOf(0L) }

            Surface(
                shape = RoundedCornerShape(28.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(
                    1.5.dp,
                    if (isHoldingDrag) WarmAmber else MaterialTheme.colorScheme.outline
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .testTag("touchpad_surface")
                    .clip(RoundedCornerShape(28.dp))
                    .pointerInput(pointerMode, settings) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            val downTime = System.currentTimeMillis()
                            var movedDistance = 0f
                            var longPressTriggered = false
                            var twoFingerDetected = false
                            activeTouchPoint = down.position

                            while (true) {
                                val event = awaitPointerEvent(PointerEventPass.Main)
                                val activePointers = event.changes.filter { it.pressed }
                                if (activePointers.isEmpty()) break

                                activeTouchPoint = activePointers.first().position

                                if (activePointers.size >= 2) {
                                    twoFingerDetected = true
                                    val avgDelta = activePointers
                                        .map { it.positionChange() }
                                        .fold(Offset.Zero) { acc, d -> acc + d } / activePointers.size.toFloat()
                                    if (abs(avgDelta.x) > 0.3f || abs(avgDelta.y) > 0.3f) {
                                        onTwoFingerScroll(avgDelta.x, avgDelta.y)
                                    }
                                    activePointers.forEach { it.consume() }
                                } else {
                                    val change = activePointers.first()
                                    val delta = change.positionChange()
                                    val stepDist = delta.getDistance()
                                    movedDistance += stepDist

                                    val elapsed = System.currentTimeMillis() - downTime
                                    if (!longPressTriggered && elapsed > 430L && movedDistance < 14f) {
                                        longPressTriggered = true
                                        isHoldingDrag = true
                                    }

                                    if (abs(delta.x) > 0.25f || abs(delta.y) > 0.25f) {
                                        onMove(delta.x, delta.y, isHoldingDrag)
                                    }
                                    change.consume()
                                }
                            }

                            activeTouchPoint = null
                            isHoldingDrag = false

                            val upTime = System.currentTimeMillis()
                            val tapDuration = upTime - downTime
                            if (!twoFingerDetected && !longPressTriggered && movedDistance < 16f && tapDuration < 320L) {
                                if (upTime - lastTapUpTime < 280L) {
                                    lastTapUpTime = 0L
                                    onDoubleTap()
                                } else {
                                    lastTapUpTime = upTime
                                    onTap()
                                }
                            }
                        }
                    }
            ) {
                Box(modifier = Modifier.fillMaxSize()) {
                    val gridColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)
                    val glowColor = if (isHoldingDrag) WarmAmber else MaterialTheme.colorScheme.primary

                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val step = 42.dp.toPx()
                        var x = step
                        while (x < size.width) {
                            var y = step
                            while (y < size.height) {
                                drawCircle(color = gridColor, radius = 2.2f, center = Offset(x, y))
                                y += step
                            }
                            x += step
                        }

                        activeTouchPoint?.let { touch ->
                            drawCircle(
                                brush = Brush.radialGradient(
                                    colors = listOf(glowColor.copy(alpha = 0.35f), glowColor.copy(alpha = 0f)),
                                    center = touch,
                                    radius = 120f
                                ),
                                radius = 120f,
                                center = touch
                            )
                            drawCircle(color = glowColor, radius = 14f, center = touch)
                        }
                    }

                    Column(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.TouchApp,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f),
                            modifier = Modifier.size(38.dp)
                        )
                        Text(
                            text = if (isHoldingDrag) "Режим удержания (перетаскивание)" else "Сенсорная панель",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                        )
                        Text(
                            text = "1 палец — курсор · Тап — клик · 2× тап — двойной клик · 2 пальца — прокрутка",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
                        )
                    }
                }
            }

            // Bottom Functional Buttons: Home, Back, OK, Menu
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                RemoteTactileButton(
                    onClick = { onCommand(RemoteCommand.BACK) },
                    testTag = "touchpad_btn_back",
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp)
                ) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Назад")
                }
                RemoteTactileButton(
                    onClick = { onCommand(RemoteCommand.OK) },
                    testTag = "touchpad_btn_ok",
                    accentGlow = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .weight(1.3f)
                        .height(50.dp)
                ) {
                    Text("OK", style = MaterialTheme.typography.titleMedium)
                }
                RemoteTactileButton(
                    onClick = { onCommand(RemoteCommand.HOME) },
                    testTag = "touchpad_btn_home",
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp)
                ) {
                    Icon(Icons.Default.Home, contentDescription = "Домой")
                }
                RemoteTactileButton(
                    onClick = { onCommand(RemoteCommand.MENU) },
                    testTag = "touchpad_btn_menu",
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp)
                ) {
                    Icon(Icons.Default.Menu, contentDescription = "Меню")
                }
            }

            // Bottom Audio Bar: Vol -, Mute, Vol +
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                RemoteTactileButton(
                    onClick = { onCommand(RemoteCommand.VOL_DOWN) },
                    testTag = "touchpad_btn_vol_down",
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.VolumeDown, contentDescription = "Громкость -", modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Vol -", style = MaterialTheme.typography.labelLarge)
                    }
                }
                RemoteTactileButton(
                    onClick = { onCommand(RemoteCommand.MUTE) },
                    testTag = "touchpad_btn_mute",
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                ) {
                    Icon(Icons.AutoMirrored.Filled.VolumeOff, contentDescription = "Без звука", modifier = Modifier.size(20.dp))
                }
                RemoteTactileButton(
                    onClick = { onCommand(RemoteCommand.VOL_UP) },
                    testTag = "touchpad_btn_vol_up",
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.AutoMirrored.Filled.VolumeUp, contentDescription = "Громкость +", modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Vol +", style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }
    }
}
