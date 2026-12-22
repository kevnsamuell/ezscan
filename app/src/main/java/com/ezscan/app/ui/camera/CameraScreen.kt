package com.ezscan.app.ui.camera

import android.Manifest
import android.content.pm.PackageManager
import android.util.Log
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.view.CameraController
import androidx.camera.view.LifecycleCameraController
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.ezscan.app.scan.Quad
import java.util.concurrent.Executors

private const val TAG = "ezscan"

/** Frames without a page before the outline goes back to the default frame. */
private const val LOST_AFTER = 8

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
    var found by remember { mutableStateOf<Quad?>(null) }
    var busy by remember { mutableStateOf(false) }

    val controller = remember {
        LifecycleCameraController(context).apply {
            setEnabledUseCases(CameraController.IMAGE_CAPTURE or CameraController.IMAGE_ANALYSIS)
        }
    }

    DisposableEffect(controller, owner) {
        var missed = 0
        controller.setImageAnalysisAnalyzer(worker) { image ->
            val quad = image.use {
                runCatching { detectInFrame(it) }
                    .onFailure { e -> Log.w(TAG, "Page detection failed", e) }
                    .getOrNull()
            }
            main.execute {
                if (quad != null) {
                    missed = 0
                    val last = found
                    // Only smooth away tiny jitter. Any real movement is followed at once,
                    // so the outline doesn't trail behind the page.
                    found = if (last != null && last.isCloseTo(quad, 0.012f)) last.towards(quad, 0.5f) else quad
                } else if (++missed >= LOST_AFTER) {
                    found = null
                }
            }
        }
        controller.bindToLifecycle(owner)
        onDispose {
            controller.clearImageAnalysisAnalyzer()
            controller.unbind()
            worker.shutdown()
        }
    }

    fun shoot() {
        busy = true
        val shown = found ?: Quad.DEFAULT
        controller.takePicture(
            main,
            object : ImageCapture.OnImageCapturedCallback() {
                override fun onCaptureSuccess(image: ImageProxy) {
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
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            // 3:4 is the camera's own shape, so the preview shows everything it sees.
            Box(Modifier.fillMaxWidth().aspectRatio(3f / 4f)) {
                AndroidView(
                    factory = {
                        PreviewView(it).apply {
                            // Draws the preview in the same layer as the outline, so the
                            // two are always updated together.
                            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                            this.controller = controller
                        }
                    },
                    modifier = Modifier.fillMaxSize(),
                )
                Outline { found }
            }
        }
        Text(
            if (found != null) "Page found" else "Fit the page inside the frame",
            color = Color.White,
        )
        Box(Modifier.padding(24.dp).size(80.dp), contentAlignment = Alignment.Center) {
            if (busy) {
                CircularProgressIndicator(color = Color.White)
            } else {
                FilledIconButton(
                    onClick = ::shoot,
                    modifier = Modifier.fillMaxSize().semantics { contentDescription = "Take photo" },
                    shape = CircleShape,
                    colors = IconButtonDefaults.filledIconButtonColors(containerColor = Color.White),
                ) {}
            }
        }
    }
}

@Composable
private fun Outline(page: () -> Quad?) {
    Canvas(Modifier.fillMaxSize()) {
        // Read while drawing, so every new outline forces a redraw.
        val found = page()
        val quad = found ?: Quad.DEFAULT
        val color = if (found != null) Color(0xFF4ADE80) else Color.White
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
}
