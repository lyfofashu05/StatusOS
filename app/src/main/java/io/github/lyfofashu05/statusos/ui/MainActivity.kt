package io.github.lyfofashu05.statusos.ui

import android.content.Intent
import android.content.res.Configuration
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.content.res.AppCompatResources
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.children
import com.google.android.material.slider.Slider
import io.github.lyfofashu05.statusos.BuildConfig
import io.github.lyfofashu05.statusos.R
import io.github.lyfofashu05.statusos.config.IosBarConfig
import io.github.lyfofashu05.statusos.config.PrefsStore
import io.github.lyfofashu05.statusos.databinding.ActivityMainBinding
import io.github.lyfofashu05.statusos.model.DisplayCorners
import io.github.lyfofashu05.statusos.xposed.ModuleStatus
import io.github.lyfofashu05.statusos.xposed.ui.StatusBarFont
import java.io.File
import kotlin.math.roundToInt

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var prefs: PrefsStore

    private val pickFontLauncher = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            importCustomFont(uri)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val isNight = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = !isNight
            isAppearanceLightNavigationBars = !isNight
        }

        binding = ActivityMainBinding.inflate(layoutInflater)
        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { view, insets ->
            val edges = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            view.setPadding(edges.left, edges.top, edges.right, edges.bottom)
            insets
        }
        setContentView(binding.root)

        prefs = PrefsStore(this)
        renderStatus()
        renderFontStatus()
        applyUniformFont(binding.root)
        bindControls()
    }

    private fun applyUniformFont(view: View) {
        if (view is TextView) {
            val weight = when {
                view.typeface?.style == Typeface.BOLD -> 700
                view.id == R.id.tvStatusTitle -> 600
                view.id == R.id.btnRestartSystemUi -> 600
                else -> 500
            }
            view.typeface = StatusBarFont.get(this, weight)
        }
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                applyUniformFont(view.getChildAt(i))
            }
        }
    }

    private fun renderFontStatus() {
        val custom = StatusBarFont.hasCustomSfPro(this)
        binding.tvFontStatus.text = getString(
            if (custom) R.string.font_status_custom else R.string.font_status_builtin
        )
    }

    private fun importCustomFont(uri: Uri) {
        val ok = runCatching {
            val bytes = contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return@runCatching false
            if (!StatusBarFont.isValidFontHeader(bytes)) {
                runOnUiThread {
                    Toast.makeText(this, R.string.font_import_invalid, Toast.LENGTH_LONG).show()
                }
                return
            }
            val internalFile = File(filesDir, StatusBarFont.CUSTOM_FONT_FILENAME)
            internalFile.writeBytes(bytes)
            runCatching {
                filesDir.setReadable(true, false)
                filesDir.setExecutable(true, false)
                internalFile.setReadable(true, false)
            }
            getExternalFilesDir(null)?.let { extDir ->
                runCatching {
                    val extFile = File(extDir, StatusBarFont.CUSTOM_FONT_FILENAME)
                    extFile.writeBytes(bytes)
                    extFile.setReadable(true, false)
                }
            }
            true
        }.onFailure {
            Log.e("StatusOS", "Failed to import custom font", it)
        }.getOrDefault(false)

        if (ok) {
            StatusBarFont.reload(this)
            applyUniformFont(binding.root)
            renderFontStatus()
            sendBroadcast(Intent(IosBarConfig.ACTION_RELOAD_CONFIG).setPackage(IosBarConfig.SYSTEMUI_PACKAGE))
            Toast.makeText(this, R.string.font_import_ok, Toast.LENGTH_LONG).show()
        } else {
            Toast.makeText(this, R.string.font_import_failed, Toast.LENGTH_LONG).show()
        }
    }

    private fun renderStatus() {
        val active = ModuleStatus.isModuleActive()
        val version = ModuleStatus.getActiveVersion().ifBlank { BuildConfig.VERSION_NAME }
        binding.tvStatusTitle.text = if (active) "Framework active · v$version" else "Module not enabled · v$version"
        binding.tvStatusTitle.setTextColor(getColor(if (active) R.color.positive else R.color.secondary))
        binding.tvStatusSub.text = when {
            !active -> "Enable this module in Vector or LSPosed and select System UI, Launcher, and Settings."
            !prefs.isWorldReadableActive -> "Unable to share preferences. Please check the module scope."
            else -> "Recommended scope: System UI, Launcher, and Settings"
        }
    }

    private fun renderCorners(enabled: Boolean) {
        val corners = if (enabled) runCatching { DisplayCorners.read(this) }
            .onFailure { Log.e("StatusOS", "Failed to read display corner radii", it) }.getOrNull() else null
        binding.cornerSummary.text = when {
            !enabled -> getString(R.string.corners_disabled)
            corners == null -> getString(R.string.corners_unavailable)
            else -> getString(R.string.settings_description, corners.panel, corners.panel / corners.density)
        }
        // Keep each group's background independent so disabling restores stock resource corners.
        for (group in listOf(binding.appearanceGroup, binding.brightnessGroup, binding.barDetails)) {
            group.background = checkNotNull(AppCompatResources.getDrawable(this, R.drawable.group)).mutate().also {
                if (corners != null) (it as GradientDrawable).cornerRadius = corners.card.toFloat()
            }
        }
    }

    private fun updateDetails(enabled: Boolean) {
        binding.barDetails.children.forEach { it.isEnabled = enabled }
        binding.barDetails.alpha = if (enabled) 1f else .5f
    }

    private fun bindControls() {
        binding.swEnabled.isChecked = prefs.isEnabled
        updateDetails(prefs.isEnabled)
        binding.swControlCenter.isChecked = prefs.iosControlCenter
        binding.swVideoBrightness.isChecked = prefs.videoBrightness
        binding.swVolume.isChecked = prefs.iosVolume
        binding.swCorners.isChecked = prefs.unifiedCorners
        renderCorners(prefs.unifiedCorners)
        binding.swControlCenter.setOnCheckedChangeListener { _, v -> prefs.iosControlCenter = v }
        binding.swVideoBrightness.setOnCheckedChangeListener { _, v -> prefs.videoBrightness = v }
        binding.swVolume.setOnCheckedChangeListener { _, v -> prefs.iosVolume = v }
        binding.swCorners.setOnCheckedChangeListener { _, v ->
            prefs.unifiedCorners = v
            renderCorners(v)
        }
        binding.swHideNotifs.isChecked = prefs.isHideNotificationIcons
        binding.swClockCenter.isChecked = prefs.isIosClockLayout
        binding.swDualSimStacked.isChecked = prefs.isDualSimStacked
        binding.swBatteryCapsule.isChecked = prefs.isIosBatteryCapsule
        binding.swSyncKeyguard.isChecked = prefs.isSyncKeyguard
        binding.swShowAccessories.isChecked = prefs.isShowStatusAccessories
        binding.swVolteVonr.isChecked = prefs.isShowVolteVonr
        binding.swNetworkSpeed.isChecked = prefs.isShowNetworkSpeed

        val snappedScale = snapSliderValue(binding.sliderScale, prefs.scalePercent.toFloat())
        binding.sliderScale.value = snappedScale
        binding.tvScaleLabel.text = getString(R.string.icon_size, snappedScale.toInt())

        val snappedClockSize = snapSliderValue(binding.sliderClockSize, prefs.clockSizeDpX10.toFloat())
        binding.sliderClockSize.value = snappedClockSize
        binding.tvClockSizeLabel.text = getString(R.string.clock_size, snappedClockSize / 10f)

        val notify = { sendBroadcast(Intent(IosBarConfig.ACTION_RELOAD_CONFIG).setPackage(IosBarConfig.SYSTEMUI_PACKAGE)) }

        binding.swEnabled.setOnCheckedChangeListener { _, v -> prefs.isEnabled = v; updateDetails(v); notify() }
        binding.swHideNotifs.setOnCheckedChangeListener { _, v -> prefs.isHideNotificationIcons = v; notify() }
        binding.swClockCenter.setOnCheckedChangeListener { _, v -> prefs.isIosClockLayout = v; notify() }
        binding.swDualSimStacked.setOnCheckedChangeListener { _, v -> prefs.isDualSimStacked = v; notify() }
        binding.swBatteryCapsule.setOnCheckedChangeListener { _, v -> prefs.isIosBatteryCapsule = v; notify() }
        binding.swSyncKeyguard.setOnCheckedChangeListener { _, v -> prefs.isSyncKeyguard = v; notify() }
        binding.swShowAccessories.setOnCheckedChangeListener { _, v -> prefs.isShowStatusAccessories = v; notify() }
        binding.swVolteVonr.setOnCheckedChangeListener { _, v -> prefs.isShowVolteVonr = v; notify() }
        binding.swNetworkSpeed.setOnCheckedChangeListener { _, v -> prefs.isShowNetworkSpeed = v; notify() }

        binding.btnImportFont.setOnClickListener {
            pickFontLauncher.launch(arrayOf("*/*"))
        }

        binding.sliderScale.addOnChangeListener { _, v, fromUser ->
            val pct = v.toInt()
            binding.tvScaleLabel.text = getString(R.string.icon_size, pct)
            if (fromUser) {
                prefs.scalePercent = pct
                notify()
            }
        }

        binding.sliderClockSize.addOnChangeListener { _, v, fromUser ->
            val raw = v.toInt()
            binding.tvClockSizeLabel.text = getString(R.string.clock_size, raw / 10f)
            if (fromUser) {
                prefs.clockSizeDpX10 = raw
                notify()
            }
        }

        binding.btnRestartSystemUi.setOnClickListener {
            Thread {
                val ok = runCatching {
                    // Match only primary-user UIDs (< 100000) to avoid killing cloned profile apps.
                    val command = """
                        processes=$(ps -A -o UID,PID,NAME) || exit 1
                        for host in com.android.settings com.bbk.launcher2 com.android.systemui
                        do
                            pid=$(echo "${'$'}processes" | awk -v host="${'$'}host" '${'$'}1 < 100000 && ${'$'}3 == host {print ${'$'}2}') || exit 1
                            if [ -n "${'$'}pid" ]; then kill -TERM "${'$'}pid" || exit 1; fi
                        done
                    """.trimIndent()
                    Runtime.getRuntime().exec(arrayOf("su", "-c", command)).waitFor() == 0
                }.onFailure { Log.e("StatusOS", "Failed to restart UI", it) }.getOrDefault(false)
                if (!ok) {
                    runOnUiThread {
                        Toast.makeText(
                            this,
                            "Could not restart all UI processes. Please check Root permission for StatusOS.",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
            }.start()
        }
    }

    private fun snapSliderValue(slider: Slider, raw: Float): Float {
        val clamped = raw.coerceIn(slider.valueFrom, slider.valueTo)
        val step = slider.stepSize
        if (step <= 0f) return clamped
        val steps = ((clamped - slider.valueFrom) / step).roundToInt()
        return (slider.valueFrom + steps * step).coerceIn(slider.valueFrom, slider.valueTo)
    }
}
