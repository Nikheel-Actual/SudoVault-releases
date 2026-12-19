package app.sudopersona.autofill

import android.app.PendingIntent
import android.content.Intent
import android.os.CancellationSignal
import android.service.autofill.AutofillService
import android.service.autofill.Dataset
import android.service.autofill.FillCallback
import android.service.autofill.FillRequest
import android.service.autofill.FillResponse
import android.service.autofill.SaveCallback
import android.service.autofill.SaveRequest
import android.widget.RemoteViews

/**
 * The app's autofill helper. On a sign-in or sign-up form it shows one choice, "SudoVault".
 * Tapping it opens [AutofillActivity] (unlocking first if needed), where you pick a saved login or
 * make a new alias and password in a persona. The vault isn't read here. The form only gets
 * values after you pick them on that screen.
 */
class SudoAutofillService : AutofillService() {
    override fun onFillRequest(request: FillRequest, cancellationSignal: CancellationSignal, callback: FillCallback) {
        val structure = request.fillContexts.lastOrNull()?.structure
        val form = structure?.let { runCatching { parseForm(it) }.getOrNull() }
        // Nothing to fill, or it's this app's own screen. Never offer to fill the master password box.
        if (form == null || form.packageName == packageName) {
            callback.onSuccess(null)
            return
        }
        // The phone adds details about the screen to this when the choice is tapped, so it must be changeable.
        val intent = Intent(this, AutofillActivity::class.java)
        val pending = PendingIntent.getActivity(this, REQUEST_CODE, intent, PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_CANCEL_CURRENT)
        val label = RemoteViews(packageName, android.R.layout.simple_list_item_1).apply {
            setTextViewText(android.R.id.text1, "SudoVault: saved login or new alias")
        }
        @Suppress("DEPRECATION") // Dataset.Builder(RemoteViews) / setValue: the newer Field API needs Android 13
        val dataset = Dataset.Builder(label).apply {
            form.fields.forEach { setValue(it.id, null) }
            setAuthentication(pending.intentSender)
        }.build()
        callback.onSuccess(FillResponse.Builder().addDataset(dataset).build())
    }

    /** The app doesn't offer to save what you typed. New logins are made with New Identity. */
    override fun onSaveRequest(request: SaveRequest, callback: SaveCallback) = callback.onSuccess()

    private companion object {
        const val REQUEST_CODE = 0x5356
    }
}
