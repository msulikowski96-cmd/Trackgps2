package com.example

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.view.LayoutInflater
import android.view.View
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import com.example.data.model.LiveTrackingState
import com.example.service.FloatingBarService
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream

/** Mini-pasek nad innymi aplikacjami: wygląd w każdym stanie (rozwinięty i zwinięty). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "pl-rPL-xxhdpi", sdk = [36])
class FloatingBarTest {

    private val app: Application = ApplicationProvider.getApplicationContext()

    private val idle = LiveTrackingState()
    private val active = LiveTrackingState(
        isTrackingActive = true, totalDistanceMeters = 64_250.0, currentSpeedKmh = 47.0,
        trackingDurationMillis = 5 * 3600_000L + 14 * 60_000L + 37_000L
    )
    private val paused = active.copy(isPaused = true, currentSpeedKmh = 0.0)

    private fun render(state: LiveTrackingState, name: String, collapsed: Boolean = false): View {
        val root = LayoutInflater.from(app).inflate(R.layout.layout_floating_bar, null)
        FloatingBarService.bindState(root, state)
        if (collapsed) {
            root.findViewById<View>(R.id.floating_expanded_bar).visibility = View.GONE
            root.findViewById<View>(R.id.floating_collapsed_bubble).visibility = View.VISIBLE
        }
        val spec = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        root.measure(spec, spec)
        root.layout(0, 0, root.measuredWidth, root.measuredHeight)
        if (System.getProperty("roborazzi.test.record") == "true") {
            val bmp = Bitmap.createBitmap(root.measuredWidth + 48, root.measuredHeight + 48, Bitmap.Config.ARGB_8888)
            val c = Canvas(bmp)
            c.drawColor(Color.parseColor("#FF1F2937")) // tło innej aplikacji
            c.translate(24f, 24f)
            root.draw(c)
            File("build/floating").mkdirs()
            FileOutputStream("build/floating/$name.png").use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        return root
    }

    private fun text(v: View, id: Int) = v.findViewById<TextView>(id).text.toString()

    @Test
    fun allStates() {
        val i = render(idle, "idle")
        assertEquals("GOTOWY", text(i, R.id.floating_tv_status))
        val idleWidthDp = i.findViewById<View>(R.id.floating_expanded_bar).measuredWidth / app.resources.displayMetrics.density
        assertTrue("szerokość $idleWidthDp dp", idleWidthDp <= 340f)
        assertEquals("Zacznij dzień", i.findViewById<View>(R.id.floating_btn_pause).contentDescription)

        val a = render(active, "active")
        assertEquals("47", text(a, R.id.floating_tv_speed))
        assertEquals("W TRASIE", text(a, R.id.floating_tv_status))
        assertEquals("64,3 km", text(a, R.id.floating_tv_distance))
        assertEquals("5:14:37", text(a, R.id.floating_tv_time))
        // Mieści się na wąskim telefonie (360 dp)
        val widthDp = a.findViewById<View>(R.id.floating_expanded_bar).measuredWidth / app.resources.displayMetrics.density
        assertTrue("szerokość $widthDp dp", widthDp <= 340f)
        assertEquals("Pauza", a.findViewById<View>(R.id.floating_btn_pause).contentDescription)

        val p = render(paused, "paused")
        assertEquals("PAUZA", text(p, R.id.floating_tv_status))
        assertEquals("Wznów trasę", p.findViewById<View>(R.id.floating_btn_pause).contentDescription)

        render(active, "bubble", collapsed = true)
    }
}
