package com.ezscan.app

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.ezscan.app.data.Document
import com.ezscan.app.data.Library
import com.ezscan.app.data.Page
import com.ezscan.app.data.loadPicked
import com.ezscan.app.export.Format
import com.ezscan.app.export.IMAGE_FOLDER
import com.ezscan.app.export.PDF_FOLDER
import com.ezscan.app.export.saveToPhone
import com.ezscan.app.export.shareIntent
import com.ezscan.app.scan.Filter
import com.ezscan.app.scan.Quad
import com.ezscan.app.ui.camera.Capture
import com.ezscan.app.ui.camera.findPage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** What the next photo is for. */
enum class Shot { NEW_DOCUMENT, ADD_PAGE, RETAKE }

sealed interface Screen {
    data object Home : Screen
    data class Camera(val shot: Shot) : Screen
    data object Pages : Screen
    data object Adjust : Screen
}

/** Which screen is showing, and the saved documents. Survives the screen being rebuilt. */
class ScanViewModel(application: Application) : AndroidViewModel(application) {
    private val library = Library(File(application.filesDir, "documents"))

    /** One file job at a time, in the order asked for. */
    private val files = Dispatchers.IO.limitedParallelism(1)

    var screen by mutableStateOf<Screen>(Screen.Home)
        private set

    var documents by mutableStateOf(emptyList<Document>())
        private set

    private var openId by mutableStateOf<String?>(null)

    /** The page being looked at in the open document. */
    var pageIndex by mutableIntStateOf(0)
        private set

    /** How many pages are still being processed. */
    var working by mutableIntStateOf(0)
        private set

    /** How far an import has got, to show while it runs. */
    var progress by mutableStateOf<String?>(null)
        private set

    /** Something the user should be told, such as where a file went or what went wrong. */
    var message by mutableStateOf<String?>(null)

    /** A share pop-up waiting to be shown. */
    var toShare by mutableStateOf<Intent?>(null)

    val open: Document? get() = documents.find { it.id == openId }
    private val openPage: Page? get() = open?.pages?.getOrNull(pageIndex)

    init {
        inBackground("Couldn't read your saved scans", { library.all() }) { saved ->
            documents = sorted((documents + saved).distinctBy { it.id })
        }
    }

    fun photoFile(document: Document, page: Page) = library.photo(document.id, page.id)

    fun scanFile(document: Document, page: Page) = library.scan(document.id, page.id)

    fun openCamera(shot: Shot = Shot.NEW_DOCUMENT) {
        screen = Screen.Camera(shot)
    }

    fun closeCamera() {
        val shot = (screen as? Screen.Camera)?.shot
        screen = if (shot == null || shot == Shot.NEW_DOCUMENT) Screen.Home else Screen.Pages
    }

    /** Saves a new photo straight away, so a scan can't be lost by leaving the app. */
    fun onCaptured(capture: Capture) {
        val shot = (screen as? Screen.Camera)?.shot ?: return
        val existing = if (shot == Shot.NEW_DOCUMENT) null else open
        val replaced = if (shot == Shot.RETAKE) openPage else null
        val documentId = existing?.id ?: library.newId()
        val filter = openPage?.takeIf { existing != null }?.filter ?: Filter.ENHANCED
        val page = Page(library.newId(), capture.quad, filter)
        val created = System.currentTimeMillis()
        openId = documentId
        if (existing == null) pageIndex = 0
        screen = Screen.Pages
        inBackground("Couldn't save that scan", {
            library.savePhoto(documentId, page.id, capture.photo)
            library.render(documentId, page)
        }) {
            val document = documents.find { it.id == documentId }
                ?: if (existing == null) {
                    Document(documentId, defaultName(created), created, emptyList())
                } else {
                    // Deleted while this page was processing: don't bring it back.
                    inFiles { library.delete(documentId) }
                    return@inBackground
                }
            val at = document.pages.indexOfFirst { it.id == replaced?.id }
            val pages = document.pages.toMutableList()
            if (at >= 0) pages[at] = page else pages.add(page)
            put(document.copy(pages = pages))
            if (at >= 0) inFiles { library.deletePage(documentId, replaced!!.id) }
            if (openId == documentId) pageIndex = pages.indexOf(page)
        }
    }

    /** Photos picked from the phone become the pages of one new document, in the order picked. */
    fun importPhotos(photos: List<Uri>) {
        if (photos.isEmpty()) return
        val documentId = library.newId()
        val created = System.currentTimeMillis()
        openId = documentId
        pageIndex = 0
        screen = Screen.Pages
        working++
        viewModelScope.launch {
            var added = 0
            var failed = 0
            try {
                for ((number, photo) in photos.withIndex()) {
                    progress = "Adding photo ${number + 1} of ${photos.size}"
                    val page = try {
                        withContext(files) { importPage(documentId, photo) }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Log.w("ezscan", "Could not import a photo", e)
                        failed++
                        continue
                    }
                    val document = documents.find { it.id == documentId }
                    // Deleted while the import was still running: stop, and don't bring it back.
                    if (document == null && added > 0) break
                    put(
                        document?.copy(pages = document.pages + page)
                            ?: Document(documentId, defaultName(created), created, listOf(page)),
                    )
                    added++
                }
            } finally {
                progress = null
                working--
            }
            if (documents.none { it.id == documentId }) inFiles { library.delete(documentId) }
            if (failed > 0) {
                message = if (photos.size == 1) "Couldn't open that photo"
                else "Couldn't open $failed of the ${photos.size} photos"
            }
        }
    }

