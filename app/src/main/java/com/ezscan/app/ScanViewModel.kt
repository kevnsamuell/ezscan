package com.ezscan.app

import android.graphics.Bitmap
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ezscan.app.scan.straighten
import com.ezscan.app.ui.camera.Capture
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface Screen {
    data object Home : Screen
    data object Camera : Screen
    data object Result : Screen
}

/** Which screen is showing, and the scan in progress. Survives the screen being rebuilt. */
class ScanViewModel : ViewModel() {
    var screen by mutableStateOf<Screen>(Screen.Home)
        private set

    /** The photo and outline are kept so the outline can be adjusted later. */
    var capture: Capture? = null
        private set

    var page by mutableStateOf<Bitmap?>(null)
        private set

    private var work: Job? = null

    fun openCamera() {
        discard()
        screen = Screen.Camera
    }

    fun onCaptured(new: Capture) {
        capture = new
        screen = Screen.Result
        work = viewModelScope.launch {
            page = withContext(Dispatchers.Default) { straighten(new.photo, new.quad) }
        }
    }

    fun goHome() {
        discard()
        screen = Screen.Home
    }

    private fun discard() {
        work?.cancel()
        capture = null
        page = null
    }
}
