package com.example.collabdraw.ui.board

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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke as DrawStroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.collabdraw.data.model.Stroke
import com.example.collabdraw.data.model.StrokePoint
import com.example.collabdraw.data.remote.BoardConnectionState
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
                    IconButton(
                        onClick = { showClearDialog = true },
                        enabled = !state.isLoading && state.strokes.isNotEmpty()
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
                                onStrokeFinished = viewModel::addStroke,
                                modifier = Modifier.fillMaxSize()
                            )

                            if (state.connectionState != BoardConnectionState.CONNECTED) {
                                ConnectionBanner(
                                    state = state.connectionState,
                                    modifier = Modifier.align(Alignment.TopCenter)
                                )
                            }
                        }

                        DrawingToolbar(
                            selectedColor = selectedColor,
                            onColorSelected = { selectedColor = it },
                            brushWidth = brushWidth,
                            onBrushWidthChange = { brushWidth = it }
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
    onStrokeFinished: (Stroke) -> Unit,
    modifier: Modifier = Modifier
) {
    var currentStroke by remember { mutableStateOf<Stroke?>(null) }

    Box(
        modifier = modifier
            .background(Color.White)
            .pointerInput(selectedColor, brushWidth) {
                detectDragGestures(
                    onDragStart = { offset ->
                        currentStroke =
                            Stroke(
                                id = UUID.randomUUID().toString(),
                                colorArgb = selectedColor,
                                width = brushWidth,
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
                text = "Рисуйте пальцем по холсту",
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
    onBrushWidthChange: (Float) -> Unit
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
                                .clickable { onColorSelected(color) }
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

private fun DrawScope.drawStroke(stroke: Stroke) {
    val firstPoint = stroke.points.firstOrNull() ?: return
    val color = Color(stroke.colorArgb)
    val width = stroke.width.coerceAtLeast(1f)

    if (stroke.points.size == 1) {
        drawCircle(
            color = color,
            radius = width / 2f,
            center = Offset(firstPoint.x, firstPoint.y)
        )
        return
    }

    val path =
        Path().apply {
            moveTo(firstPoint.x, firstPoint.y)

            stroke.points.drop(1).forEach { point ->
                lineTo(point.x, point.y)
            }
        }

    drawPath(
        path = path,
        color = color,
        style = DrawStroke(
            width = width,
            cap = StrokeCap.Round,
            join = StrokeJoin.Round
        )
    )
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