    /** Finds the page in a picked photo, or keeps the whole photo if there is none to find. */
    private fun importPage(documentId: String, uri: Uri): Page {
        val photo = loadPicked(getApplication<Application>().contentResolver, uri)
        val page = Page(library.newId(), findPage(photo) ?: Quad.FULL, Filter.ENHANCED)
        try {
            library.savePhoto(documentId, page.id, photo)
            library.render(documentId, page)
        } catch (e: Exception) {
            library.deletePage(documentId, page.id)
            throw e
        }
        return page
    }

    fun openDocument(document: Document) {
        openId = document.id
        pageIndex = 0
        screen = Screen.Pages
    }

    fun showPage(index: Int) {
        pageIndex = index
    }

    fun setFilter(filter: Filter) {
        val page = openPage ?: return
        if (page.filter != filter) redraw(page.copy(filter = filter))
    }

    /** Turns the page a quarter turn clockwise. */
    fun rotate() {
        val page = openPage ?: return
        redraw(page.copy(turns = (page.turns + 1) % 4))
    }

    fun openAdjust() {
        screen = Screen.Adjust
    }

    fun cancelAdjust() {
        screen = Screen.Pages
    }

    fun applyOutline(quad: Quad) {
        val page = openPage
        screen = Screen.Pages
        if (page != null && page.quad != quad) redraw(page.copy(quad = quad))
    }

    fun deletePage() {
        val document = open ?: return
        val page = openPage ?: return
        if (document.pages.size == 1) {
            delete(document)
            goHome()
        } else {
            val pages = document.pages - page
            pageIndex = pageIndex.coerceAtMost(pages.lastIndex)
            put(document.copy(pages = pages))
            inFiles { library.deletePage(document.id, page.id) }
        }
    }

    fun rename(document: Document, name: String) {
        val now = documents.find { it.id == document.id } ?: return
        if (name.isNotBlank()) put(now.copy(name = name.trim()))
    }

    fun delete(document: Document) {
        documents = documents.filterNot { it.id == document.id }
        inFiles { library.delete(document.id) }
    }

    fun save(format: Format) {
        val document = open ?: return
        val scans = document.pages.map { library.scan(document.id, it.id) }
        inBackground("Couldn't save to your phone", {
            saveToPhone(getApplication(), document.name, scans, format)
        }) {
            message = when {
                format == Format.PDF -> "PDF saved to $PDF_FOLDER"
                scans.size == 1 -> "Image saved to $IMAGE_FOLDER"
                else -> "${scans.size} images saved to $IMAGE_FOLDER"
            }
        }
    }

    fun share(format: Format) {
        val document = open ?: return
        val scans = document.pages.map { library.scan(document.id, it.id) }
        inBackground("Couldn't prepare the files to share", {
            shareIntent(getApplication(), document.name, scans, format)
        }) { toShare = it }
    }

    fun goHome() {
        screen = Screen.Home
    }

    private fun redraw(page: Page) {
        val document = open ?: return
        put(document.withPage(page))
        inBackground("Couldn't update that page", { library.render(document.id, page) }) {
            val now = documents.find { it.id == document.id } ?: return@inBackground
            val current = now.pages.find { it.id == page.id } ?: return@inBackground
            put(now.withPage(current.copy(revision = current.revision + 1)))
        }
    }

    private fun Document.withPage(page: Page) = copy(pages = pages.map { if (it.id == page.id) page else it })

    private fun put(document: Document) {
        documents = sorted(documents.filterNot { it.id == document.id } + document)
        inFiles { library.save(document) }
    }

    private fun sorted(list: List<Document>) = list.sortedByDescending { it.created }

    private fun defaultName(created: Long) =
        "Scan " + SimpleDateFormat("d MMM yyyy, HH:mm", Locale.getDefault()).format(Date(created))

    private fun inFiles(job: () -> Unit) {
        viewModelScope.launch(files) {
            runCatching(job).onFailure {
                Log.e("ezscan", "Could not save a change", it)
                message = "Couldn't save that change"
            }
        }
    }

    private fun <T> inBackground(failure: String, job: () -> T, then: (T) -> Unit) {
        working++
        viewModelScope.launch {
            try {
                then(withContext(files) { job() })
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("ezscan", failure, e)
                message = failure
            } finally {
                working--
            }
        }
    }
}
