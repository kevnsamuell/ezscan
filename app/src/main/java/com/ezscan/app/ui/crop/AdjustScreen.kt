package com.ezscan.app.ui.crop

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.ezscan.app.scan.Pt
import com.ezscan.app.scan.Quad
import com.ezscan.app.ui.camera.Capture
import kotlin.math.roundToInt

private val OUTLINE = Color(0xFF4ADE80)

/** How much bigger the zoom window shows the photo than the main view does. */
private const val ZOOM = 3f

/** Drag the four corners of the outline on the original photo. */
@Composable
fun AdjustScreen(capture: Capture, onApply: (Quad) -> Unit, onCancel: () -> Unit) {
    val image = remember(capture.photo) { capture.photo.asImageBitmap() }
    var quad by remember(capture) { mutableStateOf(capture.quad) }

    Column(Modifier.fillMaxSize().background(Color.Black).systemBarsPadding()) {
        Editor(image, quad, onChange = { quad = it }, Modifier.weight(1f).fillMaxWidth())
        Row(
            Modifier.fillMaxWidth().padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedButton(onClick = onCancel) { Text("Cancel", color = Color.White) }
            TextButton(onClick = { quad = Quad.FULL }) { Text("Whole photo", color = Color.White) }
            Button(onClick = { onApply(quad) }, modifier = Modifier.weight(1f)) { Text("Apply") }
        }
    }
}

@Composable
private fun Editor(image: ImageBitmap, quad: Quad, onChange: (Quad) -> Unit, modifier: Modifier) {
    /** Index of the corner being dragged, and where the finger is. */
    var active by remember { mutableStateOf<Int?>(null) }
    var finger by remember { mutableStateOf(Offset.Zero) }
    val current = androidx.compose.runtime.rememberUpdatedState(quad)

    BoxWithConstraints(modifier) {
        val boxWidth = constraints.maxWidth.toFloat()
        val boxHeight = constraints.maxHeight.toFloat()
        val density = androidx.compose.ui.platform.LocalDensity.current
        // Space around the photo, so corners at its edge can still be grabbed.
        val margin = with(density) { 24.dp.toPx() }
        val scale = minOf((boxWidth - 2 * margin) / image.width, (boxHeight - 2 * margin) / image.height)
        val shown = Size(image.width * scale, image.height * scale)
        val origin = Offset((boxWidth - shown.width) / 2, (boxHeight - shown.height) / 2)
        fun onScreen(p: Pt) = origin + Offset(p.x * shown.width, p.y * shown.height)

        Canvas(
            Modifier.fillMaxSize().pointerInput(image, boxWidth, boxHeight) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    val corners = current.value.corners
                    val index = corners.indices.minBy { (onScreen(corners[it]) - down.position).getDistance() }
                    if ((onScreen(corners[index]) - down.position).getDistance() > 56.dp.toPx()) {
                        return@awaitEachGesture
                    }
                    // The corner moves with the finger from where it was, instead of jumping
                    // under the fingertip where it can't be seen.
                    var target = onScreen(corners[index])
                    active = index
                    finger = down.position
                    drag(down.id) { change ->
                        target += change.positionChange()
                        finger = change.position
                        val point = Pt(
                            ((target.x - origin.x) / shown.width).coerceIn(0f, 1f),
                            ((target.y - origin.y) / shown.height).coerceIn(0f, 1f),
                        )
                        val moved = current.value.withCorner(index, point)
                        if (moved.isConvex()) onChange(moved)
                        change.consume()
                    }
                    active = null
                }
            },
        ) {
            drawImage(
                image,
                dstOffset = IntOffset(origin.x.roundToInt(), origin.y.roundToInt()),
                dstSize = IntSize(shown.width.roundToInt(), shown.height.roundToInt()),
            )
            val points = quad.corners.map(::onScreen)
            drawOutline(points)
            points.forEachIndexed { i, point ->
                drawCircle(OUTLINE.copy(alpha = 0.35f), radius = 14.dp.toPx(), center = point)
                drawCircle(
                    if (i == active) Color.White else OUTLINE,
                    radius = 6.dp.toPx(),
                    center = point,
                )
            }
        }

        active?.let { index ->
            val size = with(density) { 140.dp.toPx() }
            val inset = with(density) { 12.dp.toPx() }
            // Top right, unless the finger is there and would cover it.
            val fingerAtTopRight = finger.x > boxWidth - size - 2 * inset && finger.y < size + 2 * inset
            ZoomWindow(
                image = image,
                quad = quad,
                corner = quad.corners[index],
                scale = scale * ZOOM,
                modifier = Modifier
                    .align(if (fingerAtTopRight) Alignment.TopStart else Alignment.TopEnd)
                    .padding(12.dp),
            )
        }
    }
}

/** A close-up of the photo around [corner], with a cross on the exact point. */
@Composable
private fun ZoomWindow(image: ImageBitmap, quad: Quad, corner: Pt, scale: Float, modifier: Modifier) {
    val side = 140.dp
    Canvas(modifier.size(side)) {
        val middle = Offset(size.width / 2, size.height / 2)
        // Where the photo's top left lands, so that the corner sits in the middle.
        val origin = middle - Offset(corner.x * image.width * scale, corner.y * image.height * scale)
        clipRect {
            drawRect(Color.DarkGray)
            drawImage(
                image,
                dstOffset = IntOffset(origin.x.roundToInt(), origin.y.roundToInt()),
                dstSize = IntSize((image.width * scale).roundToInt(), (image.height * scale).roundToInt()),
            )
            drawOutline(
                quad.corners.map { origin + Offset(it.x * image.width * scale, it.y * image.height * scale) },
                fill = false,
            )
            val arm = 12.dp.toPx()
            drawLine(Color.White, middle - Offset(arm, 0f), middle + Offset(arm, 0f), 1.5.dp.toPx())
            drawLine(Color.White, middle - Offset(0f, arm), middle + Offset(0f, arm), 1.5.dp.toPx())
        }
        drawRect(Color.White, style = Stroke(2.dp.toPx()))
    }
}

private fun DrawScope.drawOutline(points: List<Offset>, fill: Boolean = true) {
    val path = Path().apply {
        moveTo(points[0].x, points[0].y)
        points.drop(1).forEach { lineTo(it.x, it.y) }
        close()
    }
    if (fill) drawPath(path, OUTLINE.copy(alpha = 0.12f))
    drawPath(path, OUTLINE, style = Stroke(width = 2.dp.toPx()))
}
