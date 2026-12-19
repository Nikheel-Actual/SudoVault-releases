package app.sudopersona.ui

import app.sudopersona.platform.Platform
import app.sudopersona.platform.NetworkRoute
import io.ktor.client.HttpClient

/**
 * Where the app gets its web connections. The app always uses the real ones. Only the offline
 * screenshot test (desktopTest `ScreenshotTour`) swaps in a pretend server, so it can show the
 * real screens with made-up data and nothing leaves the computer.
 */
internal object HttpClients {
    /** For the vault server, relays, breach checks and updates. Each profile gets its own, sent the way its [NetworkRoute] says. */
    var api: (NetworkRoute?) -> HttpClient = { Platform.httpClient(it) }

    /** For website icons. */
    var icons: (NetworkRoute?) -> HttpClient = { Platform.iconHttpClient(it) }
}
