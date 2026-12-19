package app.sudopersona.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import app.sudopersona.bitwarden.VaultCore
import app.sudopersona.ios.IosSdkRegistry
import app.sudopersona.ios.IosVaultCore

actual fun createVaultCore(): VaultCore =
    IosVaultCore(IosSdkRegistry.sdk ?: error("The iOS app must register its Bitwarden SDK bridge (IosSdkRegistry.sdk) before showing the UI."))

// Picking files to attach isn't built for iPhone, so this does nothing there.
// Files attached on another device still sync and open here.
@Composable
actual fun rememberFilePicker(onPicked: (PickedFile?) -> Unit): () -> Unit = remember(onPicked) { { onPicked(null) } }

@Composable
actual fun rememberFileSaver(onDone: (saved: Boolean) -> Unit): (suggestedName: String, bytes: ByteArray) -> Unit = remember(onDone) { { _, _ -> onDone(false) } }
