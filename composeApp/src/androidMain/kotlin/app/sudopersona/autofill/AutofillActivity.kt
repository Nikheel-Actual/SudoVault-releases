package app.sudopersona.autofill

import android.app.assist.AssistStructure
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.service.autofill.Dataset
import android.view.WindowManager
import android.view.autofill.AutofillManager
import android.view.autofill.AutofillValue
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import app.sudopersona.SharedModel
import app.sudopersona.persona.FillData
import app.sudopersona.persona.fillValues
import app.sudopersona.persona.siteFromText
import app.sudopersona.platform.AppLifecycle
import app.sudopersona.ui.AutofillPicker
import app.sudopersona.ui.AutofillTarget
import app.sudopersona.ui.SudoVaultTheme

/**
 * Opens when you tap the app's autofill entry. It shows the unlock screen if needed, then the
 * saved logins for the site and New Identity. Only what you choose (email, username, password,
 * and for a new identity the persona's cover name) goes back to the form.
 */
class AutofillActivity : ComponentActivity() {
    private var form: ParsedForm? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
        val structure: AssistStructure? = if (Build.VERSION.SDK_INT >= 33) {
            intent.getParcelableExtra(AutofillManager.EXTRA_ASSIST_STRUCTURE, AssistStructure::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(AutofillManager.EXTRA_ASSIST_STRUCTURE)
        }
        val parsed = structure?.let { runCatching { parseForm(it) }.getOrNull() }
        if (parsed == null) {
            cancel()
            return
        }
        form = parsed
        val model = SharedModel.get(this)
        val host = siteFromText(parsed.webDomain)
        val target = AutofillTarget(
            host = host,
            appPackage = parsed.packageName.takeIf { host == null },
            appLabel = if (host == null) appLabel(parsed.packageName) else null,
        )
        setContent {
            SudoVaultTheme(model) {
                AutofillPicker(model, target, onFill = ::fill, onCancel = ::cancel)
            }
        }
    }

    private fun appLabel(pkg: String): String? = runCatching {
        packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString()
    }.getOrNull()

    private fun fill(d: FillData) {
        val f = form ?: return cancel()
        val values = fillValues(f.fields.map { it.kind }, d)
        if (values.isEmpty()) return cancel()
        @Suppress("DEPRECATION") // Dataset.Builder() / setValue: the newer Field API needs Android 13
        val dataset = Dataset.Builder().apply {
            values.forEach { (i, v) -> setValue(f.fields[i].id, AutofillValue.forText(v)) }
        }.build()
        setResult(RESULT_OK, Intent().putExtra(AutofillManager.EXTRA_AUTHENTICATION_RESULT, dataset))
        finish()
    }

    private fun cancel() {
        setResult(RESULT_CANCELED)
        finish()
    }

    override fun onStop() {
        super.onStop()
        // You're back in the other app, so "Lock when leaving the app" counts here too.
        if (!isChangingConfigurations) AppLifecycle.backgrounded()
    }
}
