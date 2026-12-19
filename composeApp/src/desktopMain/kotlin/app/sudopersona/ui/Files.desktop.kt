package app.sudopersona.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import java.awt.FileDialog
import java.awt.Frame
import java.io.File

@Composable
actual fun rememberFilePicker(onPicked: (PickedFile?) -> Unit): () -> Unit = remember(onPicked) {
    {
        val dialog = FileDialog(null as Frame?, "Attach a file", FileDialog.LOAD)
        dialog.isVisible = true
        val file = dialog.file?.let { File(dialog.directory, it) }
        onPicked(file?.takeIf { it.isFile }?.let { PickedFile(it.name, it.readBytes()) })
    }
}

@Composable
actual fun rememberFileSaver(onDone: (saved: Boolean) -> Unit): (suggestedName: String, bytes: ByteArray) -> Unit = remember(onDone) {
    { name, bytes ->
        val dialog = FileDialog(null as Frame?, "Save file", FileDialog.SAVE)
        dialog.file = name
        dialog.isVisible = true
        val target = dialog.file?.let { File(dialog.directory, it) }
        if (target != null) {
            target.writeBytes(bytes)
            onDone(true)
        } else {
            onDone(false)
        }
    }
}
