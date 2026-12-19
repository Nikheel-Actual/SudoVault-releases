package app.sudopersona

import android.content.Context
import app.sudopersona.platform.AndroidContext
import app.sudopersona.ui.AppModel
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * One shared app state for everything running in the app, so the main screen and the autofill
 * screen see the same vaults. Unlocking in one unlocks the other, and locking locks both.
 */
object SharedModel {
    private var model: AppModel? = null

    /** Only call this from the main screen thread. */
    fun get(context: Context): AppModel {
        AndroidContext.app = context.applicationContext
        model?.let { return it }
        val scope = MainScope()
        val m = AppModel(scope)
        model = m
        // Keep checking for idle time while the app is running, even with no screen open,
        // so a vault unlocked from the autofill screen still locks on time.
        scope.launch {
            while (true) {
                delay(5_000)
                if (m.anyUnlocked) m.lockIfIdle()
            }
        }
        return m
    }
}
