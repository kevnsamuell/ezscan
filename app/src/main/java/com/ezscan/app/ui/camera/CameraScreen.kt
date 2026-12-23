package com.ezscan.app.ui.camera

import android.Manifest
import android.content.pm.PackageManager
import android.util.Log
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.CameraState
import androidx.camera.core.DisplayOrientedMeteringPointFactory
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.lifecycle.awaitInstance
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.content.ContextCompat
import androidx.lifecycle.Observer
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.ezscan.app.scan.Quad
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import java.util.concurrent.Executors
import kotlin.math.roundToInt

private const val TAG = "ezscan"

/** Frames without a page before the outline goes back to the default frame. */
private const val LOST_AFTER = 3

@Composable
fun CameraScreen(onCaptured: (Capture) -> Unit, onClose: () -> Unit) {
    val context = LocalContext.current
    var granted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED,
        )
    }
    var asked by remember { mutableStateOf(false) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        granted = it
        asked = true
    }
    DisposableEffect(Unit) {
        if (!granted) ask.launch(Manifest.permission.CAMERA)
        onDispose {}
    }

    Box(Modifier.fillMaxSize().background(Color.Black).systemBarsPadding()) {
        if (granted) {
            Viewfinder(onCaptured)
        } else {
            Column(
                Modifier.align(Alignment.Center).padding(32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Text(
                    if (asked) "Camera access is off. Allow it for ezscan in your phone's settings, or try again."
                    else "ezscan needs the camera to scan.",
                    color = Color.White,
                    textAlign = TextAlign.Center,
                )
                Button(onClick = { ask.launch(Manifest.permission.CAMERA) }) { Text("Allow camera") }
            }
        }
        TextButton(onClick = onClose, modifier = Modifier.align(Alignment.TopStart)) {
            Text("Close", color = Color.White)
        }
    }
}

