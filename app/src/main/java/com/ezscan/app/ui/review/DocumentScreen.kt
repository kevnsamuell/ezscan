package com.ezscan.app.ui.review

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ezscan.app.R
import com.ezscan.app.data.Document
import com.ezscan.app.data.Page
import com.ezscan.app.export.Format
import com.ezscan.app.scan.Filter
import com.ezscan.app.ui.rememberPicture
import java.io.File

/** The pages of one document: look through them, change their look, add or redo them. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DocumentScreen(
    document: Document,
    pageIndex: Int,
    busy: Boolean,
    status: String?,
    scanFile: (Page) -> File,
    onPageShown: (Int) -> Unit,
    onFilter: (Filter) -> Unit,
    onAdjust: () -> Unit,
    onRotate: () -> Unit,
    onRetake: () -> Unit,
    onDeletePage: () -> Unit,
    onAddPage: () -> Unit,
    onSave: (Format) -> Unit,
    onShare: (Format) -> Unit,
    onDone: () -> Unit,
) {
    val pages = document.pages
    // The pager asks for the page count and each page's details at its own times, so all of
    // them read this one value. Otherwise they can disagree just after a page is added.
    val latest by rememberUpdatedState(pages)
    val pager = rememberPagerState(initialPage = pageIndex) { latest.size }
    val shown by rememberUpdatedState(onPageShown)
    var confirmDelete by remember { mutableStateOf(false) }
    val page = pages.getOrNull(pageIndex) ?: pages.last()

    LaunchedEffect(pageIndex, pages.size) {
        if (pager.currentPage != pageIndex) pager.scrollToPage(pageIndex)
    }
    LaunchedEffect(pager) { snapshotFlow { pager.settledPage }.collect { shown(it) } }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(document.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                actions = { TextButton(onClick = onDone) { Text("Done") } },
            )        },
        bottomBar = {
            Column(
                Modifier.fillMaxWidth().navigationBarsPadding().padding(start = 16.dp, end = 16.dp, bottom = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(status ?: "Page ${pages.indexOf(page) + 1} of ${pages.size}")
                Row(
                    Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Filter.entries.forEach { filter ->
                        FilterChip(
                            selected = page.filter == filter,
                            onClick = { onFilter(filter) },
                            enabled = !busy,
                            label = { Text(filter.label) },
                        )
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    PageAction("Retake", R.drawable.ic_retake, !busy, onRetake)
                    PageAction("Rotate", R.drawable.ic_rotate, !busy, onRotate)
                    PageAction("Crop", R.drawable.ic_crop, !busy, onAdjust)
                    PageAction("Delete", R.drawable.ic_delete, !busy) { confirmDelete = true }
                }
                OutlinedButton(onClick = onAddPage, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                    Text("Add page")
                }
                // The four ways out of the app, each acting on the whole document.
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    FilledTonalButton(onClick = { onSave(Format.PDF) }, enabled = !busy, modifier = Modifier.weight(1f)) {
                        Text("Save as PDF")
                    }
                    FilledTonalButton(onClick = { onSave(Format.IMAGES) }, enabled = !busy, modifier = Modifier.weight(1f)) {
                        Text("Save as image")
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Button(onClick = { onShare(Format.PDF) }, enabled = !busy, modifier = Modifier.weight(1f)) {
                        Text("Share as PDF")
                    }
                    Button(onClick = { onShare(Format.IMAGES) }, enabled = !busy, modifier = Modifier.weight(1f)) {
                        Text("Share as image")
                    }
                }
            }
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
            HorizontalPager(pager, Modifier.fillMaxSize(), key = { latest.getOrNull(it)?.id ?: it }) { index ->
                val each = latest.getOrNull(index) ?: return@HorizontalPager
                val picture = rememberPicture(scanFile(each), each.revision, maxSide = 2048)
                Box(Modifier.fillMaxSize().padding(16.dp), contentAlignment = Alignment.Center) {
                    if (picture == null) {
                        CircularProgressIndicator()
                    } else {
                        Image(
                            bitmap = picture,
                            contentDescription = "Page ${index + 1}",
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Fit,
                        )
                    }
                }
            }
            if (busy) CircularProgressIndicator()
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete this page?") },
            text = {
                Text(
                    if (pages.size == 1) "It is the only page, so the whole document will be deleted."
                    else "This can't be undone.",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    onDeletePage()
                }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
        )
    }
}

/** One thing to do with the page: its name with its picture beneath. */
@Composable
private fun PageAction(label: String, @DrawableRes icon: Int, enabled: Boolean, onClick: () -> Unit) {
    TextButton(onClick = onClick, enabled = enabled) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(label)
            // The name already says what the button does, so the picture is silent.
            Icon(painterResource(icon), contentDescription = null, modifier = Modifier.padding(top = 4.dp).size(24.dp))
        }
    }
}
