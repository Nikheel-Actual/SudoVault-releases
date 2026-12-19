package app.sudopersona.ui

import androidx.compose.runtime.Composable

class PickedFile(val name: String, val bytes: ByteArray)

/** Gives back a button action that lets you pick a file to attach. Nothing comes back if you cancel. */
@Composable
expect fun rememberFilePicker(onPicked: (PickedFile?) -> Unit): () -> Unit

/** Gives back a button action that asks where to save a file, then saves it there. */
@Composable
expect fun rememberFileSaver(onDone: (saved: Boolean) -> Unit): (suggestedName: String, bytes: ByteArray) -> Unit