@Composable
private fun Viewfinder(onCaptured: (Capture) -> Unit) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val worker = remember { Executors.newSingleThreadExecutor() }
    val main = remember { ContextCompat.getMainExecutor(context) }
    var live by remember { mutableStateOf<LiveFrame?>(null) }
    val pageFound by remember { derivedStateOf { live?.page != null } }
    var busy by remember { mutableStateOf(false) }
    var controls by remember { mutableStateOf<Camera?>(null) }
    // Where the user last tapped to focus, while the ring is shown there.
    var focusedAt by remember { mutableStateOf<Offset?>(null) }
    val display = LocalView.current.display
    LaunchedEffect(focusedAt) {
        if (focusedAt != null) {
            delay(1200)
            focusedAt = null
        }
    }

    var settings by remember { mutableStateOf(loadCameraSettings(context)) }
    fun change(to: CameraSettings) {
        settings = to
        saveCameraSettings(context, to)
    }
    val shape = settings.shape
    val quality = settings.quality

    // There is no separate preview: the screen shows the very frames that are analyzed.
    // They stay small whatever the photo's resolution, to keep the outline quick.
    val frames = remember(shape) {
        ImageAnalysis.Builder()
            .setResolutionSelector(resolutionSelector(shape, 1280))
            .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
            .setOutputImageRotationEnabled(true)
            .build()
    }
    val camera = remember(shape, quality) {
        ImageCapture.Builder()
            .setResolutionSelector(resolutionSelector(shape, quality.longSide))
            // A scan is worth a short wait: let focus and exposure settle first.
            .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
            .build()
    }
    val hasFlash = controls?.cameraInfo?.hasFlashUnit() == true
    SideEffect { camera.flashMode = settings.flash.mode }
    // The light goes out whenever the camera closes, such as on leaving the app, so it is
    // set again each time the camera opens.
    DisposableEffect(controls, settings.flash) {
        val bound = controls
        val observer = Observer<CameraState> {
            if (bound != null && it.type == CameraState.Type.OPEN && bound.cameraInfo.hasFlashUnit()) {
                bound.cameraControl.enableTorch(settings.flash.torch)
            }
        }
        bound?.cameraInfo?.cameraState?.observe(owner, observer)
        onDispose { bound?.cameraInfo?.cameraState?.removeObserver(observer) }
    }

    DisposableEffect(Unit) {
        onDispose { worker.shutdown() }
    }

    DisposableEffect(frames) {
        var last: Quad? = null
        var missed = 0
        frames.setAnalyzer(worker) { image ->
            image.use {
                runCatching {
                    val picture = uprightPicture(it)
                    val quad = findPage(picture)
                    if (quad != null) {
                        missed = 0
                        val before = last
                        // Only smooth away tiny jitter. Real movement is followed at once.
                        last = if (before != null && before.isCloseTo(quad, 0.012f)) before.towards(quad, 0.5f) else quad
                    } else if (++missed >= LOST_AFTER) {
                        last = null
                    }
                    val frame = LiveFrame(picture.asImageBitmap(), last)
                    main.execute { live = frame }
                }.onFailure { e -> Log.w(TAG, "Could not read a camera frame", e) }
            }
        }
        onDispose {
            frames.clearAnalyzer()
        }
    }

    // Changing the shape or resolution starts the camera again with the new choice.
    LaunchedEffect(owner, frames, camera) {
        val provider = ProcessCameraProvider.awaitInstance(context)
        try {
            controls = provider.bindToLifecycle(owner, CameraSelector.DEFAULT_BACK_CAMERA, frames, camera)
        } catch (e: Exception) {
            Log.e(TAG, "Could not start the camera", e)
            Toast.makeText(context, "Couldn't start the camera", Toast.LENGTH_SHORT).show()
            return@LaunchedEffect
        }
        try {
            awaitCancellation()
        } finally {
            controls = null
            provider.unbind(frames, camera)
        }
    }

    fun shoot() {
        busy = true
        val shown = live?.page ?: Quad.DEFAULT
        camera.takePicture(
            main,
            object : ImageCapture.OnImageCapturedCallback() {
                override fun onCaptureSuccess(image: ImageProxy) {
                    // The screen may have been closed while the photo was being taken.
                    if (worker.isShutdown) {
                        image.close()
                        return
                    }
                    worker.execute {
                        val result = image.use { runCatching { toCapture(it, shown) } }
                        main.execute {
                            result.onSuccess(onCaptured).onFailure { e ->
                                Log.e(TAG, "Could not process the photo", e)
                                busy = false
                                Toast.makeText(context, "Couldn't process that photo", Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                }

                override fun onError(exception: ImageCaptureException) {
                    Log.e(TAG, "Capture failed", exception)
                    busy = false
                    Toast.makeText(context, "Couldn't take the photo", Toast.LENGTH_SHORT).show()
                }
            },
        )
    }

    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        // The choices have a row of their own, so they never cover the picture.
        Row(
            Modifier.fillMaxWidth().height(48.dp),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (hasFlash) {
                Choice("Flash", Flash.entries, settings.flash, { "Flash ${it.label.lowercase()}" }, { it.label }, !busy) {
                    change(settings.copy(flash = it))
                }
            }
            Choice("Aspect ratio", Shape.entries, shape, { it.label }, { it.label }, !busy) {
                change(settings.copy(shape = it))
            }
            Choice("Resolution", Quality.entries, quality, { it.label }, { it.label }, !busy) {
                change(settings.copy(quality = it))
            }
        }
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            // The canvas takes the frame's own shape, so the picture is never stretched and
            // shows everything that will be in the photo.
            val ratio = live?.picture?.let { it.width.toFloat() / it.height } ?: shape.portrait
            Canvas(
                Modifier.aspectRatio(ratio).clipToBounds()
                    // Tap to focus on a spot.
                    .pointerInput(Unit) {
                        detectTapGestures { tap ->
                            val bound = controls ?: return@detectTapGestures
                            val points = DisplayOrientedMeteringPointFactory(
                                display, bound.cameraInfo, size.width.toFloat(), size.height.toFloat(),
                            )
                            bound.cameraControl.startFocusAndMetering(
                                FocusMeteringAction.Builder(points.createPoint(tap.x, tap.y)).build(),
                            )
                            focusedAt = tap
                        }
                    }
                    // Pinch to zoom.
                    .pointerInput(Unit) {
                        detectTransformGestures { _, _, pinch, _ ->
                            val bound = controls ?: return@detectTransformGestures
                            val zoom = bound.cameraInfo.zoomState.value ?: return@detectTransformGestures
                            if (pinch != 1f) {
                                bound.cameraControl.setZoomRatio(
                                    (zoom.zoomRatio * pinch).coerceIn(zoom.minZoomRatio, zoom.maxZoomRatio),
                                )
                            }
                        }
                    },
            ) {
                val frame = live
                if (frame != null) {
                    drawImage(frame.picture, dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()))
                }
                drawOutline(frame?.page)
                focusedAt?.let { drawCircle(Color.White, radius = 28.dp.toPx(), center = it, style = Stroke(2.dp.toPx())) }
            }
        }
        Text(
            if (pageFound) "Page found" else "Fit the page inside the frame",
            color = Color.White,
        )
        Box(Modifier.padding(24.dp).size(80.dp), contentAlignment = Alignment.Center) {
            if (busy) {
                CircularProgressIndicator(color = Color.White)
            } else {
                FilledIconButton(
                    onClick = ::shoot,
                    // Not while the camera is starting or changing over.
                    enabled = controls != null,
                    modifier = Modifier.fillMaxSize().semantics { contentDescription = "Take photo" },
                    shape = CircleShape,
                    colors = IconButtonDefaults.filledIconButtonColors(containerColor = Color.White),
                ) {}
            }
        }
    }
}

/** A button showing the current choice, which opens a list of the others. */
@Composable
private fun <T> Choice(
    title: String,
    options: List<T>,
    selected: T,
    shown: (T) -> String,
    listed: (T) -> String,
    enabled: Boolean,
    onSelect: (T) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    Box {
        TextButton(onClick = { open = true }, enabled = enabled) { Text(shown(selected), color = Color.White) }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            Text(title, Modifier.padding(horizontal = 12.dp, vertical = 4.dp), fontWeight = FontWeight.Bold)
            options.forEach { option ->
                DropdownMenuItem(
                    text = { Text(listed(option)) },
                    trailingIcon = if (option == selected) ({ Text("✓") }) else null,
                    onClick = {
                        open = false
                        if (option != selected) onSelect(option)
                    },
                )
            }
        }
    }
}

private fun DrawScope.drawOutline(page: Quad?) {
    val quad = page ?: Quad.DEFAULT
    val color = if (page != null) Color(0xFF4ADE80) else Color.White
    val points = quad.corners.map { Offset(it.x * size.width, it.y * size.height) }
    val path = Path().apply {
        moveTo(points[0].x, points[0].y)
        points.drop(1).forEach { lineTo(it.x, it.y) }
        close()
    }
    drawPath(path, color.copy(alpha = 0.12f))
    drawPath(path, color, style = Stroke(width = 3.dp.toPx()))
    points.forEach { drawCircle(color, radius = 6.dp.toPx(), center = it) }
}
