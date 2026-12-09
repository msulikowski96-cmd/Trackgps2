package com.example

import com.example.service.MotionTracker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MotionTrackerTest {

    // ok. 11 m na każde 0.0001° szerokości geograficznej
    private fun fix(t: Long, latSteps: Int, speedKmh: Double?, acc: Float = 5f) =
        MotionTracker.Fix(52.0 + latSteps * 0.0001, 21.0, t * 1000, speedKmh, acc)

    @Test
    fun missingSpeedIsDerivedFromMovement() {
        val m = MotionTracker()
        m.speedOf(fix(0, 0, 40.0))
        // 4 s, ok. 44 m, odczyt bez prędkości → ok. 40 km/h, a nie 0
        val s = m.speedOf(fix(4, 4, null))
        assertTrue("prędkość $s", s in 35.0..45.0)
    }

    @Test
    fun zeroSpeedWhileClearlyMovingIsDerived() {
        val m = MotionTracker()
        m.speedOf(fix(0, 0, 40.0))
        val s = m.speedOf(fix(4, 4, 0.0))
        assertTrue("prędkość $s", s > 30.0)
    }

    @Test
    fun gpsJitterIsNotSpeed() {
        val m = MotionTracker()
        m.speedOf(fix(0, 0, 0.0, acc = 12f))
        assertEquals(0.0, m.speedOf(fix(4, 1, null, acc = 12f)), 0.01)
    }

    @Test
    fun singleLowReadingDoesNotStopTheTrip() {
        val m = MotionTracker()
        m.startMoving(0)
        assertFalse(m.isStopConfirmed(fix(0, 0, 40.0), 40.0))
        assertFalse(m.isStopConfirmed(fix(4, 4, 0.0), 0.0))
        assertFalse(m.isStopConfirmed(fix(8, 8, 0.0), 0.0))
        assertFalse(m.isStopConfirmed(fix(12, 12, 40.0), 40.0))
    }

    @Test
    fun realStopIsConfirmedAfter15Seconds() {
        val m = MotionTracker()
        m.startMoving(0)
        assertFalse(m.isStopConfirmed(fix(0, 0, 30.0), 30.0))
        assertFalse(m.isStopConfirmed(fix(4, 1, 0.0), 0.0))
        assertFalse(m.isStopConfirmed(fix(12, 1, 0.0), 0.0))
        assertTrue(m.isStopConfirmed(fix(16, 1, 0.0), 0.0))
    }

    @Test
    fun displayIgnoresSingleDropToZero() {
        val m = MotionTracker()
        m.displaySpeed(40.0)
        m.displaySpeed(39.0)
        assertEquals(39.0, m.displaySpeed(0.0), 0.01)
        assertEquals(39.0, m.displaySpeed(41.0), 0.01)
    }

    @Test
    fun displayReachesZeroWhenCarStops() {
        val m = MotionTracker()
        m.displaySpeed(20.0)
        m.displaySpeed(0.0)
        assertEquals(0.0, m.displaySpeed(0.0), 0.01)
    }
}
