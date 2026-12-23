package com.ezscan.app.data

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.util.Log
import androidx.core.graphics.scale
import com.ezscan.app.scan.Filter
import com.ezscan.app.scan.Pt
import com.ezscan.app.scan.Quad
import com.ezscan.app.scan.applyFilter
import com.ezscan.app.scan.straighten
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.util.UUID
import kotlin.math.max
import kotlin.math.roundToInt

/** The longest side kept of a photo, so saved documents don't grow without limit. */
const val PHOTO_SIDE = 4096

/**
 * One page: where the outline is on its photo and how it should look. [revision] goes up
 * each time the finished scan is redrawn, so the screen knows to load it again. [turns] is
 * how many quarter turns clockwise the straightened page is rotated.
 */
data class Page(val id: String, val quad: Quad, val filter: Filter, val revision: Int = 0, val turns: Int = 0)

data class Document(val id: String, val name: String, val created: Long, val pages: List<Page>)

/**
 * Saved documents. Each is a folder holding a small text file, and for every page the
 * original photo (so the outline can be changed later) and the finished scan.
 */
class Library(private val root: File) {
    fun newId(): String = UUID.randomUUID().toString()

    fun photo(documentId: String, pageId: String) = File(folder(documentId), "$pageId.jpg")

    fun scan(documentId: String, pageId: String) = File(folder(documentId), "$pageId.scan.jpg")

    /** Newest first. A folder that can't be read is skipped rather than failing the list. */
    fun all(): List<Document> = root.listFiles().orEmpty()
        .mapNotNull { folder ->
            val file = File(folder, INDEX)
            if (!file.exists()) return@mapNotNull null
            runCatching { read(folder.name, file.readText()) }
                .onFailure { Log.w("ezscan", "Could not read a saved document", it) }
                .getOrNull()
        }
        .sortedByDescending { it.created }

    fun save(document: Document) {
        val pages = JSONArray()
        document.pages.forEach { page ->
            val corners = JSONArray()
            page.quad.corners.forEach { corners.put(it.x.toDouble()).put(it.y.toDouble()) }
            pages.put(
                JSONObject()
                    .put("id", page.id)
                    .put("quad", corners)
                    .put("filter", page.filter.name)
                    .put("revision", page.revision)
                    .put("turns", page.turns),
            )
        }
        val json = JSONObject()
            .put("name", document.name)
            .put("created", document.created)
            .put("pages", pages)
        replace(File(folder(document.id), INDEX)) { it.writeText(json.toString()) }
    }

    fun savePhoto(documentId: String, pageId: String, photo: Bitmap) {
        val longest = max(photo.width, photo.height)
        val kept = if (longest <= PHOTO_SIDE) {
            photo
        } else {
            val by = PHOTO_SIDE.toFloat() / longest
            photo.scale((photo.width * by).roundToInt(), (photo.height * by).roundToInt())
        }
        writeJpeg(kept, photo(documentId, pageId))
    }

    /** Redraws a page's finished scan from its photo, outline and filter. */
    fun render(documentId: String, page: Page) {
        val photo = BitmapFactory.decodeFile(photo(documentId, page.id).path)
            ?: throw IOException("The page's photo is missing or damaged")
        val flat = applyFilter(straighten(photo, page.quad), page.filter)
        writeJpeg(turned(flat, page.turns), scan(documentId, page.id))
    }

    fun delete(documentId: String) {
        folder(documentId).deleteRecursively()
    }

    fun deletePage(documentId: String, pageId: String) {
        photo(documentId, pageId).delete()
        scan(documentId, pageId).delete()
    }

    private fun turned(bitmap: Bitmap, turns: Int): Bitmap {
        if (turns == 0) return bitmap
        val rotation = Matrix().apply { postRotate(turns * 90f) }
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, rotation, true)
    }

    private fun folder(documentId: String) = File(root, documentId)

    private fun writeJpeg(bitmap: Bitmap, file: File) = replace(file) { target ->
        target.outputStream().use {
            if (!bitmap.compress(Bitmap.CompressFormat.JPEG, 92, it)) {
                throw IOException("Could not write the picture")
            }
        }
    }

    /** Writes beside [file] first, so a half-written file never takes its place. */
    private fun replace(file: File, write: (File) -> Unit) {
        file.parentFile?.mkdirs()
        val temporary = File(file.path + ".new")
        try {
            write(temporary)
            if (!temporary.renameTo(file)) throw IOException("Could not save ${file.name}")
        } finally {
            temporary.delete()
        }
    }

    private fun read(id: String, text: String): Document {
        val json = JSONObject(text)
        val pages = json.getJSONArray("pages")
        return Document(
            id = id,
            name = json.getString("name"),
            created = json.getLong("created"),
            pages = List(pages.length()) { i ->
                val page = pages.getJSONObject(i)
                val q = page.getJSONArray("quad")
                fun corner(n: Int) = Pt(q.getDouble(n * 2).toFloat(), q.getDouble(n * 2 + 1).toFloat())
                Page(
                    id = page.getString("id"),
                    quad = Quad(corner(0), corner(1), corner(2), corner(3)),
                    filter = Filter.valueOf(page.getString("filter")),
                    revision = page.getInt("revision"),
                    // Documents saved before pages could be rotated don't have this.
                    turns = page.optInt("turns", 0),
                )
            },
        )
    }

    private companion object {
        const val INDEX = "document.json"
    }
}
