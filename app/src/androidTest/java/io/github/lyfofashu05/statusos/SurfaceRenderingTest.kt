package io.github.lyfofashu05.statusos

import android.annotation.SuppressLint
import android.app.UiAutomation
import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.drawable.GradientDrawable
import android.graphics.Canvas
import android.graphics.Color
import android.os.ParcelFileDescriptor
import android.view.ContextThemeWrapper
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.lyfofashu05.statusos.config.IosBarConfig
import io.github.lyfofashu05.statusos.config.PrefsStore
import io.github.lyfofashu05.statusos.databinding.ActivityMainBinding
import io.github.lyfofashu05.statusos.model.DisplayCorners
import io.github.lyfofashu05.statusos.model.SurfaceDesign.Glyph
import io.github.lyfofashu05.statusos.ui.MainActivity
import io.github.lyfofashu05.statusos.xposed.surface.BriefRingerVisibility
import io.github.lyfofashu05.statusos.xposed.surface.VolumePainter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.math.roundToInt

@RunWith(AndroidJUnit4::class)
class SurfaceRenderingTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    private fun withSettings(test: (MainActivity, ActivityMainBinding) -> Unit) {
        // 锁屏下 OriginOS 会阻止应用进程主动拉起界面。由测试框架启动，并保留无障碍服务。
        val name = MainActivity::class.java.name
        val monitor = instrumentation.addMonitor(name, null, false)
        val activity = try {
            val shell = instrumentation.getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES)
            val component = "${instrumentation.targetContext.packageName}/$name"
            val fd = shell.executeShellCommand("am start --activity-exclude-from-recents -n $component")
            val result = ParcelFileDescriptor.AutoCloseInputStream(fd).bufferedReader().use { it.readText() }
            checkNotNull(monitor.waitForActivityWithTimeout(10_000)) { "设置页未启动，系统返回 $result" }
        } finally {
            instrumentation.removeMonitor(monitor)
        }
        try {
            instrumentation.waitForIdleSync()
            lateinit var binding: ActivityMainBinding
            instrumentation.runOnMainSync {
                val content = activity.findViewById<ViewGroup>(android.R.id.content)
                binding = ActivityMainBinding.bind(content.getChildAt(0))
            }
            test(activity as MainActivity, binding)
        } finally {
            instrumentation.runOnMainSync { activity.finishAndRemoveTask() }
        }
    }

    @Test fun settingsPreviewUsesPhysicalDisplayCorners() = withSettings { activity, binding ->
        instrumentation.runOnMainSync {
            val display = DisplayCorners.read(activity)
            assertTrue(display.panel > 0)
            assertEquals(display.panel, display.card + (8 * display.density).roundToInt())
            if (binding.swCorners.isChecked) {
                assertTrue(binding.cornerSummary.text.contains("${display.panel} px"))
                for (group in listOf(binding.appearanceGroup, binding.brightnessGroup, binding.barDetails)) {
                    assertEquals(display.card.toFloat(), (group.background as GradientDrawable).cornerRadius, 0f)
                }
            }
        }
    }

    /** 只读取设置页并按需导出应用自身画面。 */
    @Test fun activityBindsCurrentOptions() = withSettings { activity, binding ->
        instrumentation.runOnMainSync {
            val prefs = PrefsStore(activity)
            assertEquals(prefs.isEnabled, binding.swEnabled.isChecked)
            assertEquals(prefs.iosControlCenter, binding.swControlCenter.isChecked)
            assertEquals(prefs.videoBrightness, binding.swVideoBrightness.isChecked)
            assertEquals(prefs.iosVolume, binding.swVolume.isChecked)
            assertEquals(prefs.unifiedCorners, binding.swCorners.isChecked)
            assertEquals(prefs.scalePercent.toFloat(), binding.sliderScale.value, 0f)
            assertTrue(binding.tvStatusTitle.text.isNotBlank())
            if (InstrumentationRegistry.getArguments().getString("capture") == "true") {
                // 在手机锁屏时只绘制应用自身，不接触锁屏或通知内容。
                val page = binding.root.getChildAt(0)
                val width = activity.resources.displayMetrics.widthPixels
                page.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
                page.layout(0, 0, width, page.measuredHeight)
                val bitmap = Bitmap.createBitmap(width, page.height, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(bitmap)
                canvas.drawColor(activity.getColor(R.color.page))
                page.draw(canvas)
                File(activity.cacheDir, "statusos-settings.png").outputStream().use {
                    check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it))
                }
                bitmap.recycle()
            }
        }
    }

    /** 逐项验证外观开关，保留原来没有偏好键、依靠模块默认值的状态。 */
    @Suppress("DEPRECATION")
    @SuppressLint("WorldReadableFiles")
    @Test fun appearanceSwitchesAreIndependent() = withSettings { activity, binding ->
        val prefs = PrefsStore(activity)
        val mode = if (prefs.isWorldReadableActive) Context.MODE_WORLD_READABLE else Context.MODE_PRIVATE
        val shared = activity.applicationContext.getSharedPreferences(IosBarConfig.PREFS_NAME, mode)
        val before = shared.all
        val center = prefs.iosControlCenter
        val continuity = prefs.videoBrightness
        val volume = prefs.iosVolume
        val corners = prefs.unifiedCorners
        val bar = prefs.isEnabled
        try {
            instrumentation.runOnMainSync {
                binding.swControlCenter.isChecked = !center
                assertEquals(continuity, prefs.videoBrightness)
                binding.swVideoBrightness.isChecked = !continuity
                assertEquals(!continuity, prefs.videoBrightness)
                assertEquals(!center, prefs.iosControlCenter)
                assertEquals(volume, prefs.iosVolume)
                assertEquals(corners, prefs.unifiedCorners)
                binding.swVolume.isChecked = !volume
                assertEquals(!volume, prefs.iosVolume)
                assertEquals(corners, prefs.unifiedCorners)
                binding.swCorners.isChecked = !corners
                assertEquals(!corners, prefs.unifiedCorners)
                val preview = binding.appearanceGroup.background as GradientDrawable
                val radius = if (corners) {
                    (activity.getDrawable(io.github.lyfofashu05.statusos.R.drawable.group) as GradientDrawable).cornerRadius
                } else {
                    DisplayCorners.read(activity).card.toFloat()
                }
                assertEquals(radius, preview.cornerRadius, 0f)
                assertEquals(!volume, prefs.iosVolume)
                assertEquals(!center, prefs.iosControlCenter)
                assertEquals(bar, prefs.isEnabled)
            }
            assertTrue(shared.edit().commit())
            assertEquals(!center, shared.all[IosBarConfig.KEY_IOS_CONTROL_CENTER])
            assertEquals(!continuity, shared.all[IosBarConfig.KEY_VIDEO_BRIGHTNESS])
            assertEquals(!volume, shared.all[IosBarConfig.KEY_IOS_VOLUME])
            assertEquals(!corners, shared.all[IosBarConfig.KEY_UNIFIED_CORNERS])
        } finally {
            val restore = shared.edit()
            for (key in listOf(IosBarConfig.KEY_IOS_CONTROL_CENTER, IosBarConfig.KEY_IOS_VOLUME,
                IosBarConfig.KEY_UNIFIED_CORNERS, IosBarConfig.KEY_VIDEO_BRIGHTNESS)) {
                if (before.containsKey(key)) restore.putBoolean(key, before[key] as Boolean)
                else restore.remove(key)
            }
            assertTrue(restore.commit())
            assertEquals(before, shared.all)
        }
    }

    @Test fun lowVolumeSymbolChangesContrastAcrossTheWaterline() {
        val bitmap = Bitmap.createBitmap(160, 592, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.BLACK)
        VolumePainter().draw(Canvas(bitmap), 160f, 592f, 4f, 76f / 592f, Glyph.SPEAKER,
            single = false, expand = false)
        assertTrue(Color.red(bitmap.getPixel(62, 510)) > 200)
        assertTrue(Color.red(bitmap.getPixel(62, 522)) < 160)
        assertEquals(Color.WHITE, bitmap.getPixel(30, 522))
        bitmap.recycle()
    }

    /** ROM 会复用同一按钮。验证重新挂载、异步显示和解绑，不触碰展开面板的独立按钮。 */
    @Test fun briefRingerStaysHiddenAcrossDialogReuse() = withSettings { activity, binding ->
        instrumentation.runOnMainSync {
            val parent = binding.barDetails
            val brief = View(activity)
            val expanded = View(activity)
            BriefRingerVisibility(brief)
            assertEquals(View.INVISIBLE, brief.visibility)
            parent.addView(expanded, 1, 1)
            try {
                repeat(3) {
                    brief.visibility = View.VISIBLE
                    parent.addView(brief, 1, 1)
                    assertTrue(brief.isAttachedToWindow)
                    assertEquals(View.INVISIBLE, brief.visibility)
                    brief.visibility = View.VISIBLE
                    parent.viewTreeObserver.dispatchOnPreDraw()
                    assertEquals(View.INVISIBLE, brief.visibility)
                    assertEquals(View.VISIBLE, expanded.visibility)
                    parent.removeView(brief)
                    brief.visibility = View.VISIBLE
                    parent.viewTreeObserver.dispatchOnPreDraw()
                    assertEquals(View.VISIBLE, brief.visibility)
                }
            } finally {
                parent.removeView(brief)
                parent.removeView(expanded)
            }
        }
    }

    @Test fun speakerAndLiquidStayDistinct() {
        val bitmap = Bitmap.createBitmap(160, 592, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val painter = VolumePainter()
        for (glyph in Glyph.entries) {
            bitmap.eraseColor(Color.BLACK)
            painter.draw(canvas, 160f, 592f, 4f, .44f, glyph, single = false, expand = true)
            assertEquals(Color.WHITE, bitmap.getPixel(80, 400))
            assertTrue(Color.red(bitmap.getPixel(80, 160)) < 100)
            assertTrue((470..550).any { y ->
                (34..126).any { x -> Color.red(bitmap.getPixel(x, y)) < 180 }
            })
        }
        bitmap.recycle()
    }

    @Test fun compactBarUsesTheEntireHeightWithoutExtraSymbols() {
        val bitmap = Bitmap.createBitmap(24, 560, Bitmap.Config.ARGB_8888)
        VolumePainter().draw(Canvas(bitmap), 24f, 560f, 4f, .5f, Glyph.SPEAKER, single = true, expand = false)
        for (y in 0 until 560) {
            val expected = if (y < 280) 0x55202731 else Color.WHITE
            assertEquals(Color.alpha(expected), Color.alpha(bitmap.getPixel(12, y)))
        }
        bitmap.recycle()
    }

    /** 仅在应用自己的视图树中检查窄屏、大字和深色；不修改系统字体或主题。 */
    @Test fun settingsFitLightDarkAndLargeType() {
        instrumentation.runOnMainSync {
            for ((night, scale, dp) in listOf(
                Triple(Configuration.UI_MODE_NIGHT_NO, 1f, 360),
                Triple(Configuration.UI_MODE_NIGHT_YES, 1f, 360),
                Triple(Configuration.UI_MODE_NIGHT_NO, 1.3f, 320)
            )) {
                val app = instrumentation.targetContext
                val config = Configuration(app.resources.configuration).apply {
                    uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or night
                    fontScale = scale
                }
                val theme = ContextThemeWrapper(app.createConfigurationContext(config), R.style.Theme_StatusOS)
                val binding = ActivityMainBinding.inflate(LayoutInflater.from(theme))
                val root = binding.root
                val density = theme.resources.displayMetrics.density
                val width = (density * dp).roundToInt()
                val height = (density * 760).roundToInt()
                val exact = View.MeasureSpec.EXACTLY
                root.measure(View.MeasureSpec.makeMeasureSpec(width, exact), View.MeasureSpec.makeMeasureSpec(height, exact))
                root.layout(0, 0, width, height)
                val controls = listOf(binding.swEnabled, binding.swControlCenter, binding.swVolume,
                    binding.swCorners, binding.swVideoBrightness, binding.swDualSimStacked,
                    binding.swClockCenter, binding.swHideNotifs, binding.swBatteryCapsule, binding.swSyncKeyguard,
                    binding.swShowAccessories, binding.swVolteVonr, binding.swNetworkSpeed, binding.btnImportFont)
                controls.forEach {
                    assertTrue(it.width > 0 && it.height >= 48 * density)
                    assertTrue(it.text.isNotBlank())
                    val text = (it as TextView).layout
                    assertEquals(it.text.length, text.getLineEnd(text.lineCount - 1))
                    assertEquals(0, text.getEllipsisCount(text.lineCount - 1))
                }
                assertTrue(binding.swEnabled.bottom <= binding.swControlCenter.top)
                assertTrue(binding.swControlCenter.bottom <= binding.swVolume.top)
                assertTrue(binding.swVolume.bottom <= binding.swCorners.top)
                val track = checkNotNull(binding.swCorners.trackTintList)
                val checked = intArrayOf(android.R.attr.state_checked)
                assertEquals(0xFF34C759.toInt(), track.getColorForState(checked, Color.TRANSPARENT))
                assertEquals(theme.getColor(R.color.switch_off), track.defaultColor)
                assertEquals(Color.WHITE, binding.swVolume.thumbTintList?.defaultColor)
                assertTrue(!binding.sliderScale.isTickVisible)
                assertTrue(binding.sliderScale.valueTo > binding.sliderScale.valueFrom)
                assertTrue(binding.btnRestartSystemUi.top >= binding.barDetails.bottom)
            }
        }
    }
}
