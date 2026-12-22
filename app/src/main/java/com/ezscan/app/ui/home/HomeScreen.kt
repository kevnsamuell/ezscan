package com.ezscan.app.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LargeFloatingActionButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.ezscan.app.R

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(onCamera: () -> Unit, onImport: () -> Unit) {
    Scaffold(
        topBar = { TopAppBar(title = { Text("ezscan") }) },
        bottomBar = { ScanButtons(onCamera, onImport) },
    ) { padding ->
        // Saved documents will be listed here once scanning can save them.
        EmptyState(Modifier.fillMaxSize().padding(padding))
    }
}

@Composable
private fun EmptyState(modifier: Modifier) {
    Column(
        modifier = modifier.padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_document),
            contentDescription = null,
            modifier = Modifier.size(72.dp),
            tint = MaterialTheme.colorScheme.outline,
        )
        Text(
            "No scans yet",
            modifier = Modifier.padding(top = 16.dp),
            style = MaterialTheme.typography.titleLarge,
        )
        Text(
            "Use the camera to scan a document, or import a photo.",
            modifier = Modifier.padding(top = 8.dp),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

/** Camera sits in the exact middle; the smaller Import button sits to its right. */
@Composable
private fun ScanButtons(onCamera: () -> Unit, onImport: () -> Unit) {
    Box(
        modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = 24.dp),
        contentAlignment = Alignment.Center,
    ) {
        LargeFloatingActionButton(onClick = onCamera) {
            Icon(
                painter = painterResource(R.drawable.ic_camera),
                contentDescription = "Scan with camera",
                modifier = Modifier.size(36.dp),
            )
        }
        FilledTonalIconButton(
            onClick = onImport,
            modifier = Modifier.offset(x = 92.dp).size(56.dp),
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_import),
                contentDescription = "Import images",
            )
        }
    }
}
