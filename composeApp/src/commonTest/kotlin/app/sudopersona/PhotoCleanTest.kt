package app.sudopersona

import app.sudopersona.core.PhotoCleaner
import app.sudopersona.core.UserError
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PhotoCleanTest {
    private fun bytes(vararg b: Int) = ByteArray(b.size) { b[it].toByte() }
    private fun seg(marker: Int, body: ByteArray): ByteArray {
        val len = body.size + 2
        return bytes(0xFF, marker, len shr 8, len and 0xFF) + body
    }
    private fun ascii(s: String) = s.encodeToByteArray()
    private fun be16(v: Int) = bytes(v shr 8, v and 0xFF)
    private fun be32(v: Int) = bytes(v ushr 24, (v shr 16) and 0xFF, (v shr 8) and 0xFF, v and 0xFF)

    /** A tiny made-up block of photo details: the camera maker, a rotation, and a location with a latitude. */
    private fun exif(): ByteArray {
        val make = ascii("Canon\u0000") // 6 bytes, stored after the IFDs
        // Where each part sits: header (8 bytes), main list at 8 (3 entries, ends at 50), location list at 50 (ends at 68), camera maker at 68.
        val ifd0 = be16(3) +
            be16(0x010F) + be16(2) + be32(make.size) + be32(68) +
            be16(0x0112) + be16(3) + be32(1) + be16(6) + be16(0) +
            be16(0x8825) + be16(4) + be32(1) + be32(50) +
            be32(0)
        val gps = be16(1) + be16(0x0002) + be16(5) + be32(3) + be32(0) + be32(0)
        return ascii("Exif\u0000\u0000") + ascii("MM") + be16(42) + be32(8) + ifd0 + gps + make
    }

    private val scan = bytes(0xFF, 0xDA, 0x00, 0x02, 0x11, 0x22, 0x33, 0xFF, 0xD9) // start of the picture, "pixels", end

    @Test fun jpegLosesExifXmpAndCommentsButKeepsRotationAndPixels() {
        val jpeg = bytes(0xFF, 0xD8) +
            seg(0xE0, ascii("JFIF\u0000") + bytes(1, 1, 0, 0, 1, 0, 1, 0, 0)) +
            seg(0xE1, exif()) +
            seg(0xE1, ascii("http://ns.adobe.com/xap/1.0/\u0000<x:xmpmeta/>")) +
            seg(0xFE, ascii("taken at home")) +
            seg(0xDB, ByteArray(65)) + // part of the picture itself, so it's kept
            scan
        val r = PhotoCleaner.clean(jpeg)
        assertEquals("JPEG", r.report.format)
        assertTrue("GPS location" in r.report.found, r.report.found.toString())
        assertTrue("Camera: Canon" in r.report.found, r.report.found.toString())
        assertTrue(r.report.found.any { "XMP" in it } && "Comment" in r.report.found)
        val out = r.bytes.decodeToString()
        assertFalse("Canon" in out || "xmpmeta" in out || "taken at home" in out)
        assertContentEquals(scan, r.bytes.copyOfRange(r.bytes.size - scan.size, r.bytes.size))
        // The rotation is kept, in a tiny new details block.
        val i = r.bytes.indexOfSub(bytes(0x01, 0x12, 0x00, 0x03))
        assertTrue(i > 0 && r.bytes[i + 9].toInt() == 6)
        assertTrue(r.report.removedBytes > 0)
    }

    @Test fun pngDropsTextAndExifChunks() {
        fun chunk(type: String, data: ByteArray) = be32(data.size) + ascii(type) + data + be32(0)
        val png = bytes(0x89, 'P'.code, 'N'.code, 'G'.code, 0x0D, 0x0A, 0x1A, 0x0A) +
            chunk("IHDR", ByteArray(13)) + chunk("tEXt", ascii("Author\u0000Jane Real")) + chunk("eXIf", exif().copyOfRange(6, exif().size)) +
            chunk("tIME", ByteArray(7)) + chunk("IDAT", ByteArray(20)) + chunk("IEND", ByteArray(0))
        val r = PhotoCleaner.clean(png)
        assertFalse("Jane Real" in r.bytes.decodeToString())
        assertEquals(3, r.report.found.size)
        assertEquals(8 + 25 + 32 + 12, r.bytes.size)
    }

    @Test fun webpDropsExifAndXmpAndFixesHeader() {
        fun chunk(type: String, data: ByteArray): ByteArray {
            val n = data.size
            return ascii(type) + bytes(n and 0xFF, (n shr 8) and 0xFF, 0, 0) + data + (if (n % 2 == 1) bytes(0) else ByteArray(0))
        }
        val body = ascii("WEBP") + chunk("VP8X", bytes(0x0C, 0, 0, 0, 0, 0, 0, 0, 0, 0)) + chunk("VP8 ", ByteArray(10)) +
            chunk("EXIF", exif().copyOfRange(6, exif().size)) + chunk("XMP ", ascii("<x/>"))
        val n = body.size
        val webp = ascii("RIFF") + bytes(n and 0xFF, (n shr 8) and 0xFF, 0, 0) + body
        val r = PhotoCleaner.clean(webp)
        assertEquals(2, r.report.found.size)
        val size = (r.bytes[4].toInt() and 0xFF) or ((r.bytes[5].toInt() and 0xFF) shl 8)
        assertEquals(r.bytes.size - 8, size)
        assertEquals(0, r.bytes[20].toInt() and 0x0C) // the "has hidden details" flags are cleared
    }

    @Test fun otherFormatsAreRefusedWithAReason() {
        assertFailsWith<UserError> { PhotoCleaner.clean(ascii("GIF89a....")) }
        val heic = bytes(0, 0, 0, 24) + ascii("ftypheic") + ByteArray(12)
        assertTrue("HEIC" in assertFailsWith<UserError> { PhotoCleaner.clean(heic) }.message.orEmpty())
        assertFailsWith<UserError> { PhotoCleaner.clean(bytes(0xFF, 0xD8, 0xFF, 0xE1, 0x7F, 0xFF)) } // cut off early
    }

    private fun ByteArray.indexOfSub(sub: ByteArray): Int =
        (0..size - sub.size).firstOrNull { i -> sub.indices.all { this[i + it] == sub[it] } } ?: -1
}
