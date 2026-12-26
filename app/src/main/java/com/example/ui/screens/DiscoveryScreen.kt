package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AddLink
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.AlertDialog
import com.example.discovery.NoRemoteServiceException
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.model.ConnectionState
import com.example.core.model.TvDevice
import com.example.core.model.TvPlatform
import com.example.ui.theme.EmeraldOk

@Composable
fun DiscoveryScreen(
    discoveredDevices: List<TvDevice>,
    isScanning: Boolean,
    scanMessage: String?,
    scanLog: List<String>,
    connectionState: ConnectionState,
    onStartScan: () -> Unit,
    onConnectDevice: (TvDevice) -> Unit,
    onConnectManualIp: (String, TvPlatform?) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    noRemoteService: NoRemoteServiceException? = null,
    onDismissNoRemoteService: () -> Unit = {}
) {
    BackHandler(onBack = onBack)

    var showManualDialog by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        onStartScan()
    }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 600.dp)
                .padding(horizontal = 18.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Top Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.testTag("discovery_back_button")
                ) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Назад")
                }
                Spacer(Modifier.width(6.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text("Поиск телевизоров", style = MaterialTheme.typography.headlineMedium)
                    Text(
                        text = if (isScanning) "Сканирование mDNS / SSDP / Wi-Fi…" else "Локальная сеть Wi-Fi",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(
                    onClick = onStartScan,
                    modifier = Modifier.testTag("discovery_rescan_button")
                ) {
                    Icon(Icons.Default.Refresh, contentDescription = "Сканировать снова")
                }
            }

            // Scan Radar Card + Manual IP Action
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ScanRadarIndicator(isScanning = isScanning)
                    Spacer(Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (isScanning) "Идёт поиск устройств…" else "Поиск завершён",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = "mDNS, SSDP UPnP и порты Smart TV",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = onStartScan,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("discovery_scan_button"),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Default.Radar, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(if (isScanning) "Обновить" else "Сканировать")
                }

                OutlinedButton(
                    onClick = { showManualDialog = true },
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("discovery_manual_ip_button"),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Default.AddLink, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Ввести IP")
                }
            }

            if (!scanMessage.isNullOrBlank()) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = scanMessage,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            }

            DiagnosticsCard(scanLog)

            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(bottom = 20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(discoveredDevices, key = { it.ipAddress }) { device ->
                    val isConnected = (connectionState as? ConnectionState.Connected)?.device?.ipAddress == device.ipAddress
                    DiscoveredDeviceCard(
                        device = device,
                        isConnected = isConnected,
                        onClick = { onConnectDevice(device) }
                    )
                }
            }
        }
    }

    if (noRemoteService != null) {
        NoRemoteServiceDialog(noRemoteService, onDismissNoRemoteService)
    }

    if (showManualDialog) {
        ManualIpDialog(
            onDismiss = { showManualDialog = false },
            onSubmit = { ip, platform ->
                showManualDialog = false
                onConnectManualIp(ip, platform)
            }
        )
    }
}

@Composable
private fun ScanRadarIndicator(isScanning: Boolean) {
    val transition = rememberInfiniteTransition(label = "radar")
    val progress by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(1600, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "radarPulse"
    )
    val primary = MaterialTheme.colorScheme.primary

    Box(
        modifier = Modifier.size(46.dp),
        contentAlignment = Alignment.Center
    ) {
        if (isScanning) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val radius = (size.minDimension / 2f) * progress
                drawCircle(
                    color = primary.copy(alpha = (1f - progress) * 0.7f),
                    radius = radius,
                    style = Stroke(width = 3f)
                )
            }
        }
        Icon(
            imageVector = Icons.Default.Wifi,
            contentDescription = null,
            tint = primary,
            modifier = Modifier.size(22.dp)
        )
    }
}

