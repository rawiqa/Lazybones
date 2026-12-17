package com.example.ui.components

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Dialpad
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.core.model.ConnectionState
import com.example.core.model.ControlMode
import com.example.sensors.VoiceRecognitionState
import com.example.ui.theme.EmeraldOk

@Composable
fun RemoteTactileButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    testTag: String,
    shape: Shape = RoundedCornerShape(18.dp),
    containerColor: Color = MaterialTheme.colorScheme.surfaceVariant,
    contentColor: Color = MaterialTheme.colorScheme.onSurface,
    accentGlow: Color? = null,
    borderColor: Color = MaterialTheme.colorScheme.outline.copy(alpha = 0.65f),
    enabled: Boolean = true,
    /** Пока кнопка зажата — вызывается повторно (стрелки, громкость, перемотка). */
    onRepeat: (() -> Unit)? = null,
    /** Один раз при долгом нажатии (удержание OK). */
    onLongPress: (() -> Unit)? = null,
    content: @Composable () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val currentRepeat by androidx.compose.runtime.rememberUpdatedState(onRepeat)
    val currentLongPress by androidx.compose.runtime.rememberUpdatedState(onLongPress)
    var holdFired by remember { androidx.compose.runtime.mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(isPressed, enabled) {
        if (!isPressed || !enabled) return@LaunchedEffect
        holdFired = false
        if (currentLongPress != null) {
            kotlinx.coroutines.delay(500)
            holdFired = true
            currentLongPress?.invoke()
        } else if (currentRepeat != null) {
            kotlinx.coroutines.delay(420)
            holdFired = true
            while (true) {
                currentRepeat?.invoke()
                kotlinx.coroutines.delay(120)
            }
        }
    }
    val scale by animateFloatAsState(
        targetValue = if (isPressed && enabled) 0.93f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessHigh),
        label = "tactileScale"
    )
    val bgColor by animateColorAsState(
        targetValue = if (isPressed && enabled) {
            (accentGlow ?: MaterialTheme.colorScheme.primary).copy(alpha = 0.24f)
        } else {
            containerColor
        },
        label = "tactileBg"
    )
    val resolvedBorder = if (isPressed && enabled) {
        accentGlow ?: MaterialTheme.colorScheme.primary
    } else {
        borderColor
    }

    Surface(
        modifier = modifier
            .scale(scale)
            .minimumInteractiveComponentSize()
            .testTag(testTag)
            .clip(shape)
            .clickable(
                interactionSource = interactionSource,
                indication = androidx.compose.material3.ripple(color = accentGlow ?: MaterialTheme.colorScheme.primary),
                enabled = enabled,
                onClick = {
                    // После удержания отпускание кнопки не должно слать ещё и обычное нажатие
                    if (holdFired) holdFired = false else onClick()
                }
            ),
        shape = shape,
        color = bgColor,
        contentColor = if (enabled) contentColor else contentColor.copy(alpha = 0.4f),
        border = BorderStroke(1.dp, resolvedBorder)
    ) {
        Box(contentAlignment = Alignment.Center) {
            content()
        }
    }
}

