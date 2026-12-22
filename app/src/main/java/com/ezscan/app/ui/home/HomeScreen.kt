package com.ezscan.app.ui.home

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LargeFloatingActionButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ezscan.app.R
import com.ezscan.app.data.Document
import com.ezscan.app.ui.rememberPicture
import java.io.File
import java.text.DateFormat
import java.util.Date

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    documents: List<Document>,
    cover: (Document) -> File,
    onOpen: (Document) -> Unit,
    onRename: (Document, String) -> Unit,
    onDelete: (Document) -> Unit,
    onCamera: () -> Unit,
    onImport: () -> Unit,
) {
    var renaming by remember { mutableStateOf<Document?>(null) }
    var deleting by remember { mutableStateOf<Document?>(null) }

    Scaffold(
        topBar = { TopAppBar(title = { Text("ezscan") }) },
        bottomBar = { ScanButtons(onCamera, onImport) },
    ) { padding ->
        if (documents.isEmpty()) {
            EmptyState(Modifier.fillMaxSize().padding(padding))
        } else {
            LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(vertical = 8.dp)) {
                items(documents, key = { it.id }) { document ->
                    DocumentRow(
                        document,
                        cover(document),
                        onOpen = { onOpen(document) },
                        onRename = { renaming = document },
                        onDelete = { deleting = document },
                    )
                }
            }
        }
    }

    renaming?.let { document ->
        // Opens with the old name selected, so typing replaces it.
        var name by remember(document) {
            mutableStateOf(TextFieldValue(document.name, TextRange(0, document.name.length)))
        }
        val focus = remember { FocusRequester() }
        AlertDialog(
            onDismissRequest = { renaming = null },
            title = { Text("Rename") },
            text = {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    modifier = Modifier.focusRequester(focus),
                    singleLine = true,
                )
                LaunchedEffect(Unit) { focus.requestFocus() }
            },
            confirmButton = {
                TextButton(
                    enabled = name.text.isNotBlank(),
                    onClick = {
                        onRename(document, name.text)
                        renaming = null
                    },
                ) { Text("Rename") }
            },
            dismissButton = { TextButton(onClick = { renaming = null }) { Text("Cancel") } },
        )
    }

    deleting?.let { document ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Delete this document?") },
            text = { Text("\"${document.name}\" and its pages will be deleted. This can't be undone.") },
            confirmButton = {
                TextButton(onClick = {
                    onDelete(document)
                    deleting = null
                }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun DocumentRow(
    document: Document,
    cover: File,
    onOpen: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    val picture = rememberPicture(cover, document.pages.first().revision, maxSide = 320)
    val count = document.pages.size
    val date = remember(document.created) {
        DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(document.created))
    }
    Box {
        ListItem(
            modifier = Modifier.combinedClickable(onClick = onOpen, onLongClick = { menu = true }),
            leadingContent = {
                Box(Modifier.size(56.dp, 72.dp).background(MaterialTheme.colorScheme.surfaceVariant)) {
                    if (picture != null) {
                        Image(
                            bitmap = picture,
                            contentDescription = null,
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Crop,
                        )
                    }
                }
            },
            headlineContent = { Text(document.name, maxLines = 2, overflow = TextOverflow.Ellipsis) },
            supportingContent = { Text("$date · $count ${if (count == 1) "page" else "pages"}") },
        )
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            DropdownMenuItem(
                text = { Text("Rename") },
                onClick = {
                    menu = false
                    onRename()
                },
            )
            DropdownMenuItem(
                text = { Text("Delete") },
                onClick = {
                    menu = false
                    onDelete()
                },
            )
        }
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
