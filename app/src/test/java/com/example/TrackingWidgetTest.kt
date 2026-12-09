package com.example

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import com.example.data.model.LiveTrackingState
import com.example.service.TrackingAppWidgetProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream

/** Widget budowany tak jak w launcherze (RemoteViews.apply) – każdy stan i oba rozmiary. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "pl-rPL-xxhdpi", sdk = [36])
class TrackingWidgetTest {

    private val app: Application = ApplicationProvider.getApplicationContext()

    private val idle = LiveTrackingState()
    private val active = LiveTrackingState(
        isTrackingActive = true, totalDistanceMeters = 64_250.0, currentSpeedKmh = 47.0,
        trackingDurationMillis = 5 * 3600_000L + 14 * 60_000L + 37_000L, startTimeMillis = 1L
    )
    private val paused = active.copy(isPaused = true, currentSpeedKmh = 0.0)

    private fun render(state: LiveTrackingState, compact: Boolean, name: String, widthDp: Int = 320, narrow: Boolean = false): View {
        val density = app.resources.displayMetrics.density
        val w = (widthDp * density).toInt()
        val h = ((if (compact) 76 else 160) * density).toInt()
        val parent = FrameLayout(app)
        val view = TrackingAppWidgetProvider.buildViews(app, state, compact, narrow).apply(app, parent)
        parent.addView(view, FrameLayout.LayoutParams(w, h))
        parent.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
        parent.layout(0, 0, w, h)
        if (System.getProperty("roborazzi.test.record") == "true") {
            val bmp = Bitmap.createBitmap(w + 48, h + 48, Bitmap.Config.ARGB_8888)
            val c = Canvas(bmp)
            c.drawColor(Color.parseColor("#FF5B7083")) // tło ekranu głównego
            c.translate(24f, 24f)
            parent.draw(c)
            File("build/widget").mkdirs()
            FileOutputStream("build/widget/$name.png").use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        return view
    }

    private fun text(v: View, id: Int) = v.findViewById<TextView>(id).text.toString()

    @Test
    fun fullLayoutAllStates() {
        val i = render(idle, compact = false, name = "full_idle")
        assertEquals("ZATRZYMANE", text(i, R.id.widget_status_text))
        assertEquals("START", text(i, R.id.widget_start_stop_label))
        assertEquals(View.GONE, i.findViewById<View>(R.id.widget_btn_pause).visibility)

        val a = render(active, compact = false, name = "full_active")
        assertEquals("W TRASIE", text(a, R.id.widget_status_text))
        assertEquals("STOP", text(a, R.id.widget_start_stop_label))
        assertEquals("64,3 km", text(a, R.id.widget_distance))
        assertEquals("47 km/h", text(a, R.id.widget_speed))
        assertEquals(View.VISIBLE, a.findViewById<View>(R.id.widget_stats).visibility)

        val p = render(paused, compact = false, name = "full_paused")
        assertEquals("PAUZA", text(p, R.id.widget_status_text))
        // Najwęższy dozwolony rozmiar – liczby same się zmniejszają
        val n = render(active, compact = false, name = "full_active_narrow", widthDp = 250, narrow = true)
        assertEquals("W TRASIE · 47 km/h", text(n, R.id.widget_status_text))
        assertEquals(View.GONE, n.findViewById<View>(R.id.widget_speed_column).visibility)
    }

    @Test
    fun compactLayoutAllStates() {
        val i = render(idle, compact = true, name = "compact_idle")
        assertEquals("Gotowy do drogi", text(i, R.id.widget_distance))
        val a = render(active, compact = true, name = "compact_active")
        assertEquals("W TRASIE · 47 km/h", text(a, R.id.widget_status_text))
        assertEquals(View.VISIBLE, a.findViewById<View>(R.id.widget_time).visibility)
        val p = render(paused, compact = true, name = "compact_paused")
        assertEquals("PAUZA", text(p, R.id.widget_status_text))
    }

    @Test
    fun refreshesOnlyOnVisibleChange() {
        val k1 = TrackingAppWidgetProvider.displayKey(active)
        // Sam upływ czasu i drobna zmiana dystansu (< 100 m) nie odświeżają widgetu
        assertEquals(k1, TrackingAppWidgetProvider.displayKey(active.copy(trackingDurationMillis = active.trackingDurationMillis + 5_000, totalDistanceMeters = 64_260.0)))
        assertNotEquals(k1, TrackingAppWidgetProvider.displayKey(active.copy(totalDistanceMeters = 64_350.0)))
        assertNotEquals(k1, TrackingAppWidgetProvider.displayKey(paused))
    }
}
