package com.example.collabdraw.ui.board

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.collabdraw.data.local.BoardRole
import com.example.collabdraw.data.model.Stroke
import com.example.collabdraw.data.model.StrokePoint
import com.example.collabdraw.data.remote.BoardConnectionState
import com.example.collabdraw.ui.drawing.drawStroke
import java.util.UUID
import kotlin.math.roundToInt

private val drawingPalette: List<Long> =
    listOf(
        0xFF000000L,
        0xFFE53935L,
        0xFF1E88E5L,
        0xFF43A047L,
        0xFFFDD835L,
        0xFF8E24AAL
    )

private enum class DrawingTool {
    BRUSH,
    LINE,
    ERASER
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BoardScreen(
    onBack: () -> Unit,
    viewModel: BoardViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    var selectedColor by rememberSaveable { mutableStateOf(drawingPalette.first()) }
    var brushWidth by rememberSaveable { mutableStateOf(8f) }
    var tool by rememberSaveable { mutableStateOf(DrawingTool.BRUSH) }
    var showClearDialog by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(state.error) {
        state.error?.let { message ->
            snackbarHostState.showSnackbar(message)
            viewModel.dismissError()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = state.title.ifBlank { "Доска" },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Назад"
                        )
                    }
                },
                actions = {
                    if (state.isOwner) {
                        IconButton(onClick = viewModel::openInvite) {
                            Icon(
                                imageVector = Icons.Default.PersonAdd,
                                contentDescription = "Пригласить на доску"
                            )
                        }
                    }

                    IconButton(
                        onClick = { showClearDialog = true },
                        enabled =
                            state.canEdit &&
                                !state.isLoading &&
                                state.strokes.isNotEmpty()
                    ) {
                        Icon(
                            imageVector = Icons.Default.Delete,
                            contentDescription = "Очистить доску"
                        )
                    }
                }
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            when {
                state.isLoading -> LoadingContent()
                !state.boardFound -> BoardNotFoundContent(onBack = onBack)
                else -> {
                    Column(modifier = Modifier.fillMaxSize()) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                        ) {
                            DrawingCanvas(
                                strokes = state.strokes,
                                selectedColor = selectedColor,
                                brushWidth = brushWidth,
                                tool = tool,
                                enabled = state.canEdit,
                                onStrokeFinished = viewModel::addStroke,
                                modifier = Modifier.fillMaxSize()
                            )

                            Column(
                                modifier = Modifier
                                    .align(Alignment.TopCenter)
                                    .fillMaxWidth()
                            ) {
                                if (!state.canEdit) {
                                    InfoBanner(
                                        text = "Только просмотр",
                                        background =
                                            MaterialTheme.colorScheme.secondaryContainer,
                                        contentColor =
                                            MaterialTheme.colorScheme.onSecondaryContainer
                                    )
                                }

                                if (state.connectionState != BoardConnectionState.CONNECTED) {
                                    ConnectionBanner(state = state.connectionState)
                                } else if (state.pendingCount > 0) {
                                    InfoBanner(
                                        text = "Синхронизация…",
                                        background =
                                            MaterialTheme.colorScheme.tertiaryContainer,
                                        contentColor =
                                            MaterialTheme.colorScheme.onTertiaryContainer
                                    )
                                }
                            }
                        }

                        DrawingToolbar(
                            selectedColor = selectedColor,
                            onColorSelected = { selectedColor = it },
                            brushWidth = brushWidth,
                            onBrushWidthChange = { brushWidth = it },
                            tool = tool,
                            onToolSelected = { tool = it },
                            enabled = state.canEdit
                        )
                    }
                }
            }
        }
    }

    if (showClearDialog) {
        AlertDialog(
            onDismissRequest = { showClearDialog = false },
            title = { Text("Очистить доску?") },
            text = { Text("Все штрихи на этой доске будут удалены с устройства.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showClearDialog = false
                        viewModel.clearBoard()
                    }
                ) {
                    Text("Очистить")
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearDialog = false }) {
                    Text("Отмена")
                }
            }
        )
    }

    if (state.showInviteDialog) {
        InviteDialog(
            state = state,
            onDismiss = viewModel::dismissInvite
        )
    }
}

