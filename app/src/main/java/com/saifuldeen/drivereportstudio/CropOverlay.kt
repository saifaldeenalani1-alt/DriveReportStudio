package com.saifuldeen.drivereportstudio

import android.graphics.BitmapFactory
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.exifinterface.media.ExifInterface
import coil.compose.AsyncImage
import coil.request.ImageRequest
import java.io.File
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ZoomableImage(
    file: File,
    reloadTick: Int,
    isCurrentPage: Boolean,
    onZoomStateChanged: (Boolean) -> Unit,
) {
    val context = LocalContext.current
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }

    LaunchedEffect(isCurrentPage) {
        if (!isCurrentPage) {
            scale = 1f
            offset = Offset.Zero
            onZoomStateChanged(false)
        }
    }

    val transformState = rememberTransformableState { zoomChange, panChange, _ ->
        val newScale = (scale * zoomChange).coerceIn(1f, 4f)
        scale = newScale
        offset = if (newScale > 1f) {
            offset + panChange
        } else {
            Offset.Zero
        }
        onZoomStateChanged(newScale > 1.02f)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                detectTapGestures(
                    onDoubleTap = {
                        if (scale > 1.05f) {
                            scale = 1f
                            offset = Offset.Zero
                            onZoomStateChanged(false)
                        } else {
                            scale = 2.5f
                            onZoomStateChanged(true)
                        }
                    }
                )
            }
            .let { mod ->
                if (scale > 1.02f) {
                    mod.transformable(state = transformState)
                } else {
                    mod.transformable(
                        state = transformState,
                        canPan = { false },
                    )
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        AsyncImage(
            model = ImageRequest.Builder(context)
                .data(file)
                .memoryCacheKey("${file.absolutePath}_$reloadTick")
                .build(),
            contentDescription = file.name,
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer(
                    scaleX = scale,
                    scaleY = scale,
                    translationX = offset.x,
                    translationY = offset.y,
                ),
        )
    }
}

private enum class DragTarget {
    NONE, TOP_LEFT, TOP_RIGHT, BOTTOM_LEFT, BOTTOM_RIGHT, CENTER
}