@Composable
private fun DiscoveredDeviceCard(
    device: TvDevice,
    isConnected: Boolean,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            1.dp,
            if (isConnected) EmeraldOk else MaterialTheme.colorScheme.outline.copy(alpha = 0.7f)
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .testTag("discovered_tv_${device.ipAddress}")
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Default.Tv,
                contentDescription = null,
                tint = if (isConnected) EmeraldOk else MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(28.dp)
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = device.name,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${device.manufacturer} · ${device.platform.displayName}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${device.ipAddress}:${device.port} · ${device.discoverySource.label}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            Spacer(Modifier.width(8.dp))
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = if (isConnected) EmeraldOk.copy(alpha = 0.18f) else MaterialTheme.colorScheme.primaryContainer
            ) {
                Text(
                    text = if (isConnected) "Активен" else "Подкл.",
                    style = MaterialTheme.typography.labelLarge,
                    color = if (isConnected) EmeraldOk else MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                )
            }
        }
    }
}

@Composable
private fun ManualIpDialog(
    onDismiss: () -> Unit,
    onSubmit: (String, TvPlatform?) -> Unit
) {
    var ipText by remember { mutableStateOf("192.168.") }
    var selectedPlatform by remember { mutableStateOf<TvPlatform?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        title = { Text("Подключение по IP", style = MaterialTheme.typography.headlineSmall) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = ipText,
                    onValueChange = { ipText = it },
                    label = { Text("IPv4 адрес телевизора") },
                    placeholder = { Text("192.168.1.42") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("manual_ip_field"),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Uri,
                        imeAction = ImeAction.Done
                    ),
                    keyboardActions = KeyboardActions(onDone = { onSubmit(ipText, selectedPlatform) })
                )

                Text(
                    text = "Платформа ТВ:",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                val options: List<Pair<TvPlatform?, String>> = listOf(
                    null to "Автоопределение",
                    TvPlatform.ANDROID_TV to "Android TV / Google TV",
                    TvPlatform.LG_WEBOS to "LG Smart TV (webOS)",
                    TvPlatform.SAMSUNG_TIZEN to "Samsung Smart TV (Tizen)"
                )

                options.forEach { (platform, label) ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { selectedPlatform = platform }
                            .padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = selectedPlatform == platform,
                            onClick = { selectedPlatform = platform }
                        )
                        Text(label, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSubmit(ipText, selectedPlatform) },
                enabled = ipText.trim().isNotEmpty(),
                modifier = Modifier.testTag("manual_ip_connect_button")
            ) {
                Text("Подключить")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Отмена") }
        }
    )
}

/** Сворачиваемый журнал поиска: можно скопировать и отправить автору, если ТВ не находится. */
@Composable
private fun DiagnosticsCard(log: List<String>) {
    if (log.isEmpty()) return
    var expanded by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
    val context = androidx.compose.ui.platform.LocalContext.current
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Диагностика поиска",
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.weight(1f)
                )
                androidx.compose.material3.TextButton(onClick = { expanded = !expanded }) {
                    Text(if (expanded) "Скрыть" else "Показать")
                }
            }
            if (expanded) {
                Text(
                    log.joinToString("\n"),
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                androidx.compose.material3.TextButton(onClick = {
                    clipboard.setText(androidx.compose.ui.text.AnnotatedString(
                        "Lazybones ${com.example.BuildConfig.VERSION_NAME}\n" + log.joinToString("\n")
                    ))
                    android.widget.Toast.makeText(context, "Журнал скопирован", android.widget.Toast.LENGTH_SHORT).show()
                }) { Text("Скопировать") }
            }
        }
    }
}

@Composable
private fun NoRemoteServiceDialog(info: NoRemoteServiceException, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        modifier = Modifier.testTag("no_remote_service_dialog"),
        title = { Text("Пульт не подойдёт", style = MaterialTheme.typography.headlineSmall) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    "На устройстве ${info.ip} нет службы пульта Android TV. Lazybones с ним не подключится, не стоит мучиться.",
                    style = MaterialTheme.typography.bodyLarge
                )
                Text(
                    "Так бывает у приставок и ТВ на «голом» Android без сертификации Google. " +
                        "Lazybones работает с телевизорами и приставками на настоящем Android TV / Google TV, " +
                        "а также с Samsung (Tizen) и LG (webOS).",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    "Проверка: если штатный пульт Google (приложение Google TV → «Пульт») тоже не находит это устройство, службы на нём нет.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    "Открытые порты: ${info.openPorts.sorted().joinToString(", ")}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Понятно") } }
    )
}