@Composable
private fun ConnectionBanner(
    state: BoardConnectionState,
    modifier: Modifier = Modifier
) {
    val text =
        when (state) {
            BoardConnectionState.CONNECTING -> "Подключение к доске…"
            BoardConnectionState.RECONNECTING -> "Переподключение к серверу…"
            BoardConnectionState.DISCONNECTED -> "Нет соединения — штрихи сохраняются локально"
            BoardConnectionState.CONNECTED -> return
        }

    val background =
        when (state) {
            BoardConnectionState.DISCONNECTED -> MaterialTheme.colorScheme.errorContainer
            else -> MaterialTheme.colorScheme.tertiaryContainer
        }

    val contentColor =
        when (state) {
            BoardConnectionState.DISCONNECTED -> MaterialTheme.colorScheme.onErrorContainer
            else -> MaterialTheme.colorScheme.onTertiaryContainer
        }

    InfoBanner(
        text = text,
        background = background,
        contentColor = contentColor,
        modifier = modifier
    )
}

@Composable
private fun InfoBanner(
    text: String,
    background: Color,
    contentColor: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        color = background,
        contentColor = contentColor,
        modifier = modifier.fillMaxWidth()
    ) {
        Text(
            text = text,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            style = MaterialTheme.typography.labelMedium
        )
    }
}

@Composable
private fun DrawingCanvas(
    strokes: List<Stroke>,
    selectedColor: Long,
    brushWidth: Float,
    tool: DrawingTool,
    enabled: Boolean,
    onStrokeFinished: (Stroke) -> Unit,
    modifier: Modifier = Modifier
) {
    var currentStroke by remember { mutableStateOf<Stroke?>(null) }

    Box(
        modifier = modifier
            .background(Color.White)
            .pointerInput(selectedColor, brushWidth, tool, enabled) {
                if (enabled) {
                    detectDragGestures(
                        onDragStart = { offset ->
                            val strokeColor =
                                if (tool == DrawingTool.ERASER) {
                                    0xFFFFFFFFL
                                } else {
                                    selectedColor
                                }
                            val strokeWidth =
                                if (tool == DrawingTool.ERASER) {
                                    brushWidth * 2.5f
                                } else {
                                    brushWidth
                                }

                            currentStroke =
                                Stroke(
                                    id = UUID.randomUUID().toString(),
                                    colorArgb = strokeColor,
                                    width = strokeWidth,
                                    points = listOf(
                                        StrokePoint(
                                            x = offset.x,
                                            y = offset.y
                                        )
                                    )
                                )
                        },
                        onDrag = { change, dragAmount ->
                            change.consume()

                            currentStroke =
                                currentStroke?.let { stroke ->
                                    if (tool == DrawingTool.LINE) {
                                        val startPoint = stroke.points.first()
                                        val endPoint = stroke.points.last()

                                        stroke.copy(
                                            points = listOf(
                                                startPoint,
                                                StrokePoint(
                                                    x = endPoint.x + dragAmount.x,
                                                    y = endPoint.y + dragAmount.y
                                                )
                                            )
                                        )
                                    } else {
                                        val lastPoint = stroke.points.last()

                                        stroke.copy(
                                            points =
                                                stroke.points +
                                                    StrokePoint(
                                                        x = lastPoint.x + dragAmount.x,
                                                        y = lastPoint.y + dragAmount.y
                                                    )
                                        )
                                    }
                                }
                        },
                        onDragEnd = {
                            currentStroke?.let(onStrokeFinished)
                            currentStroke = null
                        },
                        onDragCancel = {
                            currentStroke = null
                        }
                    )
                }
            }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            strokes.forEach { stroke ->
                drawStroke(stroke)
            }

            currentStroke?.let { stroke ->
                drawStroke(stroke)
            }
        }

        if (strokes.isEmpty() && currentStroke == null) {
            Text(
                text = if (enabled) "Рисуйте пальцем по холсту" else "Только просмотр",
                modifier = Modifier.align(Alignment.Center),
                color = Color(0xFFBDBDBD),
                style = MaterialTheme.typography.bodyLarge
            )
        }
    }
}

