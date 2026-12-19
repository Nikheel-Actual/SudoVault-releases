package app.sudopersona.platform

/** On iPhone the app is paused when the phone locks, and leaving the app already counts, so this always says no. */
actual fun isScreenLocked(): Boolean = false
