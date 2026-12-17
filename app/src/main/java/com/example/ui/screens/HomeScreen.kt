package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.CastConnected
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Dialpad
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.model.ConnectionState
import com.example.core.model.ControlMode
import com.example.core.model.TvDevice
import com.example.info.TvInfoState
import com.example.ui.theme.EmeraldOk
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun HomeScreen(
    connectionState: ConnectionState,
    tvInfo: TvInfoState? = null,
    savedTvs: List<TvDevice>,
    onOpenDiscovery: () -> Unit,
    onOpenMode: (ControlMode) -> Unit,
    onOpenSettings: () -> Unit,
    onConnectSavedTv: (TvDevice) -> Unit,
    onDeleteSavedTv: (String) -> Unit,
    onDisconnect: () -> Unit,
    onRetryConnect: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 600.dp),
            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Top Bar
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text(
                            text = "Lazybones",
                            style = MaterialTheme.typography.displaySmall,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Text(
                            text = "Smart TV Remote",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                    ) {
                        IconButton(
                            onClick = onOpenSettings,
                            modifier = Modifier.testTag("home_settings_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Settings,
                                contentDescription = "Настройки",
                                tint = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }

            // Hero Connection Card
            item {
                HeroConnectionCard(
                    connectionState = connectionState,
                    onOpenDiscovery = onOpenDiscovery,
                    onDisconnect = onDisconnect,
                    onRetryConnect = onRetryConnect
                )
            }

            if (connectionState is ConnectionState.Connected && tvInfo != null) {
                item { TvInfoCard(tvInfo) }
            }

            // 2 Primary Control Mode Cards
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "РЕЖИМЫ УПРАВЛЕНИЯ",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    ModeLaunchCard(
                        title = "Remote — Классический пульт",
                        subtitle = "D-Pad, каналы, громкость, медиаплеер и блок цифр 0–9",
                        icon = Icons.Default.Dialpad,
                        accent = MaterialTheme.colorScheme.primary,
                        testTag = "home_mode_classic_card",
                        onClick = { onOpenMode(ControlMode.CLASSIC_REMOTE) }
                    )
                    ModeLaunchCard(
                        title = "Touchpad — Сенсорная панель",
                        subtitle = "Большой тачпад как на ноутбуке: жесты, скролл и клики",
                        icon = Icons.Default.TouchApp,
                        accent = EmeraldOk,
                        testTag = "home_mode_touchpad_card",
                        onClick = { onOpenMode(ControlMode.TOUCHPAD) }
                    )
                }
            }

            // Saved TVs Section
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "СОХРАНЁННЫЕ ТЕЛЕВИЗОРЫ",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (savedTvs.isNotEmpty()) {
                        Text(
                            text = "${savedTvs.size}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }

            if (savedTvs.isEmpty()) {
                item {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Tv,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(32.dp)
                            )
                            Text(
                                text = "Пока нет сохранённых телевизоров",
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                text = "Подключите телевизор в локальной сети Wi-Fi — он появится здесь для мгновенного автоподключения.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            } else {
                items(savedTvs, key = { it.id }) { tv ->
                    SavedTvRow(
                        device = tv,
                        isConnected = (connectionState as? ConnectionState.Connected)?.device?.id == tv.id,
                        onConnect = { onConnectSavedTv(tv) },
                        onDelete = { onDeleteSavedTv(tv.id) }
                    )
                }
            }

            item { Spacer(Modifier.height(24.dp)) }
        }
    }
}

@Composable
private fun HeroConnectionCard(
    connectionState: ConnectionState,
    onOpenDiscovery: () -> Unit,
    onDisconnect: () -> Unit,
    onRetryConnect: () -> Unit
) {
    val isConnected = connectionState is ConnectionState.Connected
    val statusColor = when (connectionState) {
        is ConnectionState.Connected -> EmeraldOk
        is ConnectionState.Connecting,
        is ConnectionState.PairingRequired,
        is ConnectionState.Reconnecting -> MaterialTheme.colorScheme.secondary
        is ConnectionState.NoWifi,
        is ConnectionState.Error -> MaterialTheme.colorScheme.error
        ConnectionState.Disconnected -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = 1.dp,
            color = if (isConnected) EmeraldOk.copy(alpha = 0.5f) else MaterialTheme.colorScheme.outline
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            Image(
                painter = painterResource(id = R.drawable.img_tv_hero_1796979785976),
                contentDescription = "Smart TV Wi-Fi",
                contentScale = ContentScale.Crop,
                alpha = 0.34f,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(195.dp)
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(195.dp)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                MaterialTheme.colorScheme.surface.copy(alpha = 0.45f),
                                MaterialTheme.colorScheme.surface.copy(alpha = 0.94f)
                            )
                        )
                    )
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(statusColor)
                    )
                    Text(
                        text = when (connectionState) {
                            is ConnectionState.Connected -> "ПОДКЛЮЧЕНО"
                            is ConnectionState.Connecting -> "ПОДКЛЮЧЕНИЕ…"
                            is ConnectionState.PairingRequired -> "ПОДТВЕРДИТЕ СОПРЯЖЕНИЕ"
                            is ConnectionState.Reconnecting -> "ПЕРЕПОДКЛЮЧЕНИЕ (${connectionState.attempt}/3)…"
                            is ConnectionState.NoWifi -> "НЕТ WI-FI"
                            is ConnectionState.Error -> "ОШИБКА СОЕДИНЕНИЯ"
                            ConnectionState.Disconnected -> "НЕ ПОДКЛЮЧЕНО"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = statusColor
                    )
                }

                when (connectionState) {
                    is ConnectionState.Connected -> {
                        Text(
                            text = connectionState.device.name,
                            style = MaterialTheme.typography.headlineMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${connectionState.device.platform.displayName} · ${connectionState.device.ipAddress}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    is ConnectionState.Connecting -> {
                        Text(
                            text = connectionState.device.name,
                            style = MaterialTheme.typography.headlineSmall
                        )
                        Text(
                            text = "Установка защищённого соединения с ${connectionState.device.ipAddress}…",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    is ConnectionState.Error -> {
                        Text(
                            text = connectionState.device?.name ?: "Нет связи с ТВ",
                            style = MaterialTheme.typography.headlineSmall
                        )
                        Text(
                            text = connectionState.message,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    is ConnectionState.NoWifi -> {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.WifiOff,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "Wi-Fi отключён",
                                style = MaterialTheme.typography.headlineSmall
                            )
                        }
                        Text(
                            text = connectionState.message,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    else -> {
                        Text(
                            text = "Выберите телевизор в сети Wi-Fi",
                            style = MaterialTheme.typography.headlineSmall
                        )
                        Text(
                            text = "Поддержка Android TV, Google TV, LG webOS и Samsung Tizen без облачных серверов.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = onOpenDiscovery,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("home_connect_tv_button"),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        ),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(if (isConnected) "Сменить ТВ" else "Подключить ТВ")
                    }

                    if (isConnected) {
                        OutlinedButton(
                            onClick = onDisconnect,
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("home_disconnect_button"),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Icon(Icons.Default.PowerSettingsNew, contentDescription = "Отключить", modifier = Modifier.size(18.dp))
                        }
                    } else if (connectionState is ConnectionState.Error && connectionState.device != null) {
                        OutlinedButton(
                            onClick = onRetryConnect,
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("home_retry_button"),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Icon(Icons.Default.Refresh, contentDescription = "Повторить", modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ModeLaunchCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    accent: Color,
    testTag: String,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(testTag)
            .clip(RoundedCornerShape(20.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.7f))
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(50.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(accent.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = title,
                    tint = accent,
                    modifier = Modifier.size(26.dp)
                )
            }
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun SavedTvRow(
    device: TvDevice,
    isConnected: Boolean,
    onConnect: () -> Unit,
    onDelete: () -> Unit
) {
    val dateLabel = if (device.lastConnectedAt > 0L) {
        SimpleDateFormat("dd.MM HH:mm", Locale.getDefault()).format(Date(device.lastConnectedAt))
    } else ""

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            1.dp,
            if (isConnected) EmeraldOk.copy(alpha = 0.6f) else MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onConnect)
            .testTag("saved_tv_item_${device.id}")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(
                        if (isConnected) EmeraldOk.copy(alpha = 0.16f)
                        else MaterialTheme.colorScheme.surfaceVariant
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (isConnected) Icons.Default.CastConnected else Icons.Default.Tv,
                    contentDescription = null,
                    tint = if (isConnected) EmeraldOk else MaterialTheme.colorScheme.primary
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = device.name,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = buildString {
                        append(device.platform.displayName)
                        append(" · ")
                        append(device.ipAddress)
                        if (dateLabel.isNotEmpty()) append(" · $dateLabel")
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(
                onClick = onDelete,
                modifier = Modifier.testTag("delete_saved_tv_${device.id}")
            ) {
                Icon(
                    imageVector = Icons.Default.DeleteOutline,
                    contentDescription = "Удалить телевизор",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun TvInfoCard(info: TvInfoState) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
        modifier = Modifier.fillMaxWidth().testTag("home_tv_info_card")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "СОСТОЯНИЕ ТВ",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            InfoRow("Модель", info.title)
            InfoRow("Система", listOfNotNull(info.platformLabel, info.firmware).joinToString(" · "))
            InfoRow("IP-адрес", info.ip)
            InfoRow("Сеть", info.network)
            val pingText = when {
                info.pingMs != null -> "${info.pingMs} мс"
                info.pingLost -> "нет ответа"
                else -> "…"
            }
            val pingColor = when {
                info.pingLost && info.pingMs == null -> MaterialTheme.colorScheme.error
                (info.pingMs ?: 0) > 150 -> MaterialTheme.colorScheme.secondary
                else -> EmeraldOk
            }
            InfoRow("Отклик", pingText, valueColor = pingColor)
        }
    }
}

@Composable
private fun InfoRow(label: String, value: String, valueColor: Color = Color.Unspecified) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.width(12.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            color = if (valueColor == Color.Unspecified) MaterialTheme.colorScheme.onSurface else valueColor,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false)
        )
    }
}