@Composable
private fun DrawingToolbar(
    selectedColor: Long,
    onColorSelected: (Long) -> Unit,
    brushWidth: Float,
    onBrushWidthChange: (Float) -> Unit,
    tool: DrawingTool,
    onToolSelected: (DrawingTool) -> Unit,
    enabled: Boolean
) {
    Surface(
        tonalElevation = 3.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = tool == DrawingTool.BRUSH,
                    onClick = { onToolSelected(DrawingTool.BRUSH) },
                    label = { Text("Кисть") },
                    enabled = enabled
                )
                FilterChip(
                    selected = tool == DrawingTool.LINE,
                    onClick = { onToolSelected(DrawingTool.LINE) },
                    label = { Text("Линия") },
                    enabled = enabled
                )
                FilterChip(
                    selected = tool == DrawingTool.ERASER,
                    onClick = { onToolSelected(DrawingTool.ERASER) },
                    label = { Text("Ластик") },
                    enabled = enabled
                )
            }

            Spacer(modifier = Modifier.height(4.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Цвет",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold
                )

                Spacer(modifier = Modifier.width(16.dp))

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    drawingPalette.forEach { color ->
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(CircleShape)
                                .background(Color(color))
                                .border(
                                    width = if (color == selectedColor) 3.dp else 1.dp,
                                    color =
                                        if (color == selectedColor) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.outline
                                        },
                                    shape = CircleShape
                                )
                                .clickable(enabled = enabled) { onColorSelected(color) }
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(4.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Кисть",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold
                )

                Slider(
                    value = brushWidth,
                    onValueChange = onBrushWidthChange,
                    valueRange = 2f..24f,
                    enabled = enabled,
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 8.dp)
                )

                Text(
                    text = "${brushWidth.roundToInt()} px",
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.width(54.dp)
                )
            }
        }
    }
}

@Composable
private fun LoadingContent() {
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        CircularProgressIndicator()
    }
}

@Composable
private fun BoardNotFoundContent(onBack: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = "Доска не найдена",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold
        )

        Spacer(modifier = Modifier.height(16.dp))

        Button(onClick = onBack) {
            Text("Назад к списку")
        }
    }
}

@Composable
private fun InviteDialog(
    state: BoardUiState,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Пригласить на доску") },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (state.isInviteLoading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(28.dp),
                        strokeWidth = 2.dp
                    )
                }

                state.inviteError?.let { error ->
                    Text(
                        text = error,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall
                    )
                }

                state.inviteCode?.let { code ->
                    Text(
                        text = "Код приглашения",
                        style = MaterialTheme.typography.labelLarge
                    )
                    SelectionContainer {
                        Text(
                            text = code,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                state.inviteLink?.let { link ->
                    Text(
                        text = "Ссылка",
                        style = MaterialTheme.typography.labelLarge
                    )
                    SelectionContainer {
                        Text(
                            text = link,
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            }
        },
        confirmButton = {
            val shareText = state.inviteLink ?: state.inviteCode

            if (shareText != null) {
                TextButton(
                    onClick = {
                        shareInvite(context, shareText)
                    }
                ) {
                    Text("Поделиться")
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Закрыть")
            }
        }
    )
}

private fun shareInvite(context: Context, text: String) {
    val intent =
        Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
        }

    context.startActivity(Intent.createChooser(intent, "Пригласить на доску"))
}
