package io.github.xkkabishou.vtios.xposed.ui

import android.content.Context
import android.graphics.Typeface
import android.os.Build
import io.github.xkkabishou.vtios.config.IosBarConfig
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * Loads the status bar typeface with exact iOS-matched variable weights.
 * Prefers a user-supplied `sfpro.ttf` if placed on device; otherwise uses the
 * bundled OFL-licensed Inter variable font (`assets/fonts/InterVariable.ttf`),
 * falling back to the system typeface on failure.
 */
object StatusBarFont {

    private const val ASSET_INTER_VAR = "fonts/InterVariable.ttf"
    private val USER_SFPRO_PATHS = listOf(
        "/data/local/tmp/sfpro.ttf",
        "/storage/emulated/0/Android/data/${IosBarConfig.MODULE_PACKAGE}/files/sfpro.ttf"
    )

    private val cache = ConcurrentHashMap<Int, Typeface>()

    @Volatile
    private var moduleContextRef: Context? = null

    fun init(hostContext: Context) {
        if (moduleContextRef != null) return
        val app = hostContext.applicationContext ?: hostContext
        moduleContextRef = runCatching {
            if (app.packageName == IosBarConfig.MODULE_PACKAGE) {
                app
            } else {
                app.createPackageContext(IosBarConfig.MODULE_PACKAGE, Context.CONTEXT_IGNORE_SECURITY)
            }
        }.getOrNull()
    }

    fun get(context: Context?, weight: Int): Typeface {
        if (context != null && moduleContextRef == null) {
            init(context)
        }
        val clampedWeight = weight.coerceIn(400, 900)
        cache[clampedWeight]?.let { return it }
        val resolved = loadTypeface(clampedWeight)
        cache[clampedWeight] = resolved
        return resolved
    }

    private fun loadTypeface(weight: Int): Typeface {
        // 1. Optional user-supplied sfpro.ttf on device.
        for (path in USER_SFPRO_PATHS) {
            val file = File(path)
            if (file.isFile && file.canRead() && file.length() > 0L) {
                val tf = runCatching { buildVariableFileTypeface(file, weight) }.getOrNull()
                if (tf != null) return tf
            }
        }

        // 2. Bundled open-source Inter variable font (OFL-1.1).
        val modCtx = moduleContextRef
        if (modCtx != null) {
            val tf = runCatching { buildVariableAssetTypeface(modCtx, ASSET_INTER_VAR, weight) }.getOrNull()
            if (tf != null) return tf
        }

        // 3. Fallback to system typeface with requested weight.
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            Typeface.create(Typeface.DEFAULT, weight, false)
        } else {
            if (weight >= 650) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        }
    }

    private fun buildVariableFileTypeface(file: File, weight: Int): Typeface =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Typeface.Builder(file)
                .setFontVariationSettings("'wght' $weight")
                .build()
                ?: Typeface.create(Typeface.createFromFile(file), weight, false)
        } else {
            Typeface.createFromFile(file)
        }

    private fun buildVariableAssetTypeface(context: Context, assetPath: String, weight: Int): Typeface =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Typeface.Builder(context.assets, assetPath)
                .setFontVariationSettings("'wght' $weight")
                .build()
                ?: Typeface.create(Typeface.createFromAsset(context.assets, assetPath), weight, false)
        } else {
            Typeface.createFromAsset(context.assets, assetPath)
        }
}
