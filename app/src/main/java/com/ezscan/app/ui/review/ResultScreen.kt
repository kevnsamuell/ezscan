package com.ezscan.app.ui.review

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp

/** Shows the straightened page. Filters, adjusting and saving come in later stages. */
@Composable
fun ResultScreen(page: Bitmap, onRetake: () -> Unit, onAdjust: () -> Unit, onDone: () -> Unit) {
    val image = remember(page) { page.asImageBitmap() }
    Scaffold(
        bottomBar = {
            Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 48.dp)) {
                OutlinedButton(onClick = onAdjust, modifier = Modifier.fillMaxWidth()) {
                    Text("Adjust outline")
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedButton(onClick = onRetake, modifier = Modifier.weight(1f)) { Text("Retake") }
                    Button(onClick = onDone, modifier = Modifier.weight(1f)) { Text("Done") }
                }
            }
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).padding(16.dp)) {
            Image(
                bitmap = image,
                contentDescription = "Scanned page",
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Fit,
            )
        }
    }
}
