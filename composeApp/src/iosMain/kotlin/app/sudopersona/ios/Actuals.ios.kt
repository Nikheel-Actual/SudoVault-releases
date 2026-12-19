@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, kotlinx.cinterop.BetaInteropApi::class)

package app.sudopersona.core

import app.sudopersona.ios.IosSecureRandom
import kotlin.random.Random

actual fun secureRandom(): Random = IosSecureRandom
