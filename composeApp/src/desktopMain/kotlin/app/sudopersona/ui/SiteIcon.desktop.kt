package app.sudopersona.ui

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import app.sudopersona.bitwarden.SiteIcons
import org.jetbrains.skia.Codec
import org.jetbrains.skia.Data
import org.jetbrains.skia.Image

internal actual fun decodeSiteIcon(bytes: ByteArray): ImageBitmap? {
    // Look at the picture's size first. A picture that's too big is thrown away before it's opened.
    val codec = runCatching { Codec.makeFromData(Data.makeFromBytes(bytes)) }.getOrNull() ?: return null
    if (codec.width <= 0 || codec.height <= 0 || codec.width.toLong() * codec.height > SiteIcons.MAX_PIXELS) return null
    return runCatching { Image.makeFromEncoded(bytes).toComposeImageBitmap() }.getOrNull()
}
