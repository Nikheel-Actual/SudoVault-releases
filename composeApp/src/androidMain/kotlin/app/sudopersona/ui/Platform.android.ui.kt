package app.sudopersona.ui

import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import app.sudopersona.bitwarden.VaultCore
import app.sudopersona.platform.AndroidContext
import app.sudopersona.platform.AppLifecycle
import app.sudopersona.sdk.SdkVaultCore

actual fun createVaultCore(): VaultCore = SdkVaultCore()

@Composable
actual fun rememberFilePicker(onPicked: (PickedFile?) -> Unit): () -> Unit {
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        AppLifecycle.expectingReturn = false
        if (uri == null) {
            onPicked(null)
            return@rememberLauncherForActivityResult
        }
        val resolver = AndroidContext.app.contentResolver
        val name = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        } ?: "attachment"
        val bytes = resolver.openInputStream(uri)?.use { it.readBytes() }
        onPicked(bytes?.let { PickedFile(name, it) })
    }
    return {
        AppLifecycle.expectingReturn = true
        launcher.launch(arrayOf("*/*"))
    }
}

@Composable
actual fun rememberFileSaver(onDone: (saved: Boolean) -> Unit): (suggestedName: String, bytes: ByteArray) -> Unit {
    val pending = remember { mutableStateOf<ByteArray?>(null) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri: Uri? ->
        AppLifecycle.expectingReturn = false
        val bytes = pending.value
        pending.value = null
        if (uri == null || bytes == null) {
            onDone(false)
            return@rememberLauncherForActivityResult
        }
        AndroidContext.app.contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
        onDone(true)
    }
    return { name, bytes ->
        pending.value = bytes
        AppLifecycle.expectingReturn = true
        launcher.launch(name)
    }
}
