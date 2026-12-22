package com.ezscan.app.export

import android.content.ClipData
import android.content.ContentResolver
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.MediaStore
import androidx.core.content.FileProvider
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.util.UUID

enum class Format { PDF, IMAGES }

const val PDF_FOLDER = "Download/ezscan"
const val IMAGE_FOLDER = "Pictures/ezscan"

private const val DAY = 24L * 60 * 60 * 1000

/** Puts a copy of the document where other apps can see it: one PDF, or one image a page. */
fun saveToPhone(context: Context, name: String, scans: List<File>, format: Format) {
    val resolver = context.contentResolver
    val base = fileName(name)
    val added = mutableListOf<Uri>()
    try {
        if (format == Format.PDF) {
            added += resolver.add(MediaStore.Downloads.EXTERNAL_CONTENT_URI, "$base.pdf", "application/pdf", PDF_FOLDER) { out ->
                val buffered = out.buffered()
                writePdf(scans, buffered)
                buffered.flush()
            }
        } else {
            scans.forEachIndexed { i, scan ->
                val image = imageName(base, i, scans.size)
                added += resolver.add(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, image, "image/jpeg", IMAGE_FOLDER) { out ->
                    scan.inputStream().use { it.copyTo(out) }
                }
            }
        }
    } catch (e: Exception) {
        // Don't leave half a document behind.
        added.forEach { resolver.delete(it, null, null) }
        throw e
    }
}

/** Makes the files to send and returns the request that shows the share pop-up. */
fun shareIntent(context: Context, name: String, scans: List<File>, format: Format): Intent {
    val shared = File(context.cacheDir, "share")
    // Earlier shares are cleared after a day, long enough for an app to have finished with them.
    val old = System.currentTimeMillis() - DAY
    shared.listFiles()?.filter { it.lastModified() < old }?.forEach { it.deleteRecursively() }

    val folder = File(shared, UUID.randomUUID().toString())
    if (!folder.mkdirs()) throw IOException("Could not make room for the shared files")
    val base = fileName(name)
    val files = if (format == Format.PDF) {
        val pdf = File(folder, "$base.pdf")
        pdf.outputStream().buffered().use { writePdf(scans, it) }
        listOf(pdf)
    } else {
        scans.mapIndexed { i, scan -> scan.copyTo(File(folder, imageName(base, i, scans.size))) }
    }
    val uris = ArrayList(files.map { FileProvider.getUriForFile(context, "${context.packageName}.share", it) })

    val send = if (uris.size == 1) {
        Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, uris[0])
    } else {
        Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
    }
    send.type = if (format == Format.PDF) "application/pdf" else "image/jpeg"
    // The clip data and flag are what let the pop-up and the chosen app read the files.
    send.clipData = ClipData.newRawUri(base, uris[0]).apply {
        uris.drop(1).forEach { addItem(ClipData.Item(it)) }
    }
    send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    return Intent.createChooser(send, null)
}

/** A document's name made safe to use as a file name. */
private fun fileName(name: String): String = name
    .replace(':', '.')
    .replace(Regex("""[\\/*?"<>|\p{Cntrl}]"""), " ")
    .trim()
    .trimStart('.')
    .take(60)
    .trim()
    .ifEmpty { "Scan" }

private fun imageName(base: String, index: Int, count: Int): String {
    if (count == 1) return "$base.jpg"
    // Padded so that page 10 doesn't sort before page 2.
    val number = (index + 1).toString().padStart(count.toString().length, '0')
    return "$base - page $number.jpg"
}

private fun ContentResolver.add(
    collection: Uri,
    name: String,
    type: String,
    folder: String,
    write: (OutputStream) -> Unit,
): Uri {
    val values = ContentValues().apply {
        put(MediaStore.MediaColumns.DISPLAY_NAME, name)
        put(MediaStore.MediaColumns.MIME_TYPE, type)
        put(MediaStore.MediaColumns.RELATIVE_PATH, folder)
        put(MediaStore.MediaColumns.IS_PENDING, 1) // hidden from other apps until complete
    }
    val uri = insert(collection, values) ?: throw IOException("Could not create $name")
    try {
        (openOutputStream(uri) ?: throw IOException("Could not write $name")).use(write)
        update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
    } catch (e: Exception) {
        delete(uri, null, null)
        throw e
    }
    return uri
}
