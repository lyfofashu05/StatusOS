package io.github.lyfofashu05.statusos.xposed.ui

import android.content.Context
import android.graphics.Typeface
import android.os.Build
import java.util.concurrent.ConcurrentHashMap

/**
 * Provides the stock system typeface with requested weights (no custom font files).
 */
object StatusBarFont {

    private val cache = ConcurrentHashMap<Int, Typeface>()

    fun get(context: Context?, weight: Int): Typeface {
        val clampedWeight = weight.coerceIn(400, 900)
        cache[clampedWeight]?.let { return it }
        val resolved = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            Typeface.create(Typeface.DEFAULT, clampedWeight, false)
        } else {
            if (clampedWeight >= 650) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        }
        cache[clampedWeight] = resolved
        return resolved
    }
}
