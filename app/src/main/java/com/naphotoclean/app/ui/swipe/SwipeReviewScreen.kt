package com.naphotoclean.app.ui.swipe

import android.app.Activity
import android.os.Build
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.naphotoclean.app.data.local.entity.AnalyzedPhotoEntity
import com.naphotoclean.app.util.StorageFormatter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

private enum class SwipeAction {
    TRASH,
    KEEP,
    PROTECT
}

private data class SwipeDecision(
    val item: AnalyzedPhotoEntity,
    val action: SwipeAction
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SwipeReviewScreen(
    items: List<AnalyzedPhotoEntity>,
    onProtectItem: (Long, Boolean) -> Unit,
    onPrepareTrashUris: (Set<Long>) -> List<android.net.Uri>,
    onTrashConfirmed: () -> Unit,
    onTrashCancelled: () -> Unit,
    onExit: () -> Unit
) {
    val context = LocalContext.current
    val dateFormatter = remember { SimpleDateFormat("dd MMM yyyy", Locale.getDefault()) }

    var currentIndex by remember(items) { mutableIntStateOf(0) }
    val history = remember(items) { mutableStateListOf<SwipeDecision>() }
    var dragX by remember { mutableFloatStateOf(0f) }
    var dragY by remember { mutableFloatStateOf(0f) }

    val markedForTrashIds = history
        .asSequence()
        .filter { it.action == SwipeAction.TRASH }
        .map { it.item.mediaStoreId }
        .toSet()

    val markedTrashSize = history
        .asSequence()
        .filter { it.action == SwipeAction.TRASH }
        .sumOf { it.item.sizeBytes }

    val trashLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            onTrashConfirmed()
            onExit()
        } else {
            onTrashCancelled()
        }
    }

    fun triggerTrashConfirmation() {
        if (markedForTrashIds.isEmpty()) {
            onExit()
            return
        }
        val uris = onPrepareTrashUris(markedForTrashIds)
        if (uris.isEmpty()) {
            onExit()
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val pendingIntent = MediaStore.createTrashRequest(context.contentResolver, uris, true)
            trashLauncher.launch(IntentSenderRequest.Builder(pendingIntent.intentSender).build())
        } else {
            onTrashConfirmed()
            onExit()
        }
    }

    fun recordAction(action: SwipeAction) {
        val current = items.getOrNull(currentIndex) ?: return
        history.add(SwipeDecision(current, action))
        if (action == SwipeAction.PROTECT) {
            onProtectItem(current.mediaStoreId, true)
        }
        dragX = 0f
        dragY = 0f
        currentIndex += 1
    }

    fun undoLast() {
        if (history.isEmpty() || currentIndex <= 0) return
        val last = history.removeAt(history.lastIndex)
        if (last.action == SwipeAction.PROTECT) {
            onProtectItem(last.item.mediaStoreId, false)
        }
        dragX = 0f
        dragY = 0f
        currentIndex = (currentIndex - 1).coerceAtLeast(0)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = {
                        if (markedForTrashIds.isNotEmpty()) triggerTrashConfirmation() else onExit()
                    }) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                            contentDescription = "Salir"
                        )
                    }
                },
                title = {
                    Column {
                        Text(
                            text = "Modo Swipe",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "${minOf(currentIndex + 1, items.size)} / ${items.size} · ${markedForTrashIds.size} papelera",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                actions = {
                    if (markedForTrashIds.isNotEmpty()) {
                        TextButton(onClick = ::triggerTrashConfirmation) {
                            Text(text = "Borrar (${markedForTrashIds.size})", color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            )
        },
        bottomBar = {
            Surface(tonalElevation = 4.dp) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 24.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FilledTonalIconButton(
                        onClick = { recordAction(SwipeAction.TRASH) },
                        enabled = currentIndex < items.size,
                        modifier = Modifier.size(56.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.DeleteOutline,
                            contentDescription = "Papelera (Izquierda)",
                            tint = MaterialTheme.colorScheme.error
                        )
                    }

                    IconButton(
                        onClick = ::undoLast,
                        enabled = history.isNotEmpty()
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.Undo,
                            contentDescription = "Deshacer"
                        )
                    }

                    FilledTonalIconButton(
                        onClick = { recordAction(SwipeAction.PROTECT) },
                        enabled = currentIndex < items.size,
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Lock,
                            contentDescription = "Proteger (Arriba)",
                            tint = MaterialTheme.colorScheme.tertiary
                        )
                    }

                    FilledTonalIconButton(
                        onClick = { recordAction(SwipeAction.KEEP) },
                        enabled = currentIndex < items.size,
                        modifier = Modifier.size(56.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Check,
                            contentDescription = "Conservar (Derecha)",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(16.dp),
            contentAlignment = Alignment.Center
        ) {
            val currentItem = items.getOrNull(currentIndex)
            if (currentItem == null) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.padding(24.dp)
                ) {
                    Text(
                        text = "Revisión completada",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = if (markedForTrashIds.isNotEmpty()) {
                            "Marcaste ${markedForTrashIds.size} elementos (${StorageFormatter.formatBytes(markedTrashSize)}) para mover a la papelera."
                        } else {
                            "No marcaste ningún elemento para borrar."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                    if (markedForTrashIds.isNotEmpty()) {
                        Button(
                            onClick = ::triggerTrashConfirmation,
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                        ) {
                            Icon(Icons.Outlined.DeleteOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Mover ${markedForTrashIds.size} a la papelera")
                        }
                    } else {
                        Button(onClick = onExit) {
                            Text("Volver a la galería")
                        }
                    }
                }
            } else {
                val rotation = (dragX / 35f).coerceIn(-15f, 15f)
                val overlayLabel = when {
                    dragX < -90f -> "PAPELERA" to MaterialTheme.colorScheme.error
                    dragX > 90f -> "CONSERVAR" to MaterialTheme.colorScheme.primary
                    dragY < -90f -> "PROTEGER" to MaterialTheme.colorScheme.tertiary
                    else -> null
                }

                Surface(
                    shape = RoundedCornerShape(24.dp),
                    tonalElevation = 6.dp,
                    shadowElevation = 8.dp,
                    modifier = Modifier
                        .fillMaxSize()
                        .offset { IntOffset(dragX.roundToInt(), dragY.roundToInt()) }
                        .rotate(rotation)
                        .clip(RoundedCornerShape(24.dp))
                        .pointerInput(currentItem.mediaStoreId) {
                            detectDragGestures(
                                onDragEnd = {
                                    when {
                                        dragX < -160f -> recordAction(SwipeAction.TRASH)
                                        dragX > 160f -> recordAction(SwipeAction.KEEP)
                                        dragY < -140f -> recordAction(SwipeAction.PROTECT)
                                        else -> {
                                            dragX = 0f
                                            dragY = 0f
                                        }
                                    }
                                },
                                onDragCancel = {
                                    dragX = 0f
                                    dragY = 0f
                                },
                                onDrag = { change, dragAmount ->
                                    change.consume()
                                    dragX += dragAmount.x
                                    dragY += dragAmount.y
                                }
                            )
                        }
                ) {
                    Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
                        AsyncImage(
                            model = currentItem.contentUri,
                            contentDescription = currentItem.displayName,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize()
                        )

                        overlayLabel?.let { (label, color) ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = color.copy(alpha = 0.9f),
                                modifier = Modifier
                                    .align(Alignment.TopCenter)
                                    .padding(top = 24.dp)
                            ) {
                                Text(
                                    text = label,
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                                )
                            }
                        }

                        // Discreet bottom info pill (size + date)
                        Surface(
                            color = Color.Black.copy(alpha = 0.6f),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .padding(16.dp)
                        ) {
                            val dateStr = dateFormatter.format(Date(currentItem.dateModified * 1000L))
                            Text(
                                text = "${StorageFormatter.formatBytes(currentItem.sizeBytes)} · $dateStr · ${currentItem.bucketName}",
                                style = MaterialTheme.typography.labelMedium,
                                color = Color.White,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}
