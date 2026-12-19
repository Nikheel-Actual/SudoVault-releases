package app.sudopersona.core

/*
 * Clean a Photo: removes the hidden details inside a photo (where it was taken, the camera's make,
 * model and serial number, dates, the editing app, and comments) before you post it as a persona.
 * The picture itself is copied exactly and never squashed again, so it looks just the same. Only
 * what's needed to show it right is kept: its colours and, for JPEG, which way up it goes.
 * It runs on this device. Nothing is uploaded.
 */

/** What [PhotoCleaner.clean] found and removed. */
data class PhotoReport(
    /** The picture type: "JPEG", "PNG" or "WebP". */
    val format: String,
    /** Plain descriptions, like "GPS location", "Camera: Phone X" or "Date taken: 2026:12:01 14:03:22". */
    val found: List<String>,
    /** How many bytes were removed. */
    val removedBytes: Int,
)

class CleanedPhoto(val bytes: ByteArray, val report: PhotoReport, val extension: String)

object PhotoCleaner {
    fun clean(input: ByteArray): CleanedPhoto = when {
        input.startsWith(0xFF, 0xD8, 0xFF) -> cleanJpeg(input)
        input.startsWith(0x89, 'P'.code, 'N'.code, 'G'.code, 0x0D, 0x0A, 0x1A, 0x0A) -> cleanPng(input)
        input.size >= 12 && input.ascii(0, 4) == "RIFF" && input.ascii(8, 4) == "WEBP" -> cleanWebp(input)
        input.size >= 12 && input.ascii(4, 4) == "ftyp" -> throw UserError(
            "This is a HEIC/HEIF photo (the iPhone's default). Share it as JPEG first (iPhone: Settings › Camera › Formats › Most Compatible), then clean it.",
        )
        input.size >= 6 && input.ascii(0, 3) == "GIF" -> throw UserError("GIFs aren't supported yet. Use a JPEG, PNG or WebP.")
        else -> throw UserError("That isn't a JPEG, PNG or WebP image.")
    }

    /* ------------------------------------------------------------------ JPEG */

    private fun cleanJpeg(b: ByteArray): CleanedPhoto {
        val out = ByteBuilder(b.size)
        val found = linkedSetOf<String>()
        var orientation = 1
        out.add(0xFF, 0xD8)
        var i = 2
        while (i + 4 <= b.size) {
            if (b.u8(i) != 0xFF) throw UserError("This JPEG looks damaged, so it wasn't changed.")
            val marker = b.u8(i + 1)
            if (marker == 0xFF) { i++; continue } // a filler byte
            // The picture data starts here, so copy everything after it as it is.
            if (marker == 0xDA) { out.add(b, i, b.size - i); break }
            if (marker in 0xD0..0xD7 || marker == 0x01) { out.add(b, i, 2); i += 2; continue } // this part has no length
            val len = b.u16be(i + 2)
            if (len < 2 || i + 2 + len > b.size) throw UserError("This JPEG looks damaged, so it wasn't changed.")
            val start = i + 4
            val segLen = len - 2
            val keep = when (marker) {
                0xE0 -> (b.ascii(start, 5) == "JFIF\u0000").also { if (!it) found += "Extra app data" }
                0xE1 -> {
                    when {
                        b.ascii(start, 6) == "Exif\u0000\u0000" -> {
                            val exif = runCatching { readExif(b, start + 6, segLen - 6) }.getOrNull()
                            if (exif != null) { found += exif.found; orientation = exif.orientation } else found += "Camera data (EXIF)"
                        }
                        b.ascii(start, 28).startsWith("http://ns.adobe.com/xap/1.0/") -> found += "Editing history and details (XMP)"
                        else -> found += "Extra app data"
                    }
                    false
                }
                0xE2 -> b.ascii(start, 12) == "ICC_PROFILE\u0000" || run { found += "Extra app data"; false } // the colours
                0xED -> { found += "Caption, author and location tags (IPTC)"; false }
                0xEE -> b.ascii(start, 5) == "Adobe" // some JPEGs need this to show the right colours
                in 0xE3..0xEF -> { found += "Extra app data"; false }
                0xFE -> { found += "Comment"; false }
                else -> true // part of the picture itself
            }
            if (keep) {
                out.add(b, i, 2 + len)
            } else if (marker == 0xE1 && orientation != 1 && !out.wroteOrientation) {
                // Keep only which way up it goes, so the photo isn't shown sideways.
                out.add(minimalExif(orientation))
                out.wroteOrientation = true
            }
            i += 2 + len
        }
        val bytes = out.toByteArray()
        return CleanedPhoto(bytes, PhotoReport("JPEG", found.toList(), b.size - bytes.size), "jpg")
    }

