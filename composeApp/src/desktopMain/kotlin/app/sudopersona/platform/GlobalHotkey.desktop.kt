package app.sudopersona.platform

import app.sudopersona.ui.HotkeyController
import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.Structure
import com.sun.jna.win32.StdCallLibrary
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/*
 * Listens for Ctrl+Alt+M anywhere on Windows and opens New Identity when it's pressed.
 * Only works on Windows. Elsewhere there's no shortcut, but the New Identity button still works.
 */

internal interface HotkeyUser32 : StdCallLibrary {
    fun RegisterHotKey(hWnd: Pointer?, id: Int, fsModifiers: Int, vk: Int): Boolean
    fun UnregisterHotKey(hWnd: Pointer?, id: Int): Boolean
    fun GetMessageW(msg: HotkeyMsg, hWnd: Pointer?, wMsgFilterMin: Int, wMsgFilterMax: Int): Int
    fun PostThreadMessageW(idThread: Int, msg: Int, wParam: Pointer?, lParam: Pointer?): Boolean
}

internal interface HotkeyKernel32 : StdCallLibrary {
    fun GetCurrentThreadId(): Int
}

/** A Windows message. Only [message] is read. */
@Structure.FieldOrder("hwnd", "message", "wParam", "lParam", "time", "x", "y", "lPrivate")
class HotkeyMsg : Structure() {
    @JvmField var hwnd: Pointer? = null
    @JvmField var message: Int = 0
    @JvmField var wParam: Pointer? = null
    @JvmField var lParam: Pointer? = null
    @JvmField var time: Int = 0
    @JvmField var x: Int = 0
    @JvmField var y: Int = 0
    @JvmField var lPrivate: Int = 0
}

class WindowsHotkey(private val onPress: () -> Unit) : HotkeyController {
    override val label = "Ctrl+Alt+M"

    @Volatile
    override var error: String? = null
        private set

    private var thread: Thread? = null

    @Volatile
    private var threadId = 0

    override fun setEnabled(on: Boolean) = if (on) start() else stop()

    /** Sets up the shortcut on its own thread, because Windows tells that same thread when it's pressed. */
    @Synchronized
    private fun start() {
        if (thread != null) return
        val ready = CountDownLatch(1)
        val t = Thread({
            try {
                val user32 = Native.load("user32", HotkeyUser32::class.java)
                threadId = Native.load("kernel32", HotkeyKernel32::class.java).GetCurrentThreadId()
                val ok = user32.RegisterHotKey(null, HOTKEY_ID, MOD_CONTROL or MOD_ALT or MOD_NOREPEAT, VK_M)
                error = if (ok) null else "Another app already uses $label, so SudoVault can't."
                ready.countDown()
                if (!ok) return@Thread
                try {
                    val msg = HotkeyMsg()
                    while (user32.GetMessageW(msg, null, 0, 0) > 0) {
                        if (msg.message == WM_HOTKEY) runCatching(onPress)
                    }
                } finally {
                    user32.UnregisterHotKey(null, HOTKEY_ID)
                }
            } catch (e: Throwable) {
                error = "The shortcut isn't available: ${e.message ?: e::class.simpleName}"
                ready.countDown()
            }
        }, "sudovault-hotkey")
        t.isDaemon = true
        thread = t
        t.start()
        ready.await(2, TimeUnit.SECONDS)
        if (error != null) thread = null
    }

    @Synchronized
    private fun stop() {
        val t = thread ?: return
        thread = null
        runCatching { Native.load("user32", HotkeyUser32::class.java).PostThreadMessageW(threadId, WM_QUIT, null, null) }
        t.join(1000)
    }

    companion object {
        private const val HOTKEY_ID = 0x5356 // the letters "SV" as a number
        private const val MOD_ALT = 0x0001
        private const val MOD_CONTROL = 0x0002
        private const val MOD_NOREPEAT = 0x4000
        private const val VK_M = 0x4D
        private const val WM_HOTKEY = 0x0312
        private const val WM_QUIT = 0x0012

        val supported: Boolean get() = System.getProperty("os.name").orEmpty().startsWith("Windows")
    }
}
