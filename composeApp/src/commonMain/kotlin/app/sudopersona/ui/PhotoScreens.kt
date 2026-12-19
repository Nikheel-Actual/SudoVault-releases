package app.sudopersona.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.sudopersona.core.CleanedPhoto
import app.sudopersona.core.PhotoCleaner
import app.sudopersona.core.UserError

/**
 * "Clean a Photo": pick a photo, see the hidden details inside it (where it was taken, the camera,
 * dates…), and save a copy without them. It all happens on this device. The original isn't changed.
 */
@Composable
internal fun PhotoCleanPanel(model: AppModel) {
    val scheme = MaterialTheme.colorScheme
    var cleaned by remember { mutableStateOf<CleanedPhoto?>(null) }
    var picked by remember { mutableStateOf<String?>(null) }
    val save = rememberFileSaver { ok -> if (ok) model.message = "Saved the cleaned photo." }
    val pick = rememberFilePicker { file ->
        if (file == null) return@rememberFilePicker
        runCatching { PhotoCleaner.clean(file.bytes) }
            .onSuccess { cleaned = it; picked = file.name }
            .onFailure { cleaned = null; picked = null; model.message = (it as? UserError)?.message ?: "Couldn't read that photo." }
    }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Outlined.Image, null, tint = scheme.onSurfaceVariant)
            Text("Clean a Photo", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        }
        Text(
            "Photos carry hidden details: where they were taken (GPS), the camera or phone model and its serial number, the date, and editing software. " +
                "That data is a common way a persona gets linked to the real person. Clean a copy here before posting it. " +
                "The picture itself isn't touched or re-compressed, and nothing leaves this device.",
            fontSize = 12.5.sp,
            color = scheme.onSurfaceVariant,
        )
        val c = cleaned
        if (c != null) {
            Panel {
                Text("${picked.orEmpty()} (${c.report.format})", fontSize = 13.sp, fontWeight = FontWeight.Medium)
                if (c.report.found.isEmpty()) {
                    Text("No hidden data found. It's safe to post as it is.", fontSize = 13.sp)
                } else {
                    Text("Removed:", fontSize = 13.sp)
                    c.report.found.forEach { line ->
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(Icons.Outlined.CheckCircle, null, tint = scheme.primary, modifier = Modifier)
                            Text(line, fontSize = 13.sp)
                        }
                    }
                }
            }
            Text(
                "Still check the picture itself: faces, reflections, street signs, house numbers and screens can give a place or person away. " +
                    "The cleaned copy gets a plain file name, since phone file names hold the date and time.",
                fontSize = 12.sp,
                color = scheme.onSurfaceVariant,
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DialogGhost(if (c == null) "Choose Photo…" else "Choose Another…") { pick() }
            if (c != null) DialogPrimary("Save Clean Copy…") { save("photo.${c.extension}", c.bytes) }
        }
    }
}
