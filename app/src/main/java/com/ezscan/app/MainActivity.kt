package com.ezscan.app

import android.os.Bundle
import android.util.Log
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.ezscan.app.ui.camera.CameraScreen
import com.ezscan.app.ui.crop.AdjustScreen
import com.ezscan.app.ui.home.HomeScreen
import com.ezscan.app.ui.rememberPicture
import com.ezscan.app.ui.review.DocumentScreen
import org.opencv.android.OpenCVLoader

class MainActivity : ComponentActivity() {
    private val scan: ScanViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!OpenCVLoader.initLocal()) Log.e("ezscan", "OpenCV failed to load")
        enableEdgeToEdge()
        setContent {
            val colors = if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme()
            MaterialTheme(colorScheme = colors) {
                Surface(Modifier.fillMaxSize()) { Screens() }
            }
        }
    }

    @Composable
    private fun Screens() {
        BackHandler(enabled = scan.screen != Screen.Home) {
            when (scan.screen) {
                Screen.Adjust -> scan.cancelAdjust()
                is Screen.Camera -> scan.closeCamera()
                else -> scan.goHome()
            }
        }
        LaunchedEffect(scan.message) {
            scan.message?.let {
                Toast.makeText(this@MainActivity, it, Toast.LENGTH_LONG).show()
                scan.message = null
            }
        }
        LaunchedEffect(scan.toShare) {
            scan.toShare?.let {
                scan.toShare = null
                startActivity(it)
            }
        }
        // Android's own photo picker: the app only ever sees the photos that are chosen.
        val picker = rememberLauncherForActivityResult(
            ActivityResultContracts.PickMultipleVisualMedia(),
            onResult = scan::importPhotos,
        )
        val document = scan.open
        when (scan.screen) {
            Screen.Home -> HomeScreen(
                documents = scan.documents,
                cover = { scan.scanFile(it, it.pages.first()) },
                onOpen = scan::openDocument,
                onRename = scan::rename,
                onDelete = scan::delete,
                onCamera = { scan.openCamera() },
                onImport = {
                    picker.launch(
                        PickVisualMediaRequest.Builder()
                            .setMediaType(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            .setOrderedSelection(true)
                            .build(),
                    )
                },
            )
            is Screen.Camera -> CameraScreen(onCaptured = scan::onCaptured, onClose = scan::closeCamera)
            Screen.Pages -> if (document != null) {
                DocumentScreen(
                    document = document,
                    pageIndex = scan.pageIndex,
                    busy = scan.working > 0,
                    status = scan.progress,
                    scanFile = { scan.scanFile(document, it) },
                    onPageShown = scan::showPage,
                    onFilter = scan::setFilter,
                    onAdjust = scan::openAdjust,
                    onRetake = { scan.openCamera(Shot.RETAKE) },
                    onDeletePage = scan::deletePage,
                    onAddPage = { scan.openCamera(Shot.ADD_PAGE) },
                    onSave = scan::save,
                    onShare = scan::share,
                    onDone = scan::goHome,
                )
            } else {
                Waiting()
                // The first page couldn't be saved, so there is nothing to show.
                LaunchedEffect(scan.working) { if (scan.working == 0) scan.goHome() }
            }
            Screen.Adjust -> {
                val page = document?.pages?.getOrNull(scan.pageIndex) ?: return
                val photo = rememberPicture(scan.photoFile(document, page), 0, maxSide = 4096)
                if (photo == null) {
                    Waiting()
                } else {
                    AdjustScreen(photo, page.quad, onApply = scan::applyOutline, onCancel = scan::cancelAdjust)
                }
            }
        }
    }

    @Composable
    private fun Waiting() {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
    }

}