@Composable
fun ImageCropOverlay(
    file: File,
    reloadTick: Int,
    onCancel: () -> Unit,
    onConfirmCrop: (Float, Float, Float, Float) -> Unit,
) {
    val context = LocalContext.current
    val density = LocalDensity.current

    val imageRatio = remember(file, reloadTick) {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, opts)
        var w = opts.outWidth.coerceAtLeast(1)
        var h = opts.outHeight.coerceAtLeast(1)
        val orientation = runCatching {
            ExifInterface(file.absolutePath).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL,
            )
        }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
        if (orientation == ExifInterface.ORIENTATION_ROTATE_90 ||
            orientation == ExifInterface.ORIENTATION_ROTATE_270
        ) {
            val tmp = w
            w = h
            h = tmp
        }
        w.toFloat() / h.toFloat()
    }

    var normLeft by remember { mutableFloatStateOf(0.08f) }
    var normTop by remember { mutableFloatStateOf(0.08f) }
    var normRight by remember { mutableFloatStateOf(0.92f) }
    var normBottom by remember { mutableFloatStateOf(0.92f) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .systemBarsPadding(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color.Black.copy(alpha = 0.8f))
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            TextButton(onClick = onCancel) {
                Icon(Icons.Default.Close, contentDescription = null, tint = Color.White)
                Spacer(Modifier.width(4.dp))
                Text("إلغاء", color = Color.White)
            }
            Text("اقتصاص الصورة", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp)
            Button(
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF107C41)),
                onClick = { onConfirmCrop(normLeft, normTop, normRight, normBottom) },
            ) {
                Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text("حفظ القص")
            }
        }

        BoxWithConstraints(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(16.dp),
            contentAlignment = Alignment.Center,
        ) {
            val boxW = with(density) { maxWidth.toPx() }
            val boxH = with(density) { maxHeight.toPx() }
            val boxRatio = if (boxH > 0f) boxW / boxH else 1f

            val dispW: Float
            val dispH: Float
            if (imageRatio > boxRatio) {
                dispW = boxW
                dispH = boxW / imageRatio
            } else {
                dispH = boxH
                dispW = boxH * imageRatio
            }
            val dispWdp = with(density) { dispW.toDp() }
            val dispHdp = with(density) { dispH.toDp() }

            Box(
                modifier = Modifier
                    .size(dispWdp, dispHdp)
            ) {
                AsyncImage(
                    model = ImageRequest.Builder(context)
                        .data(file)
                        .memoryCacheKey("${file.absolutePath}_$reloadTick")
                        .build(),
                    contentDescription = null,
                    contentScale = ContentScale.FillBounds,
                    modifier = Modifier.fillMaxSize(),
                )

                var activeTarget by remember { mutableStateOf(DragTarget.NONE) }
                val handleRadiusPx = with(density) { 28.dp.toPx() }

                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(dispW, dispH) {
                            detectDragGestures(
                                onDragStart = { pos ->
                                    val l = normLeft * dispW
                                    val t = normTop * dispH
                                    val r = normRight * dispW
                                    val b = normBottom * dispH

                                    activeTarget = when {
                                        abs(pos.x - l) <= handleRadiusPx && abs(pos.y - t) <= handleRadiusPx -> DragTarget.TOP_LEFT
                                        abs(pos.x - r) <= handleRadiusPx && abs(pos.y - t) <= handleRadiusPx -> DragTarget.TOP_RIGHT
                                        abs(pos.x - l) <= handleRadiusPx && abs(pos.y - b) <= handleRadiusPx -> DragTarget.BOTTOM_LEFT
                                        abs(pos.x - r) <= handleRadiusPx && abs(pos.y - b) <= handleRadiusPx -> DragTarget.BOTTOM_RIGHT
                                        pos.x in l..r && pos.y in t..b -> DragTarget.CENTER
                                        else -> DragTarget.NONE
                                    }
                                },
                                onDragEnd = { activeTarget = DragTarget.NONE },
                                onDragCancel = { activeTarget = DragTarget.NONE },
                                onDrag = { change, dragAmount ->
                                    change.consume()
                                    val dx = dragAmount.x / dispW
                                    val dy = dragAmount.y / dispH
                                    val minSize = 0.1f

                                    when (activeTarget) {
                                        DragTarget.TOP_LEFT -> {
                                            normLeft = (normLeft + dx).coerceIn(0f, normRight - minSize)
                                            normTop = (normTop + dy).coerceIn(0f, normBottom - minSize)
                                        }
                                        DragTarget.TOP_RIGHT -> {
                                            normRight = (normRight + dx).coerceIn(normLeft + minSize, 1f)
                                            normTop = (normTop + dy).coerceIn(0f, normBottom - minSize)
                                        }
                                        DragTarget.BOTTOM_LEFT -> {
                                            normLeft = (normLeft + dx).coerceIn(0f, normRight - minSize)
                                            normBottom = (normBottom + dy).coerceIn(normTop + minSize, 1f)
                                        }
                                        DragTarget.BOTTOM_RIGHT -> {
                                            normRight = (normRight + dx).coerceIn(normLeft + minSize, 1f)
                                            normBottom = (normBottom + dy).coerceIn(normTop + minSize, 1f)
                                        }
                                        DragTarget.CENTER -> {
                                            val w = normRight - normLeft
                                            val h = normBottom - normTop
                                            val nl = (normLeft + dx).coerceIn(0f, 1f - w)
                                            val nt = (normTop + dy).coerceIn(0f, 1f - h)
                                            normLeft = nl
                                            normTop = nt
                                            normRight = nl + w
                                            normBottom = nt + h
                                        }
                                        DragTarget.NONE -> {}
                                    }
                                }
                            )
                        }
                ) {
                    val l = normLeft * size.width
                    val t = normTop * size.height
                    val r = normRight * size.width
                    val b = normBottom * size.height
                    val dim = Color.Black.copy(alpha = 0.55f)

                    drawRect(dim, Offset.Zero, Size(size.width, t))
                    drawRect(dim, Offset(0f, b), Size(size.width, size.height - b))
                    drawRect(dim, Offset(0f, t), Size(l, b - t))
                    drawRect(dim, Offset(r, t), Size(size.width - r, b - t))

                    drawRect(
                        color = Color.White,
                        topLeft = Offset(l, t),
                        size = Size(max(1f, r - l), max(1f, b - t)),
                        style = Stroke(width = 3f),
                    )

                    val cornerR = 12f
                    listOf(Offset(l, t), Offset(r, t), Offset(l, b), Offset(r, b)).forEach { pt ->
                        drawCircle(Color.White, radius = cornerR, center = pt)
                        drawCircle(Color(0xFF0F6CBD), radius = cornerR - 3f, center = pt)
                    }
                }
            }
        }
    }
}