    private class Exif(val found: List<String>, val orientation: Int)

    /** Reads the details that could give someone away, plus which way up the photo goes. */
    private fun readExif(b: ByteArray, tiff: Int, len: Int): Exif {
        val le = when (b.ascii(tiff, 2)) { "II" -> true; "MM" -> false; else -> error("not TIFF") }
        val end = tiff + len
        fun u16(o: Int) = if (o + 2 > end) error("short") else if (le) b.u8(o) or (b.u8(o + 1) shl 8) else b.u16be(o)
        fun u32(o: Int) = if (o + 4 > end) error("short") else if (le) u16(o).toLong() or (u16(o + 2).toLong() shl 16) else (u16(o).toLong() shl 16) or u16(o + 2).toLong()
        val tags = mutableMapOf<Int, String>()
        var orientation = 1
        var gps = false
        val seen = mutableSetOf<Long>()
        fun ifd(offset: Long, depth: Int, inGps: Boolean = false) {
            if (depth > 3 || offset <= 0 || offset >= len || !seen.add(offset)) return
            val at = tiff + offset.toInt()
            val n = u16(at)
            for (k in 0 until minOf(n, 512)) {
                val e = at + 2 + k * 12
                val tag = u16(e)
                val type = u16(e + 2)
                val count = u32(e + 4)
                when (tag) {
                    0x0112 -> orientation = u16(e + 8).takeIf { it in 1..8 } ?: 1
                    0x8769 -> ifd(u32(e + 8), depth + 1) // the main details list
                    0x8825 -> ifd(u32(e + 8), depth + 1, inGps = true)
                    0x010F, 0x0110, 0x0131, 0x0132, 0x013B, 0x8298, 0x9003, 0xA430, 0xA431, 0xA434, 0xA435 -> if (type == 2 && count in 1..200) {
                        val valueAt = if (count <= 4) e + 8 else tiff + u32(e + 8).toInt()
                        if (valueAt + count <= end) tags[tag] = b.ascii(valueAt, count.toInt()).trimEnd('\u0000').trim()
                    }
                    // Latitude or longitude. An empty location block (some cameras add one) isn't a location.
                    0x0002, 0x0004 -> if (inGps) gps = true
                }
            }
            if (!inGps) ifd(u32(at + 2 + n * 12), depth) // the next list (the small preview picture)
        }
        ifd(u32(tiff + 4), 0)
        val found = mutableListOf<String>()
        if (gps) found += "GPS location"
        listOfNotNull(tags[0x010F], tags[0x0110]).filter { it.isNotEmpty() }.distinct().joinToString(" ").takeIf { it.isNotEmpty() }?.let { found += "Camera: $it" }
        listOfNotNull(tags[0xA431], tags[0xA435]).firstOrNull { it.isNotEmpty() }?.let { found += "Camera or lens serial number" }
        tags[0xA434]?.takeIf { it.isNotEmpty() }?.let { found += "Lens: $it" }
        (tags[0x9003] ?: tags[0x0132])?.takeIf { it.isNotEmpty() }?.let { found += "Date taken: $it" }
        tags[0x0131]?.takeIf { it.isNotEmpty() }?.let { found += "Software: $it" }
        listOfNotNull(tags[0x013B], tags[0xA430], tags[0x8298]).firstOrNull { it.isNotEmpty() }?.let { found += "Owner or author name: $it" }
        if (found.isEmpty()) found += "Camera data (EXIF)"
        return Exif(found, orientation)
    }

    /** A tiny new details block that only says which way up the photo goes. */
    private fun minimalExif(orientation: Int): ByteArray {
        val body = "Exif\u0000\u0000".encodeToByteArray() + byteArrayOf(
            'M'.code.toByte(), 'M'.code.toByte(), 0, 42, 0, 0, 0, 8, // header; the list starts at byte 8
            0, 1, // one item in the list
            0x01, 0x12, 0, 3, 0, 0, 0, 1, 0, orientation.toByte(), 0, 0, // which way up, as one small number
            0, 0, 0, 0, // no more lists
        )
        val len = body.size + 2
        return byteArrayOf(0xFF.toByte(), 0xE1.toByte(), (len shr 8).toByte(), len.toByte()) + body
    }

    /* ------------------------------------------------------------------ PNG */