@Composable
fun ConnectionStatusBadge(
    state: ConnectionState,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null
) {
    val (dotColor, label, subLabel) = when (state) {
        is ConnectionState.Connected -> Triple(
            EmeraldOk,
            state.device.name,
            "${state.device.platform.displayName} · ${state.device.ipAddress}"
        )
        is ConnectionState.Connecting -> Triple(
            MaterialTheme.colorScheme.secondary,
            "Подключение…",
            state.device.name
        )
        is ConnectionState.PairingRequired -> Triple(
            MaterialTheme.colorScheme.secondary,
            "Требуется подтверждение",
            state.device.name
        )
        is ConnectionState.Reconnecting -> Triple(
            MaterialTheme.colorScheme.secondary,
            "Переподключение (${state.attempt}/3)…",
            state.device.name
        )
        is ConnectionState.NoWifi -> Triple(
            MaterialTheme.colorScheme.error,
            "Нет Wi-Fi",
            "Подключитесь к локальной сети"
        )
        is ConnectionState.Error -> Triple(
            MaterialTheme.colorScheme.error,
            "Ошибка соединения",
            state.message
        )
        ConnectionState.Disconnected -> Triple(
            MaterialTheme.colorScheme.onSurfaceVariant,
            "Не подключено",
            "Нажмите для выбора ТВ"
        )
    }

    val clickableMod = if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier

    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .then(clickableMod),
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .clip(CircleShape)
                    .background(dotColor)
            )
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subLabel,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (state is ConnectionState.NoWifi) {
                Icon(
                    imageVector = Icons.Default.WifiOff,
                    contentDescription = "Нет Wi-Fi",
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(18.dp)
                )
            } else {
                Icon(
                    imageVector = Icons.Default.Tv,
                    contentDescription = "Телевизор",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
fun ModeSwitcherBar(
    activeMode: ControlMode,
    onSelectMode: (ControlMode) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.7f))
    ) {
        Row(
            modifier = Modifier.padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            ModePillItem(
                label = "Пульт",
                icon = Icons.Default.Dialpad,
                selected = activeMode == ControlMode.CLASSIC_REMOTE,
                testTag = "mode_tab_classic",
                onClick = { onSelectMode(ControlMode.CLASSIC_REMOTE) },
                modifier = Modifier.weight(1f)
            )
            ModePillItem(
                label = "Тачпад",
                icon = Icons.Default.TouchApp,
                selected = activeMode == ControlMode.TOUCHPAD,
                testTag = "mode_tab_touchpad",
                onClick = { onSelectMode(ControlMode.TOUCHPAD) },
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun ModePillItem(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val bg by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
        label = "pillBg"
    )
    val fg by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
        label = "pillFg"
    )

    Row(
        modifier = modifier
            .height(48.dp)
            .testTag(testTag)
            .clip(RoundedCornerShape(16.dp))
            .background(bg)
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = fg,
            modifier = Modifier.size(18.dp)
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = fg,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun PairingDialog(
    state: ConnectionState.PairingRequired,
    onSubmitPin: (String) -> Unit,
    onCancel: () -> Unit
) {
    var pin by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onCancel,
        containerColor = MaterialTheme.colorScheme.surface,
        title = {
            Text(
                text = "Сопряжение с ТВ",
                style = MaterialTheme.typography.headlineSmall
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = state.promptMessage,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (state.requiresPinInput) {
                    OutlinedTextField(
                        value = pin,
                        onValueChange = { input ->
                            if (input.length <= 6) {
                                pin = input.uppercase().filter { it in '0'..'9' || it in 'A'..'F' }
                            }
                        },
                        label = { Text("6-значный код (0-9, A-F)") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("pairing_pin_input"),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(
                            onDone = { if (pin.length == 6) onSubmitPin(pin) }
                        )
                    )
                }
            }
        },
        confirmButton = {
            if (state.requiresPinInput) {
                Button(
                    onClick = { onSubmitPin(pin) },
                    enabled = pin.length == 6,
                    modifier = Modifier.testTag("pairing_submit_button")
                ) {
                    Text("Подтвердить")
                }
            } else {
                TextButton(onClick = onCancel) {
                    Text("Скрыть")
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = onCancel,
                modifier = Modifier.testTag("pairing_cancel_button")
            ) {
                Text("Отмена")
            }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TextInputBottomSheet(
    onDismiss: () -> Unit,
    onSendText: (String) -> Unit,
    onBackspace: () -> Unit,
    onEnter: () -> Unit
) {
    var text by remember { mutableStateOf("") }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.Keyboard,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = "Ввод текста на ТВ (RU / EN)",
                        style = MaterialTheme.typography.titleLarge
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Default.Close, contentDescription = "Закрыть")
                }
            }

            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                placeholder = { Text("Введите запрос или URL…") },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("tv_text_input_field"),
                singleLine = false,
                maxLines = 3,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(
                    onSend = {
                        if (text.isNotEmpty()) {
                            onSendText(text)
                            text = ""
                        }
                    }
                )
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onBackspace,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("tv_text_backspace_button")
                ) {
                    Icon(Icons.AutoMirrored.Filled.Backspace, contentDescription = "Удалить", modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Удалить")
                }
                OutlinedButton(
                    onClick = onEnter,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("tv_text_enter_button")
                ) {
                    Text("Enter / Поиск")
                }
                Button(
                    onClick = {
                        if (text.isNotEmpty()) {
                            onSendText(text)
                            text = ""
                        }
                    },
                    enabled = text.isNotEmpty(),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("tv_text_send_button")
                ) {
                    Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Отправить", modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Отправить")
                }
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
fun VoiceControlDialog(
    voiceState: VoiceRecognitionState,
    supportsTvAssistKey: Boolean,
    limitationNote: String?,
    isPhoneRecognitionAvailable: Boolean,
    onDismiss: () -> Unit,
    onTriggerTvMic: () -> Unit,
    onStartPhoneDictation: (String) -> Unit,
    onSendTranscript: (String) -> Unit
) {
    val context = LocalContext.current
    var hasAudioPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var selectedLang by remember { mutableStateOf("ru-RU") }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasAudioPermission = granted
        if (granted) {
            onStartPhoneDictation(selectedLang)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Mic, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(8.dp))
                Text("Голосовое управление", style = MaterialTheme.typography.headlineSmall)
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (!limitationNote.isNullOrBlank()) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text(
                            text = limitationNote,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }

                if (supportsTvAssistKey) {
                    Button(
                        onClick = onTriggerTvMic,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("voice_trigger_tv_button"),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        )
                    ) {
                        Text("Активировать микрофон на ТВ")
                    }
                }

                if (isPhoneRecognitionAvailable) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = { selectedLang = "ru-RU" },
                            modifier = Modifier.weight(1f),
                            border = BorderStroke(
                                1.dp,
                                if (selectedLang == "ru-RU") MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
                            )
                        ) {
                            Text("Русский", fontWeight = if (selectedLang == "ru-RU") FontWeight.Bold else FontWeight.Normal)
                        }
                        OutlinedButton(
                            onClick = { selectedLang = "en-US" },
                            modifier = Modifier.weight(1f),
                            border = BorderStroke(
                                1.dp,
                                if (selectedLang == "en-US") MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
                            )
                        ) {
                            Text("English", fontWeight = if (selectedLang == "en-US") FontWeight.Bold else FontWeight.Normal)
                        }
                    }

                    OutlinedButton(
                        onClick = {
                            if (hasAudioPermission) {
                                onStartPhoneDictation(selectedLang)
                            } else {
                                permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("voice_dictate_phone_button")
                    ) {
                        Icon(Icons.Default.Mic, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            when (voiceState) {
                                is VoiceRecognitionState.Listening -> "Слушаю… говорите"
                                else -> "Надиктовать текст с телефона"
                            }
                        )
                    }
                }

                when (voiceState) {
                    is VoiceRecognitionState.Result -> {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(12.dp))
                        ) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("Распознано:", style = MaterialTheme.typography.labelMedium)
                                Text(voiceState.text, style = MaterialTheme.typography.bodyLarge)
                                Button(
                                    onClick = { onSendTranscript(voiceState.text) },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text("Отправить на ТВ")
                                }
                            }
                        }
                    }
                    is VoiceRecognitionState.Error -> {
                        Text(
                            text = voiceState.message,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                    else -> Unit
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Закрыть")
            }
        }
    )
}
