package com.example.ui.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Security
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.BuildConfig
import com.example.core.model.AppSettings
import com.example.core.model.ControlMode
import com.example.core.model.TvDevice
import com.example.update.ReleaseInfo
import com.example.update.UpdateState
import com.example.ui.components.formatMb
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.ui.res.painterResource
import com.example.R

@Composable
fun SettingsScreen(
    settings: AppSettings,
    savedTvs: List<TvDevice>,
    onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit,
    onDeleteSavedTv: (String) -> Unit,
    savedMac: (TvDevice) -> String?,
    onSetMac: (TvDevice, String) -> Boolean,
    onResetSettings: () -> Unit,
    updateState: UpdateState,
    onCheckUpdates: () -> Unit,
    onDownloadUpdate: (ReleaseInfo) -> Unit,
    onInstallUpdate: (java.io.File) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    val hasMicPermission = ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.RECORD_AUDIO
    ) == PackageManager.PERMISSION_GRANTED

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 600.dp),
            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("settings_back_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Назад")
                    }
                    Spacer(Modifier.width(6.dp))
                    Text("Настройки", style = MaterialTheme.typography.headlineMedium)
                }
            }

            // Connection & Feedback
            item {
                SettingsSectionCard(title = "ПОДКЛЮЧЕНИЕ И ОТКЛИК") {
                    SettingsSwitchRow(
                        title = "Автоматическое подключение",
                        subtitle = "Переподключаться к последнему ТВ при запуске и восстановлении Wi-Fi",
                        checked = settings.autoReconnect,
                        testTag = "settings_auto_reconnect",
                        onCheckedChange = { v -> onUpdateSettings { it.copy(autoReconnect = v) } }
                    )
                    SettingsSwitchRow(
                        title = "Кнопки громкости телефона",
                        subtitle = "Пока открыт пульт и ТВ подключён, качелька громкости на телефоне меняет громкость ТВ",
                        checked = settings.volumeKeysControlTv,
                        testTag = "settings_volume_keys",
                        onCheckedChange = { v -> onUpdateSettings { it.copy(volumeKeysControlTv = v) } }
                    )
                    SettingsSwitchRow(
                        title = "Вибрация (тактильный отклик)",
                        subtitle = "Короткий вибросигнал при нажатии кнопок пульта",
                        checked = settings.hapticEnabled,
                        testTag = "settings_haptics",
                        onCheckedChange = { v -> onUpdateSettings { it.copy(hapticEnabled = v) } }
                    )
                    SettingsSwitchRow(
                        title = "Звуки нажатия",
                        subtitle = "Системный клик при взаимодействии с кнопками",
                        checked = settings.soundEffectsEnabled,
                        testTag = "settings_sounds",
                        onCheckedChange = { v -> onUpdateSettings { it.copy(soundEffectsEnabled = v) } }
                    )
                    SettingsSwitchRow(
                        title = "Тёмная тема",
                        subtitle = "Фирменная графитово-чёрная палитра Lazybones",
                        checked = settings.darkThemeEnabled,
                        testTag = "settings_dark_theme",
                        onCheckedChange = { v -> onUpdateSettings { it.copy(darkThemeEnabled = v) } }
                    )
                }
            }

            // Default control mode
            item {
                SettingsSectionCard(title = "РЕЖИМ ПУЛЬТА ПО УМОЛЧАНИЮ") {
                    Text(
                        "Какой пульт открывать сразу: при нажатии на виджет и при запуске приложения.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        androidx.compose.material3.FilterChip(
                            selected = settings.defaultControlMode == ControlMode.CLASSIC_REMOTE,
                            onClick = { onUpdateSettings { it.copy(defaultControlMode = ControlMode.CLASSIC_REMOTE) } },
                            label = { Text("Классический пульт") },
                            modifier = Modifier.testTag("settings_default_classic")
                        )
                        androidx.compose.material3.FilterChip(
                            selected = settings.defaultControlMode == ControlMode.TOUCHPAD,
                            onClick = { onUpdateSettings { it.copy(defaultControlMode = ControlMode.TOUCHPAD) } },
                            label = { Text("Тачпад") },
                            modifier = Modifier.testTag("settings_default_touchpad")
                        )
                    }
                }
            }

            // Sensitivity & Speed
            item {
                SettingsSectionCard(title = "НАСТРОЙКИ ТАЧПАДА") {
                    SettingsSliderRow(
                        label = "Чувствительность тачпада",
                        value = settings.touchpadSensitivity,
                        range = 0.5f..2.0f,
                        onChange = { v -> onUpdateSettings { it.copy(touchpadSensitivity = v) } }
                    )
                }
            }

            // Saved TVs Management
            item {
                Text(
                    text = "СОХРАНЁННЫЕ ТЕЛЕВИЗОРЫ (${savedTvs.size})",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (savedTvs.isEmpty()) {
                item {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Список сохранённых телевизоров пуст.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                }
            } else {
                items(savedTvs, key = { it.id }) { tv ->
                    var macVersion by androidx.compose.runtime.remember { androidx.compose.runtime.mutableIntStateOf(0) }
                    var showMacDialog by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
                    val mac = androidx.compose.runtime.remember(macVersion) { savedMac(tv) }
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(tv.name, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    "${tv.platform.displayName} · ${tv.ipAddress}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                androidx.compose.material3.TextButton(
                                    onClick = { showMacDialog = true },
                                    contentPadding = PaddingValues(0.dp)
                                ) {
                                    Text(
                                        if (mac != null) "Включение по Wi-Fi: $mac" else "Включение по Wi-Fi: указать MAC",
                                        style = MaterialTheme.typography.labelMedium
                                    )
                                }
                            }
                            IconButton(onClick = { onDeleteSavedTv(tv.id) }) {
                                Icon(Icons.Default.DeleteOutline, contentDescription = "Удалить")
                            }
                        }
                    }
                    if (showMacDialog) {
                        MacDialog(
                            tvName = tv.name,
                            current = mac.orEmpty(),
                            onDismiss = { showMacDialog = false },
                            onSave = { text ->
                                val ok = onSetMac(tv, text)
                                if (ok) { macVersion++; showMacDialog = false }
                                ok
                            }
                        )
                    }
                }
            }

            // Updates
            item {
                SettingsSectionCard(title = "ОБНОВЛЕНИЯ") {
                    SettingsSwitchRow(
                        title = "Проверять обновления",
                        subtitle = "Раз в сутки спрашивать у GitHub, не вышла ли новая версия. Больше приложение никуда не обращается.",
                        checked = settings.autoCheckUpdates,
                        testTag = "settings_auto_updates",
                        onCheckedChange = { v -> onUpdateSettings { it.copy(autoCheckUpdates = v) } }
                    )
                    val status = when (updateState) {
                        UpdateState.Idle -> "Установлена версия ${BuildConfig.VERSION_NAME}"
                        UpdateState.Checking -> "Проверяю…"
                        UpdateState.UpToDate -> "У вас последняя версия ${BuildConfig.VERSION_NAME}"
                        is UpdateState.Available -> "Доступна версия ${updateState.info.version} (${formatMb(updateState.info.sizeBytes)})"
                        is UpdateState.Downloading -> "Скачано ${formatMb(updateState.done)} из ${formatMb(updateState.total)}"
                        is UpdateState.Ready -> "Версия ${updateState.info.version} скачана, можно ставить"
                        is UpdateState.Error -> updateState.message
                    }
                    Text(status, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    OutlinedButton(
                        onClick = {
                            when (updateState) {
                                is UpdateState.Available -> onDownloadUpdate(updateState.info)
                                is UpdateState.Ready -> onInstallUpdate(updateState.file)
                                is UpdateState.Downloading, UpdateState.Checking -> Unit
                                else -> onCheckUpdates()
                            }
                        },
                        enabled = updateState !is UpdateState.Checking && updateState !is UpdateState.Downloading,
                        modifier = Modifier.fillMaxWidth().testTag("settings_check_updates")
                    ) {
                        Icon(Icons.Default.SystemUpdate, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            when (updateState) {
                                is UpdateState.Available -> "Скачать обновление"
                                is UpdateState.Ready -> "Установить обновление"
                                else -> "Проверить обновления"
                            }
                        )
                    }
                }
            }

            // Permissions
            item {
                SettingsSectionCard(title = "РАЗРЕШЕНИЯ") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Микрофон (голосовой ввод)", style = MaterialTheme.typography.titleMedium)
                            Text(
                                text = if (hasMicPermission) "Разрешено" else "Не запрошено / Отклонено",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        OutlinedButton(
                            onClick = {
                                val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                    data = Uri.fromParts("package", context.packageName, null)
                                }
                                context.startActivity(intent)
                            }
                        ) {
                            Icon(Icons.Default.Security, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("Открыть")
                        }
                    }
                }
            }

            // About & release information
            item {
                SettingsSectionCard(title = "О ПРИЛОЖЕНИИ") {
                    Text(
                        text = "Lazybones",
                        style = MaterialTheme.typography.headlineSmall
                    )
                    Text(
                        text = "Smart TV Remote",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "Версия ${BuildConfig.VERSION_NAME} · сборка ${BuildConfig.VERSION_CODE}",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Text(
                        text = "Автор и разработчик проекта: Александр Митин",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "Предварительная версия. Приложение проходит проверку на реальных телевизорах; совместимость и доступность отдельных функций зависят от модели ТВ и версии прошивки.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(4.dp))
                    Text("Ссылки и связь с автором", style = MaterialTheme.typography.titleSmall)
                    fun open(intent: Intent) {
                        runCatching { context.startActivity(intent) }
                    }
                    OutlinedButton(
                        onClick = { open(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/rawiqa/Lazybones"))) },
                        modifier = Modifier.fillMaxWidth().testTag("about_github")
                    ) {
                        Icon(painterResource(R.drawable.ic_github), contentDescription = null, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(10.dp))
                        Text("GitHub: rawiqa/Lazybones")
                    }
                    OutlinedButton(
                        onClick = { open(Intent(Intent.ACTION_VIEW, Uri.parse("https://t.me/rawiqa"))) },
                        modifier = Modifier.fillMaxWidth().testTag("about_telegram")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(10.dp))
                        Text("Telegram: @rawiqa")
                    }
                    OutlinedButton(
                        onClick = {
                            open(Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:rawiqa@gmail.com")).apply {
                                putExtra(Intent.EXTRA_SUBJECT, "Lazybones ${BuildConfig.VERSION_NAME}")
                            })
                        },
                        modifier = Modifier.fillMaxWidth().testTag("about_email")
                    ) {
                        Icon(Icons.Default.Email, contentDescription = null, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(10.dp))
                        Text("rawiqa@gmail.com")
                    }
                    Spacer(Modifier.height(4.dp))
                    Text("Возможности", style = MaterialTheme.typography.titleSmall)
                    Text(
                        text = "• Классический пульт с навигацией и мультимедийными командами\n• Сенсорная панель Touchpad\n• Поиск устройств в локальной сети и ручное подключение\n• Ввод текста и сохранение телевизоров",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(4.dp))
                    Text("История версий", style = MaterialTheme.typography.titleSmall)
                    Text(
                        text = "${BuildConfig.VERSION_NAME} — версия с двумя режимами управления.\n• Classic Remote и Touchpad.\n• Обнаружение и подключение к совместимым Smart TV.\n• Настройки чувствительности, сохранённые устройства и ввод текста.\n• Air Mouse удалена по решению автора.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "Проект развивается. Список изменений будет обновляться вместе с новыми версиями.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Reset Settings
            item {
                OutlinedButton(
                    onClick = onResetSettings,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("settings_reset_button"),
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = MaterialTheme.colorScheme.error
                    )
                ) {
                    Icon(Icons.Default.RestartAlt, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Сбросить настройки")
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}

@Composable
private fun SettingsSectionCard(
    title: String,
    content: @Composable () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.7f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                content()
            }
        }
    }
}

@Composable
private fun SettingsSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    testTag: String,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(12.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(testTag)
        )
    }
}

@Composable
private fun SettingsSliderRow(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit
) {
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(label, style = MaterialTheme.typography.bodyMedium)
            Text(
                text = String.format("%.2f", value),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary
            )
        }
        Slider(value = value, onValueChange = onChange, valueRange = range)
    }
}

