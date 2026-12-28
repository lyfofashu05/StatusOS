package io.github.lyfofashu05.statusos.xposed.ui

import android.content.Context
import android.graphics.Typeface
import android.os.Build
import io.github.lyfofashu05.statusos.config.IosBarConfig
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * Loads one uniform typeface across the status bar, control center, battery,
 * clock, and module UI with exact iOS-matched variable weights.
 * Prefers a user-imported `sfpro.ttf` (internal filesDir, external filesDir, or
 * `/data/local/tmp/sfpro.ttf`); falls back to the bundled OFL-1.1 Inter variable
 * font (`assets/fonts/InterVariable.ttf`) and then the system typeface.
 */
object StatusBarFont {

    const val CUSTOM_FONT_FILENAME = "sfpro.ttf"
    private const val ASSET_INTER_VAR = "fonts/InterVariable.ttf"
    private val EXTRA_SFPRO_PATHS = listOf(
        "/data/local/tmp/$CUSTOM_FONT_FILENAME",
        "/storage/emulated/0/Android/data/${IosBarConfig.MODULE_PACKAGE}/files/$CUSTOM_FONT_FILENAME"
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

    fun reload(context: Context? = null) {
        cache.clear()
        if (context != null) {
            moduleContextRef = null
            init(context)
        }
    }

    fun hasCustomSfPro(context: Context): Boolean = findCustomFontFile(context) != null

    fun isValidFontHeader(bytes: ByteArray): Boolean {
        if (bytes.size < 4) return false
        val b0 = bytes[0].toInt() and 0xFF
        val b1 = bytes[1].toInt() and 0xFF
        val b2 = bytes[2].toInt() and 0xFF
        val b3 = bytes[3].toInt() and 0xFF
        // TrueType (00 01 00 00), OpenType CFF (OTTO), Apple TrueType (true), Type1 (typ1), TTC (ttcf)
        return (b0 == 0x00 && b1 == 0x01 && b2 == 0x00 && b3 == 0x00) ||
            (b0 == 'O'.code && b1 == 'T'.code && b2 == 'T'.code && b3 == 'O'.code) ||
            (b0 == 't'.code && b1 == 'r'.code && b2 == 'u'.code && b3 == 'e'.code) ||
            (b0 == 't'.code && b1 == 'y'.code && b2 == 'p'.code && b3 == '1'.code) ||
            (b0 == 't'.code && b1 == 't'.code && b2 == 'c'.code && b3 == 'f'.code)
    }

    fun get(context: Context?, weight: Int): Typeface {
        if (context != null && moduleContextRef == null) {
            init(context)
        }
        val clampedWeight = weight.coerceIn(400, 900)
        cache[clampedWeight]?.let { return it }
        val resolved = loadTypeface(clampedWeight, context)
        cache[clampedWeight] = resolved
        return resolved
    }

    private fun findCustomFontFile(context: Context?): File? {
        val candidates = buildList<File> {
            val ctx = moduleContextRef ?: context
            if (ctx != null) {
                add(File(ctx.filesDir, CUSTOM_FONT_FILENAME))
                ctx.getExternalFilesDir(null)?.let { add(File(it, CUSTOM_FONT_FILENAME)) }
            }
            for (path in EXTRA_SFPRO_PATHS) {
                add(File(path))
            }
        }
        return candidates.firstOrNull { file ->
            runCatching { file.isFile && file.canRead() && file.length() > 0L }.getOrDefault(false)
        }
    }

    private fun loadTypeface(weight: Int, context: Context?): Typeface {
        // 1. User-imported or user-placed sfpro.ttf.
        val customFile = findCustomFontFile(context)
        if (customFile != null) {
            val tf = runCatching { buildVariableFileTypeface(customFile, weight) }.getOrNull()
            if (tf != null) return tf
        }

        // 2. Bundled open-source Inter variable font (OFL-1.1) as fallback.
        val modCtx = moduleContextRef ?: context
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
            runCatching {
                Typeface.Builder(file)
                    .setFontVariationSettings("'wght' $weight")
                    .build()
            }.getOrNull()
                ?: Typeface.create(Typeface.createFromFile(file), weight, false)
        } else {
            Typeface.createFromFile(file)
        }

    private fun buildVariableAssetTypeface(context: Context, assetPath: String, weight: Int): Typeface =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            runCatching {
                Typeface.Builder(context.assets, assetPath)
                    .setFontVariationSettings("'wght' $weight")
                    .build()
            }.getOrNull()
                ?: Typeface.create(Typeface.createFromAsset(context.assets, assetPath), weight, false)
        } else {
            Typeface.createFromAsset(context.assets, assetPath)
        }
}
