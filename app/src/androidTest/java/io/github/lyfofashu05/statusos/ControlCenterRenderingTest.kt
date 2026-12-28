package io.github.lyfofashu05.statusos

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.HardwareRenderer
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.RenderNode
import android.graphics.drawable.AnimationDrawable
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.VectorDrawable
import android.media.ImageReader
import android.view.View
import android.widget.ImageView
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import io.github.lyfofashu05.statusos.model.ControlCenterDesign.Glyph
import io.github.lyfofashu05.statusos.xposed.surface.ControlButton
import io.github.lyfofashu05.statusos.xposed.surface.ControlGlass
import io.github.lyfofashu05.statusos.xposed.surface.ControlGlass.Surface
import io.github.lyfofashu05.statusos.xposed.surface.ControlGlyph
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ControlCenterRenderingTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext

    @Test fun rimAndFillFollowTheNativePathAndDetachCleanly() = instrumentation.runOnMainSync {
        val host = View(context)
        val shape = Path().apply { addCircle(50f, 50f, 50f, Path.Direction.CW) }
        val glass = ControlGlass(host, Surface.TILE, shape)
        val output = Bitmap.createBitmap(148, 124, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        fun redraw() {
            output.eraseColor(Color.TRANSPARENT)
            host.draw(canvas)
        }
        fun alpha(x: Int, y: Int) = Color.alpha(output.getPixel(x, y))
        try {
            host.layout(0, 0, 100, 100)
            glass.attach()
            redraw()
            val initial = alpha(50, 50)
            assertTrue(initial > 0 && initial < alpha(50, 1))
            assertEquals(0, alpha(1, 1))
            glass.attach()
            redraw()
            assertEquals(initial, alpha(50, 50))
            glass.setLit(true)
            redraw()
            assertTrue(alpha(50, 50) > initial)
            glass.alpha = 0
            redraw()
            assertEquals(0, alpha(50, 50))
            glass.alpha = 255
            // 原生插件会复用路径对象，下一帧必须读到变更后的轮廓。
            shape.rewind()
            shape.addCircle(108f, 70f, 38f, Path.Direction.CW)
            host.layout(0, 0, 148, 124)
            redraw()
            assertEquals(148, glass.bounds.width())
            assertEquals(0, alpha(50, 50))
            assertTrue(alpha(108, 70) > 0)
            glass.detach()
            glass.detach()
            redraw()
            assertEquals(0, alpha(108, 70))
            host.layout(0, 0, 100, 100)
            assertEquals(148, glass.bounds.width())
        } finally {
            glass.detach()
            output.recycle()
        }
    }

    @Test fun playerAndTrackOnlyLightTheEdges() = instrumentation.runOnMainSync {
        val host = View(context).apply { layout(0, 0, 128, 160) }
        val shape = Path().apply { addRoundRect(0f, 0f, 128f, 160f, 36f, 36f, Path.Direction.CW) }
        val bitmap = Bitmap.createBitmap(128, 160, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        for (kind in listOf(Surface.MEDIA, Surface.CARD, Surface.TRACK, Surface.LEVEL)) {
            val glass = if (kind == Surface.MEDIA) ControlGlass(host, kind, mediaRadius = 36f)
                else ControlGlass(host, kind, shape)
            glass.attach()
            bitmap.eraseColor(Color.TRANSPARENT)
            host.draw(canvas)
            val center = Color.alpha(bitmap.getPixel(64, 80))
            assertTrue(Color.alpha(bitmap.getPixel(64, 1)) > 0)
            if (kind == Surface.CARD || kind == Surface.LEVEL) assertTrue(center > 0)
            else assertEquals(0, center)
            if (kind != Surface.LEVEL) assertEquals(0, Color.alpha(bitmap.getPixel(0, 0)))
            glass.detach()
        }
        bitmap.recycle()
    }

    @Test fun staticGlyphsHaveTransparentCutouts() {
        val output = Bitmap.createBitmap(100, 100, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        for (kind in Glyph.entries) {
            val glyph = ControlGlyph(kind, 100)
            output.eraseColor(Color.TRANSPARENT)
            glyph.setBounds(0, 0, 100, 100)
            glyph.draw(canvas)
            val (solid, hole) = when (kind) {
                Glyph.CALCULATOR -> 42 to 35
                Glyph.RECORD -> 50 to 35
                Glyph.FLASHLIGHT -> 60 to 48
            }
            assertEquals(Color.WHITE, output.getPixel(50, solid))
            assertEquals(0, output.getPixel(50, hole))
            assertEquals(0, output.getPixel(0, 0))
        }
        output.recycle()
    }

    /** 软画布上透明不代表合成后仍透明。使用手机的硬件渲染器验证实际网格大小下的屏幕与九枚按键。 */
    @SdkSuppress(minSdkVersion = 29)
    @Test fun calculatorKeypadSurvivesHardwareRendering() {
        val size = 224
        val node = RenderNode("计算器磁贴")
        node.setPosition(0, 0, size, size)
        val canvas = node.beginRecording()
        canvas.drawColor(Color.BLACK)
        canvas.scale(1.16f, 1.16f, 112f, 112f)
        val glyph = ControlGlyph(Glyph.CALCULATOR, size)
        glyph.setBounds(0, 0, size, size)
        glyph.draw(canvas)
        node.endRecording()
        ImageReader.newInstance(size, size, PixelFormat.RGBA_8888, 2).use { reader ->
            val renderer = HardwareRenderer()
            try {
                renderer.setSurface(reader.surface)
                renderer.setContentRoot(node)
                val status = renderer.createRenderRequest().setWaitForPresent(true).syncAndDraw()
                checkNotNull(reader.acquireNextImage()) { "未取得合成帧，状态为 $status" }.use { image ->
                    val plane = image.planes.first()
                    val pixels = plane.buffer
                    fun channel(x: Float, y: Float): Int {
                        val px = (112 + (x - 50) * 2.24f * 1.16f).toInt()
                        val py = (112 + (y - 50) * 2.24f * 1.16f).toInt()
                        return pixels.get(py * plane.rowStride + px * plane.pixelStride).toInt() and 255
                    }
                    assertTrue("机身应为白色", channel(50f, 42f) > 230)
                    assertTrue("屏幕应透出底色", channel(50f, 35f) < 25)
                    for (row in 0..2) for (column in 0..2) {
                        assertTrue("按键未镂空 $row/$column",
                            channel(41.1f + column * 8.9f, 46.7f + row * 9f) < 25)
                    }
                }
            } finally {
                renderer.destroy()
            }
        }
    }

    @Test fun recordingAndAnimationsTakePriorityOverTheIdleGlyph() = instrumentation.runOnMainSync {
        val image = ImageView(context)
        val first = VectorDrawable()
        val latest = VectorDrawable()
        val button = ControlButton(image, "screen_record", 224)
        image.setImageDrawable(first)
        button.refresh(1, false)
        assertTrue(image.drawable is ControlGlyph)
        button.refresh(2, false)
        assertSame(first, image.drawable)
        button.refresh(1, false)
        image.setImageDrawable(latest)
        button.refresh(1, false)
        button.restore()
        assertSame(latest, image.drawable)
        button.refresh(1, false)
        val animation = AnimationDrawable()
        image.setImageDrawable(animation)
        button.refresh(1, false)
        button.restore()
        assertSame(animation, image.drawable)
    }

    @Test fun stateChangesPreserveSystemFiltersAndRestoreTheOriginalSize() = instrumentation.runOnMainSync {
        val image = ImageView(context).apply {
            setImageDrawable(ColorDrawable(Color.WHITE))
            scaleX = 0.9f
            scaleY = 0.8f
        }
        val button = ControlButton(image, "bluetooth", 224)
        button.refresh(2, false)
        assertNotNull(image.colorFilter)
        assertEquals(0.99f, image.scaleX, 0.001f)
        assertEquals(0.88f, image.scaleY, 0.001f)
        button.refresh(2, false)
        assertEquals(0.99f, image.scaleX, 0.001f)
        button.refresh(1, false)
        assertNull(image.colorFilter)
        image.setImageDrawable(AnimationDrawable())
        button.refresh(2, false)
        assertNull(image.colorFilter)
        image.setImageDrawable(ColorDrawable(Color.WHITE))
        button.refresh(2, false)
        val policy = PorterDuffColorFilter(Color.GRAY, PorterDuff.Mode.SRC_IN)
        image.colorFilter = policy
        button.refresh(2, true)
        assertSame(policy, image.colorFilter)
        button.refresh(2, false)
        button.restore()
        assertEquals(0.9f, image.scaleX, 0f)
        assertEquals(0.8f, image.scaleY, 0f)
        assertSame(policy, image.colorFilter)
    }
}
