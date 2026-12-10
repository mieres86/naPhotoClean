package com.naphotoclean.app.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.naphotoclean.app.data.preferences.AppSettings
import com.naphotoclean.app.data.preferences.CompressionFormat
import kotlinx.coroutines.flow.StateFlow
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    settingsFlow: StateFlow<AppSettings>,
    onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit,
    onOpenProtectedList: () -> Unit,
    onNavigateBack: () -> Unit
) {
    val settings by settingsFlow.collectAsStateWithLifecycle()

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                            contentDescription = "Volver"
                        )
                    }
                },
                title = {
                    Text(
                        text = "Ajustes",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
        ) {
            // Section 1: Motor de análisis
            SettingsSectionHeader("Motor de análisis")

            SliderSettingItem(
                title = "Umbral de similitud (Hamming)",
                subtitle = "≤ ${settings.maxHammingDistance} bits (menor = más estricto)",
                value = settings.maxHammingDistance.toFloat(),
                valueRange = 2f..20f,
                steps = 17,
                onValueChange = { v -> onUpdateSettings { it.copy(maxHammingDistance = v.roundToInt()) } }
            )

            SliderSettingItem(
                title = "Umbral de fotos borrosas",
                subtitle = "Laplaciano < ${settings.blurryThreshold}",
                value = settings.blurryThreshold.toFloat(),
                valueRange = 20f..200f,
                steps = 17,
                onValueChange = { v -> onUpdateSettings { it.copy(blurryThreshold = v.roundToInt()) } }
            )

            SliderSettingItem(
                title = "Sensibilidad detector de memes",
                subtitle = "Puntuación ≥ ${settings.memeThreshold} pts",
                value = settings.memeThreshold.toFloat(),
                valueRange = 30f..90f,
                steps = 11,
                onValueChange = { v -> onUpdateSettings { it.copy(memeThreshold = v.roundToInt()) } }
            )

            SliderSettingItem(
                title = "Vídeo pesado",
                subtitle = "≥ ${settings.heavyVideoMb} MB",
                value = settings.heavyVideoMb.toFloat(),
                valueRange = 10f..250f,
                steps = 23,
                onValueChange = { v -> onUpdateSettings { it.copy(heavyVideoMb = v.roundToInt()) } }
            )

            HorizontalDivider()

            // Section 2: Automatización
            SettingsSectionHeader("Automatización")

            ListItem(
                headlineContent = { Text("Indexación nocturna silenciosa") },
                supportingContent = {
                    Text("Analiza fotos nuevas solo mientras el móvil carga y con batería suficiente.")
                },
                trailingContent = {
                    Switch(
                        checked = settings.nightlyIndexEnabled,
                        onCheckedChange = { enabled ->
                            onUpdateSettings { it.copy(nightlyIndexEnabled = enabled) }
                        }
                    )
                }
            )

            SliderSettingItem(
                title = "Aviso de espacio acumulado",
                subtitle = "Mostrar aviso discreto en Inicio a partir de ${settings.spaceAlertThresholdMb} MB",
                value = settings.spaceAlertThresholdMb.toFloat(),
                valueRange = 100f..2000f,
                steps = 18,
                onValueChange = { v -> onUpdateSettings { it.copy(spaceAlertThresholdMb = v.roundToInt()) } }
            )

            HorizontalDivider()

            // Section 3: Compresión
            SettingsSectionHeader("Compresión de imágenes")

            SliderSettingItem(
                title = "Calidad por defecto",
                subtitle = "${settings.compressionQuality} %",
                value = settings.compressionQuality.toFloat(),
                valueRange = 50f..95f,
                steps = 8,
                onValueChange = { v -> onUpdateSettings { it.copy(compressionQuality = v.roundToInt()) } }
            )

            ListItem(
                headlineContent = { Text("Formato de salida") },
                supportingContent = {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(top = 6.dp)
                    ) {
                        CompressionFormat.entries.forEach { format ->
                            FilterChip(
                                selected = settings.compressionFormat == format,
                                onClick = { onUpdateSettings { it.copy(compressionFormat = format) } },
                                label = { Text(format.label) }
                            )
                        }
                    }
                }
            )

            ListItem(
                headlineContent = { Text("Mantener metadatos EXIF") },
                supportingContent = { Text("Conserva fecha, modelo de cámara y GPS al comprimir JPEG.") },
                trailingContent = {
                    Switch(
                        checked = settings.keepExifOnCompress,
                        onCheckedChange = { keep ->
                            onUpdateSettings { it.copy(keepExifOnCompress = keep) }
                        }
                    )
                }
            )

            HorizontalDivider()

            // Section 4: Protegidas (Lista blanca)
            SettingsSectionHeader("Protegidas (Lista blanca)")

            ListItem(
                headlineContent = { Text("Ver elementos protegidos") },
                supportingContent = { Text("Consulta o desprotege fotos y vídeos marcados con candado.") },
                leadingContent = {
                    Icon(imageVector = Icons.Outlined.Lock, contentDescription = null)
                },
                trailingContent = {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                        contentDescription = null
                    )
                },
                modifier = Modifier.clickable(onClick = onOpenProtectedList)
            )

            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}

@Composable
private fun SettingsSectionHeader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp)
    )
}

@Composable
private fun SliderSettingItem(
    title: String,
    subtitle: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    steps: Int,
    onValueChange: (Float) -> Unit
) {
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = {
            Column {
                Text(text = subtitle, style = MaterialTheme.typography.bodySmall)
                Slider(
                    value = value,
                    onValueChange = onValueChange,
                    valueRange = valueRange,
                    steps = steps
                )
            }
        }
    )
}