@Composable
private fun MacDialog(
    tvName: String,
    current: String,
    onDismiss: () -> Unit,
    onSave: (String) -> Boolean
) {
    var text by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(current) }
    var error by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Включение «$tvName» по Wi-Fi") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Укажите MAC-адрес ТВ (в настройках ТВ: «Об устройстве» → «Состояние сети», строка MAC-адрес Wi-Fi). " +
                        "Тогда кнопка «Питание» будет включать выключенный ТВ. В самом ТВ должно быть включено «Включение по Wi-Fi/сети». " +
                        "У Samsung адрес часто находится сам. На Android TV в настройках Wi-Fi ТВ выберите «Использовать MAC-адрес устройства» (по умолчанию стоит случайный) и впишите именно этот адрес, иначе включение может не сработать.",
                    style = MaterialTheme.typography.bodySmall
                )
                androidx.compose.material3.OutlinedTextField(
                    value = text,
                    onValueChange = { text = it; error = false },
                    singleLine = true,
                    isError = error,
                    placeholder = { Text("AA:BB:CC:DD:EE:FF") },
                    supportingText = { if (error) Text("Неверный формат MAC-адреса") },
                    modifier = Modifier.fillMaxWidth().testTag("mac_input")
                )
            }
        },
        confirmButton = {
            androidx.compose.material3.TextButton(onClick = { if (!onSave(text)) error = true }) { Text("Сохранить") }
        },
        dismissButton = {
            androidx.compose.material3.TextButton(onClick = onDismiss) { Text("Отмена") }
        }
    )
}
