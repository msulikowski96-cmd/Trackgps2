package com.example

import android.Manifest
import android.app.Application
import android.app.NotificationManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.db.AppDatabase
import com.example.data.model.DaySessionEntity
import com.example.service.CarAutoStart
import com.example.service.LocationTrackingService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CarAutoStartTest {

    private val app: Application = ApplicationProvider.getApplicationContext()
    private val car = "AA:BB:CC:DD:EE:01"
    private val headphones = "AA:BB:CC:DD:EE:02"
    private val shadowApp get() = shadowOf(app)
    private val nm get() = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    @Before fun setUp() {
        shadowApp.grantPermissions(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.POST_NOTIFICATIONS,
            Manifest.permission.BLUETOOTH_CONNECT
        )
        runBlocking(Dispatchers.IO) { AppDatabase.getDatabase(app).clearAllTables() }
        CarAutoStart.setEnabled(app, true)
        CarAutoStart.setSelectedDevices(app, mapOf(car to "Toyota"))
        shadowApp.clearStartedServices()
        nm.cancelAll()
    }

    private fun connect(address: String) = runBlocking { CarAutoStart.onDeviceConnected(app, address, null) }

    private fun insertSession(date: String, active: Boolean) = runBlocking {
        withContext(Dispatchers.IO) {
            AppDatabase.getDatabase(app).trackingDao().insertSession(
                DaySessionEntity(dateString = date, formattedDate = date, startTime = 1L, isActive = active)
            )
        }
    }

    private val today get() = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

    @Test
    fun selectedCarStartsNewDay() {
        connect(car)
        val started = shadowApp.nextStartedService
        assertNotNull(started)
        assertEquals(LocationTrackingService.ACTION_START, started.action)
    }

    @Test
    fun otherDeviceOrDisabledDoesNothing() {
        connect(headphones)
        assertNull(shadowApp.nextStartedService)
        CarAutoStart.setEnabled(app, false)
        connect(car)
        assertNull(shadowApp.nextStartedService)
        assertEquals(0, shadowOf(nm).allNotifications.size)
    }

    @Test
    fun activeDayIsResumedNotRestarted() {
        insertSession(today, active = true)
        connect(car)
        assertEquals(LocationTrackingService.ACTION_RESUME_SESSION, shadowApp.nextStartedService.action)
    }

    @Test
    fun finishedDayOnlyAsksWithNotification() {
        insertSession(today, active = false)
        connect(car)
        assertNull(shadowApp.nextStartedService)
        val n = shadowOf(nm).allNotifications.single()
        assertTrue(shadowOf(n).contentTitle.toString().contains("Toyota"))
        assertEquals("Zacznij dzień", n.actions.single().title.toString())
    }

    @Test
    fun yesterdaysDayDoesNotBlockToday() {
        insertSession("2020-01-01", active = false)
        connect(car)
        assertEquals(LocationTrackingService.ACTION_START, shadowApp.nextStartedService.action)
    }
}