    /** The parts needed to show the picture as it was made (pixels, colours, see-through parts, animation). */
    private val pngKeep = setOf("IHDR", "PLTE", "IDAT", "IEND", "tRNS", "gAMA", "cHRM", "sRGB", "iCCP", "sBIT", "pHYs", "acTL", "fcTL", "fdAT", "bKGD")

    private fun cleanPng(b: ByteArray): CleanedPhoto {
        val out = ByteBuilder(b.size)
        out.add(b, 0, 8)
        val found = linkedSetOf<String>()
        var i = 8
        while (i + 12 <= b.size) {
            val len = b.u32be(i)
            val type = b.ascii(i + 4, 4)
            if (len < 0 || i + 12 + len > b.size) throw UserError("This PNG looks damaged, so it wasn't changed.")
            if (type in pngKeep) out.add(b, i, 12 + len)
            else found += when (type) {
                "tEXt", "zTXt", "iTXt" -> if (b.ascii(i + 8, 17).startsWith("XML:com.adobe.xmp")) "Editing history and details (XMP)" else "Text tags (author, software, comments…)"
                "eXIf" -> "Camera data (EXIF)"
                "tIME" -> "Date last changed"
                else -> "Extra app data"
            }
            i += 12 + len
            if (type == "IEND") break
        }
        val bytes = out.toByteArray()
        return CleanedPhoto(bytes, PhotoReport("PNG", found.toList(), b.size - bytes.size), "png")
    }

    /* ------------------------------------------------------------------ WebP */

    private fun cleanWebp(b: ByteArray): CleanedPhoto {
        val body = ByteBuilder(b.size)
        val found = linkedSetOf<String>()
        var vp8x = -1
        var i = 12
        while (i + 8 <= b.size) {
            val type = b.ascii(i, 4)
            val len = b.u32le(i + 4)
            val padded = len + (len and 1)
            if (len < 0 || i + 8 + len > b.size) throw UserError("This WebP looks damaged, so it wasn't changed.")
            when (type) {
                "EXIF" -> found += "Camera data (EXIF)"
                "XMP " -> found += "Editing history and details (XMP)"
                else -> {
                    if (type == "VP8X") vp8x = body.size
                    body.add(b, i, minOf(8 + padded, b.size - i))
                }
            }
            i += 8 + padded
        }
        val bytes = body.toByteArray()
        // The header's flags say which parts exist. Clear the two "has hidden details" flags (0x08 and 0x04).
        if (vp8x >= 0) bytes[vp8x + 8] = (bytes[vp8x + 8].toInt() and 0x08.inv() and 0x04.inv()).toByte()
        val size = bytes.size + 4
        val out = "RIFF".encodeToByteArray() + byteArrayOf(size.toByte(), (size shr 8).toByte(), (size shr 16).toByte(), (size shr 24).toByte()) + "WEBP".encodeToByteArray() + bytes
        return CleanedPhoto(out, PhotoReport("WebP", found.toList(), b.size - out.size), "webp")
    }

    /* ------------------------------------------------------------------ bytes */

    private class ByteBuilder(capacity: Int) {
        private var buf = ByteArray(maxOf(capacity, 16))
        var size = 0
            private set
        var wroteOrientation = false

        fun add(src: ByteArray, from: Int = 0, count: Int = src.size) {
            if (size + count > buf.size) buf = buf.copyOf(maxOf(buf.size * 2, size + count))
            src.copyInto(buf, size, from, from + count)
            size += count
        }

        fun add(vararg bytes: Int) = add(ByteArray(bytes.size) { bytes[it].toByte() })

        fun toByteArray() = buf.copyOf(size)
    }

    private fun ByteArray.u8(i: Int) = this[i].toInt() and 0xFF
    private fun ByteArray.u16be(i: Int) = (u8(i) shl 8) or u8(i + 1)
    private fun ByteArray.u32be(i: Int) = (u8(i) shl 24) or (u8(i + 1) shl 16) or (u8(i + 2) shl 8) or u8(i + 3)
    private fun ByteArray.u32le(i: Int) = u8(i) or (u8(i + 1) shl 8) or (u8(i + 2) shl 16) or (u8(i + 3) shl 24)
    private fun ByteArray.ascii(from: Int, count: Int): String =
        if (from < 0 || from >= size) "" else buildString { for (k in from until minOf(from + count, size)) append((this@ascii[k].toInt() and 0xFF).toChar()) }
    private fun ByteArray.startsWith(vararg bytes: Int) = size >= bytes.size && bytes.indices.all { u8(it) == bytes[it] }
}
