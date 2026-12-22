package com.ezscan.app

import android.os.Bundle
import android.util.Log
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.ezscan.app.ui.camera.CameraScreen
import com.ezscan.app.ui.crop.AdjustScreen
import com.ezscan.app.ui.home.HomeScreen
import com.ezscan.app.ui.review.ResultScreen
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
                Screen.Result -> scan.openCamera()
                else -> scan.goHome()
            }
        }
        when (scan.screen) {
            Screen.Home -> HomeScreen(
                onCamera = scan::openCamera,
                onImport = { notYet("Import") },
            )
            Screen.Camera -> CameraScreen(onCaptured = scan::onCaptured, onClose = scan::goHome)
            Screen.Result -> {
                val page = scan.page
                if (page == null) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                } else {
                    ResultScreen(
                        page,
                        onRetake = scan::openCamera,
                        onAdjust = scan::openAdjust,
                        onDone = scan::goHome,
                    )
                }
            }
            Screen.Adjust -> scan.capture?.let {
                AdjustScreen(it, onApply = scan::applyOutline, onCancel = scan::cancelAdjust)
            }
        }
    }

    private fun notYet(feature: String) {
        Toast.makeText(this, "$feature isn't built yet", Toast.LENGTH_SHORT).show()
    }
}
