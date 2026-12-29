package com.cadence.podcast.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.cadence.podcast.data.model.AppSettings
import com.cadence.podcast.data.model.SourceConfig
import com.cadence.podcast.data.model.SourceType
import com.cadence.podcast.data.model.ThemeMode
import com.cadence.podcast.data.parser.TimeUtils
import com.cadence.podcast.ui.theme.LocalCadencePalette
import com.cadence.podcast.ui.theme.MonoStyle

/**
 * Swiss-grid Sources & Hardware Settings screen keeping all 13 podcast sources accessible.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SourcesScreen(
    sources: List<SourceConfig>,
    settings: AppSettings,
    downloadedBytes: Long,
    onBack: () -> Unit,
    onSaveSource: (SourceConfig) -> Unit,
    onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit,
    onSyncGPodder: () -> Unit,
    onImportOpml: () -> Unit,
    onExportOpml: () -> Unit,
    onImportLocalAudio: () -> Unit,
    onCleanupPlayed: () -> Unit,
    onClearAllDownloads: () -> Unit,
    bottomPadding: PaddingValues
) {
    val palette = LocalCadencePalette.current
    var editingSource by remember { mutableStateOf<SourceConfig?>(null) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = bottomPadding
    ) {
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 20.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(palette.keySurface)
                        .border(1.dp, palette.hairline, RoundedCornerShape(6.dp))
                        .clickable(onClick = onBack),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", modifier = Modifier.size(18.dp))
                }
                Spacer(modifier = Modifier.width(14.dp))
                Text("Sources", style = MaterialTheme.typography.headlineMedium)
            }
        }

        item { SectionTag("APPEARANCE") }
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ThemeMode.entries.forEach { mode ->
                    val selected = settings.themeMode == mode
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(4.dp))
                            .background(if (selected) palette.volt else palette.keySurface)
                            .border(1.dp, if (selected) palette.onVolt else palette.hairline, RoundedCornerShape(4.dp))
                            .clickable { onUpdateSettings { it.copy(themeMode = mode) } }
                            .padding(vertical = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = mode.label.uppercase(),
                            style = MonoStyle.copy(
                                fontWeight = FontWeight.Bold,
                                color = if (selected) palette.onVolt else MaterialTheme.colorScheme.onBackground
                            )
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(18.dp))
        }

        item {
            SectionTag("PODCAST SOURCES · ${sources.count { it.enabled && it.isConfigured }} / ${sources.size} ACTIVE")
            HorizontalDivider(modifier = Modifier.padding(horizontal = 20.dp), thickness = 1.dp, color = MaterialTheme.colorScheme.onBackground)
        }
        items(sources, key = { it.type.id }) { config ->
            val ledColor = when {
                config.enabled && config.isConfigured -> palette.emerald
                config.type.requiresCredentials && !config.isConfigured -> palette.warning
                else -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { editingSource = config }
                    .padding(horizontal = 20.dp, vertical = 15.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(ledColor)
                )
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    text = config.type.displayName,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = if (config.enabled && config.isConfigured) "ON" else if (config.type.requiresCredentials) "KEY" else "OFF",
                    style = MonoStyle.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
                )
            }
            HorizontalDivider(modifier = Modifier.padding(horizontal = 20.dp), thickness = 1.dp, color = palette.hairline)
        }

        item {
            Spacer(modifier = Modifier.height(24.dp))
            SectionTag("PLAYBACK ENGINE")
            HorizontalDivider(modifier = Modifier.padding(horizontal = 20.dp), thickness = 1.dp, color = MaterialTheme.colorScheme.onBackground)
            SwitchLine("Trim silence", settings.trimSilence) { v -> onUpdateSettings { it.copy(trimSilence = v) } }
            SwitchLine("Voice boost", settings.voiceBoost) { v -> onUpdateSettings { it.copy(voiceBoost = v) } }
            SwitchLine("Auto-advance queue", settings.continuousQueuePlayback) { v -> onUpdateSettings { it.copy(continuousQueuePlayback = v) } }
            SwitchLine("Auto-delete played", settings.autoDeletePlayed) { v -> onUpdateSettings { it.copy(autoDeletePlayed = v) } }
        }

        item {
            Spacer(modifier = Modifier.height(24.dp))
            SectionTag("DATA & STORAGE · ${TimeUtils.formatFileSize(downloadedBytes)}")
            HorizontalDivider(modifier = Modifier.padding(horizontal = 20.dp), thickness = 1.dp, color = MaterialTheme.colorScheme.onBackground)
            LinkLine("IMPORT OPML", onImportOpml)
            LinkLine("EXPORT OPML", onExportOpml)
            LinkLine("IMPORT LOCAL AUDIO", onImportLocalAudio)
            LinkLine("CLEAN PLAYED DOWNLOADS", onCleanupPlayed)
            LinkLine("CLEAR ALL DOWNLOADS", onClearAllDownloads)
            Spacer(modifier = Modifier.height(40.dp))
        }
    }

    editingSource?.let { config ->
        SourceConfigSheet(
            config = config,
            onDismiss = { editingSource = null },
            onSave = { updated -> editingSource = null; onSaveSource(updated) },
            onSyncNow = { editingSource = null; onSyncGPodder() }
        )
    }
}

@Composable
private fun SectionTag(title: String) {
    Text(
        text = title,
        style = MonoStyle.copy(fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant),
        modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)
    )
}

@Composable
private fun SwitchLine(title: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    val palette = LocalCadencePalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onChange(!checked) }
            .padding(horizontal = 20.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, style = MaterialTheme.typography.bodyLarge)
        Switch(checked = checked, onCheckedChange = onChange)
    }
    HorizontalDivider(modifier = Modifier.padding(horizontal = 20.dp), thickness = 1.dp, color = palette.hairline)
}

@Composable
private fun LinkLine(title: String, onClick: () -> Unit) {
    val palette = LocalCadencePalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 15.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(title, style = MonoStyle.copy(fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onBackground))
        Text("→", style = MonoStyle.copy(color = palette.signalRed))
    }
    HorizontalDivider(modifier = Modifier.padding(horizontal = 20.dp), thickness = 1.dp, color = palette.hairline)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SourceConfigSheet(
    config: SourceConfig,
    onDismiss: () -> Unit,
    onSave: (SourceConfig) -> Unit,
    onSyncNow: () -> Unit
) {
    val palette = LocalCadencePalette.current
    var enabled by remember { mutableStateOf(config.enabled) }
    var apiKey by remember { mutableStateOf(config.apiKey) }
    var apiSecret by remember { mutableStateOf(config.apiSecret) }
    var userId by remember { mutableStateOf(config.userId) }
    var serverUrl by remember { mutableStateOf(config.serverUrl) }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 24.dp, vertical = 10.dp)) {
            Text(config.type.displayName, style = MaterialTheme.typography.titleLarge)
            Spacer(modifier = Modifier.height(4.dp))
            Text(config.type.description, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(modifier = Modifier.height(14.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Enabled", style = MaterialTheme.typography.bodyLarge)
                Switch(checked = enabled, onCheckedChange = { enabled = it })
            }
            if (config.type.requiresCredentials) {
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(value = serverUrl, onValueChange = { serverUrl = it }, label = { Text("Server / API URL") }, singleLine = true, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(6.dp))
                if (config.type in setOf(SourceType.TADDY, SourceType.GPODDER_SYNC)) {
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(value = userId, onValueChange = { userId = it }, label = { Text(if (config.type == SourceType.GPODDER_SYNC) "Username" else "User ID") }, singleLine = true, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(6.dp))
                }
                if (config.type in setOf(SourceType.PODCAST_INDEX, SourceType.LISTEN_NOTES, SourceType.TADDY)) {
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(value = apiKey, onValueChange = { apiKey = it }, label = { Text("API Key") }, singleLine = true, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(6.dp))
                }
                if (config.type in setOf(SourceType.PODCAST_INDEX, SourceType.GPODDER_SYNC)) {
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(value = apiSecret, onValueChange = { apiSecret = it }, label = { Text(if (config.type == SourceType.GPODDER_SYNC) "Password / Token" else "API Secret") }, singleLine = true, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(6.dp))
                }
            }
            Spacer(modifier = Modifier.height(16.dp))
            Button(
                onClick = { onSave(config.copy(enabled = enabled, apiKey = apiKey, apiSecret = apiSecret, userId = userId, serverUrl = serverUrl)) },
                modifier = Modifier.fillMaxWidth().height(48.dp),
                shape = RoundedCornerShape(6.dp),
                colors = ButtonDefaults.buttonColors(containerColor = palette.volt, contentColor = palette.onVolt)
            ) { Text("SAVE SOURCE", style = MonoStyle.copy(fontWeight = FontWeight.Bold, color = palette.onVolt)) }
            if (config.type == SourceType.GPODDER_SYNC && config.isConfigured) {
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedButton(onClick = onSyncNow, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(6.dp)) {
                    Text("SYNC NOW", style = MonoStyle.copy(fontWeight = FontWeight.Bold))
                }
            }
            Spacer(modifier = Modifier.height(22.dp))
        }
    }
}
