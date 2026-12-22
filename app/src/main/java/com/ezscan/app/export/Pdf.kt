package com.ezscan.app.export

import java.io.File
import java.io.IOException
import java.io.OutputStream
import kotlin.math.max
import kotlin.math.roundToInt

/** The longer side of each PDF page, in points: the same as the longer side of A4. */
private const val LONG_SIDE = 842

/**
 * Writes a PDF with one page per JPEG, each page the shape of its picture. The JPEGs go in
 * exactly as they are, so nothing is compressed twice and the file stays about as big as
 * the pictures.
 */
fun writePdf(jpegs: List<File>, out: OutputStream) {
    var written = 0L
    val offsets = mutableListOf<Long>()
    fun write(bytes: ByteArray) {
        out.write(bytes)
        written += bytes.size
    }
    fun write(text: String) = write(text.toByteArray(Charsets.US_ASCII))
    // Objects are numbered from 1 in the order they are written.
    fun begin() {
        offsets.add(written)
        write("${offsets.size} 0 obj\n")
    }

    write("%PDF-1.4\n")
    // Bytes outside plain text, so that programs treat the file as binary.
    write(byteArrayOf(0x25, -30, -29, -49, -45, 0x0A))

    begin()
    write("<< /Type /Catalog /Pages 2 0 R >>\nendobj\n")
    begin()
    // Each picture takes three objects, starting at number 3: page, drawing, picture.
    val kids = jpegs.indices.joinToString(" ") { "${3 + it * 3} 0 R" }
    write("<< /Type /Pages /Kids [$kids] /Count ${jpegs.size} >>\nendobj\n")

    jpegs.forEachIndexed { i, file ->
        val data = file.readBytes()
        val picture = readJpegHeader(data)
        val scale = LONG_SIDE.toFloat() / max(picture.width, picture.height)
        val width = max(1, (picture.width * scale).roundToInt())
        val height = max(1, (picture.height * scale).roundToInt())

        begin()
        write(
            "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 $width $height] " +
                "/Resources << /XObject << /Im ${5 + i * 3} 0 R >> >> /Contents ${4 + i * 3} 0 R >>\nendobj\n",
        )
        val drawing = "q $width 0 0 $height 0 0 cm /Im Do Q"
        begin()
        write("<< /Length ${drawing.length} >>\nstream\n$drawing\nendstream\nendobj\n")
        begin()
        write(
            "<< /Type /XObject /Subtype /Image /Width ${picture.width} /Height ${picture.height} " +
                "/ColorSpace ${picture.colorSpace} /BitsPerComponent 8 /Filter /DCTDecode " +
                "/Length ${data.size} >>\nstream\n",
        )
        write(data)
        write("\nendstream\nendobj\n")
    }

    // The table of where each object starts. Every line in it is exactly 20 bytes.
    val table = written
    write("xref\n0 ${offsets.size + 1}\n0000000000 65535 f \n")
    offsets.forEach { write("${it.toString().padStart(10, '0')} 00000 n \n") }
    write("trailer\n<< /Size ${offsets.size + 1} /Root 1 0 R >>\nstartxref\n$table\n%%EOF\n")
}

private class JpegHeader(val width: Int, val height: Int, val colorSpace: String)

/** Reads a JPEG's size and number of colours from its header. */
private fun readJpegHeader(data: ByteArray): JpegHeader {
    fun byte(at: Int) = data[at].toInt() and 0xFF
    fun pair(at: Int) = (byte(at) shl 8) or byte(at + 1)

    var at = 2 // past the start-of-image marker
    while (at + 9 < data.size && byte(at) == 0xFF) {
        val marker = byte(at + 1)
        // C0 to CF describe the picture, apart from three that hold other things.
        if (marker in 0xC0..0xCF && marker != 0xC4 && marker != 0xC8 && marker != 0xCC) {
            val colorSpace = when (byte(at + 9)) {
                1 -> "/DeviceGray"
                3 -> "/DeviceRGB"
                else -> throw IOException("This kind of JPEG can't go in a PDF")
            }
            return JpegHeader(width = pair(at + 7), height = pair(at + 5), colorSpace = colorSpace)
        }
        // A marker may be padded with extra FF bytes; otherwise skip the whole section.
        at += if (marker == 0xFF) 1 else 2 + pair(at + 2)
    }
    throw IOException("Not a readable JPEG")
}
