package io.github.lyfofashu05.statusos.ui

import android.animation.ObjectAnimator
import android.animation.PropertyValuesHolder
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Intent
import android.content.res.Configuration
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.util.Log
import android.view.MotionEvent
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.content.res.AppCompatResources
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.children
import io.github.lyfofashu05.statusos.BuildConfig
import io.github.lyfofashu05.statusos.R
import io.github.lyfofashu05.statusos.config.IosBarConfig
import io.github.lyfofashu05.statusos.config.PrefsStore
import io.github.lyfofashu05.statusos.databinding.ActivityMainBinding
import io.github.lyfofashu05.statusos.model.DisplayCorners
import io.github.lyfofashu05.statusos.xposed.ModuleStatus

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var prefs: PrefsStore
    private var pulseAnimator: ObjectAnimator? = null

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
        ViewCompat.setOnApplyWindowInsetsListener(binding.scrollView) { view, insets ->
            val edges = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            view.setPadding(edges.left, edges.top, edges.right, edges.bottom)
            insets
        }
        setContentView(binding.root)

        prefs = PrefsStore(this)
        renderStatus()
        bindControls()
        playEntranceAnimations()
    }

    override fun onDestroy() {
        pulseAnimator?.cancel()
        pulseAnimator = null
        super.onDestroy()
    }

    private fun renderStatus() {
        val active = ModuleStatus.isModuleActive()
        val version = ModuleStatus.getActiveVersion().ifBlank { BuildConfig.VERSION_NAME }
        binding.tvStatusTitle.text = if (active) "Active · v$version" else "Inactive · v$version"
        binding.tvStatusTitle.setTextColor(getColor(if (active) R.color.positive else R.color.secondary))
        (binding.statusDot.background?.mutate() as? GradientDrawable)?.setColor(
            getColor(if (active) R.color.positive else R.color.secondary)
        )
        binding.tvStatusSub.text = when {
            !active -> "Enable StatusOS in Vector or LSPosed and select System UI, Launcher, and Settings."
            !prefs.isWorldReadableActive -> "Unable to share preferences. Please check the module scope."
            else -> "Scope: System UI · Launcher · Settings"
        }
        if (active) {
            pulseAnimator?.cancel()
            pulseAnimator = ObjectAnimator.ofPropertyValuesHolder(
                binding.statusDot,
                PropertyValuesHolder.ofFloat(View.SCALE_X, 1f, 1.38f, 1f),
                PropertyValuesHolder.ofFloat(View.SCALE_Y, 1f, 1.38f, 1f),
                PropertyValuesHolder.ofFloat(View.ALPHA, 1f, 0.55f, 1f)
            ).apply {
                duration = 2000L
                repeatCount = ValueAnimator.INFINITE
                interpolator = DecelerateInterpolator()
                start()
            }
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
        // Keep each glass group's background independent so disabling restores resource corners.
        for (group in listOf(binding.appearanceGroup, binding.brightnessGroup, binding.barDetails)) {
            group.background = checkNotNull(AppCompatResources.getDrawable(this, R.drawable.group)).mutate().also {
                if (corners != null) (it as GradientDrawable).cornerRadius = corners.card.toFloat()
            }
        }
    }

    private fun updateDetails(enabled: Boolean) {
        binding.barDetails.children.forEach { it.isEnabled = enabled }
        binding.barDetails.animate()
            .alpha(if (enabled) 1f else 0.52f)
            .setDuration(220L)
            .setInterpolator(DecelerateInterpolator())
            .start()
    }

    private fun bounceFeedback(view: View) {
        view.animate().cancel()
        view.animate()
            .scaleX(0.985f)
            .scaleY(0.985f)
            .setDuration(90L)
            .withEndAction {
                view.animate()
                    .scaleX(1f)
                    .scaleY(1f)
                    .setDuration(240L)
                    .setInterpolator(OvershootInterpolator(1.8f))
                    .start()
            }
            .start()
    }

    private fun playEntranceAnimations() {
        val items = listOf(
            binding.tvAppTitle,
            binding.statusPill,
            binding.tvStatusSub,
            binding.hdrAppearance,
            binding.appearanceGroup,
            binding.cornerSummary,
            binding.hdrBrightness,
            binding.brightnessGroup,
            binding.noteBrightness,
            binding.hdrDetails,
            binding.barDetails,
            binding.btnRestartSystemUi,
            binding.noteRestart
        )
        val offsetPx = 22f * resources.displayMetrics.density
        items.forEachIndexed { i, view ->
            view.alpha = 0f
            view.translationY = offsetPx
            view.scaleX = 0.97f
            view.scaleY = 0.97f
            view.animate()
                .alpha(1f)
                .translationY(0f)
                .scaleX(1f)
                .scaleY(1f)
                .setStartDelay(i * 28L)
                .setDuration(420L)
                .setInterpolator(DecelerateInterpolator(1.6f))
                .start()
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun bindControls() {
        binding.swEnabled.isChecked = prefs.isEnabled
        updateDetails(prefs.isEnabled)
        binding.swVideoBrightness.isChecked = prefs.videoBrightness
        binding.swCorners.isChecked = prefs.unifiedCorners
        renderCorners(prefs.unifiedCorners)

        val notifyRestartNeeded = {
            Toast.makeText(this, "Restart System UI to apply", Toast.LENGTH_SHORT).show()
        }
        binding.swVideoBrightness.setOnCheckedChangeListener { v, checked ->
            prefs.videoBrightness = checked
            bounceFeedback(v)
        }
        binding.swCorners.setOnCheckedChangeListener { v, checked ->
            prefs.unifiedCorners = checked
            renderCorners(checked)
            bounceFeedback(v)
            notifyRestartNeeded()
        }
        binding.swHideNotifs.isChecked = prefs.isHideNotificationIcons
        binding.swClockCenter.isChecked = prefs.isIosClockLayout
        binding.swDualSimStacked.isChecked = prefs.isDualSimStacked
        binding.swBatteryCapsule.isChecked = prefs.isIosBatteryCapsule
        binding.swSyncKeyguard.isChecked = prefs.isSyncKeyguard
        binding.swShowAccessories.isChecked = prefs.isShowStatusAccessories
        binding.swVolteVonr.isChecked = prefs.isShowVolteVonr
        binding.swNetworkSpeed.isChecked = prefs.isShowNetworkSpeed

        val notify = { sendBroadcast(Intent(IosBarConfig.ACTION_RELOAD_CONFIG).setPackage(IosBarConfig.SYSTEMUI_PACKAGE)) }

        binding.swEnabled.setOnCheckedChangeListener { v, checked ->
            prefs.isEnabled = checked; updateDetails(checked); bounceFeedback(v); notify()
        }
        binding.swHideNotifs.setOnCheckedChangeListener { v, checked ->
            prefs.isHideNotificationIcons = checked; bounceFeedback(v); notify()
        }
        binding.swClockCenter.setOnCheckedChangeListener { v, checked ->
            prefs.isIosClockLayout = checked; bounceFeedback(v); notify()
        }
        binding.swDualSimStacked.setOnCheckedChangeListener { v, checked ->
            prefs.isDualSimStacked = checked; bounceFeedback(v); notify()
        }
        binding.swBatteryCapsule.setOnCheckedChangeListener { v, checked ->
            prefs.isIosBatteryCapsule = checked; bounceFeedback(v); notify()
        }
        binding.swSyncKeyguard.setOnCheckedChangeListener { v, checked ->
            prefs.isSyncKeyguard = checked; bounceFeedback(v); notify()
        }
        binding.swShowAccessories.setOnCheckedChangeListener { v, checked ->
            prefs.isShowStatusAccessories = checked; bounceFeedback(v); notify()
        }
        binding.swVolteVonr.setOnCheckedChangeListener { v, checked ->
            prefs.isShowVolteVonr = checked; bounceFeedback(v); notify()
        }
        binding.swNetworkSpeed.setOnCheckedChangeListener { v, checked ->
            prefs.isShowNetworkSpeed = checked; bounceFeedback(v); notify()
        }

        binding.btnRestartSystemUi.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    v.animate().scaleX(0.955f).scaleY(0.955f).setDuration(90L).start()
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    v.animate().scaleX(1f).scaleY(1f).setDuration(260L)
                        .setInterpolator(OvershootInterpolator(2.0f)).start()
                }
            }
            false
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
}
