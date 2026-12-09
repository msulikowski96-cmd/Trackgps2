package com.example

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.example.data.parking.ParkedCar
import com.example.data.parking.ParkingStore
import com.example.data.stats.FuelCosts
import com.example.data.stats.FuelSettings
import com.example.data.stats.PeriodRange
import com.example.data.stats.PeriodStats
import com.example.service.CarAutoStart
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DriverFeaturesTest {

    private val app: Application = ApplicationProvider.getApplicationContext()

    private fun stats(total: Double, car: Double?) = PeriodStats(
        range = PeriodRange(LocalDate.of(2026, 12, 7), LocalDate.of(2026, 12, 13), "Ten tydzień"),
        totalKm = total, previousKm = 0.0, activeDays = 1, movingMillis = 0, tripCount = 0, days = emptyList(),
        kmByMode = listOfNotNull(car?.let { "CAR" to it }, "WALK" to 3.0), topPlaces = emptyList()
    )

    @Test
    fun fuelCostFromCarKilometers() {
        val s = FuelSettings(7.0, 6.5)
        val c = FuelCosts.cost(FuelCosts.carKm(stats(250.0, 200.0)), s)
        assertEquals(200.0, c.km, 0.0)
        assertEquals(14.0, c.liters, 0.001)
        assertEquals(91.0, c.cost, 0.001)
        assertEquals(0.455, c.costPerKm, 0.001)
        // Bez rozpoznanych przejazdów autem – cały dystans
        assertEquals(250.0, FuelCosts.carKm(stats(250.0, null)), 0.0)
    }

    @Test
    fun fuelSettingsParseValidateAndPersist() {
        assertEquals(6.49, FuelCosts.parse(" 6,49 ")!!, 0.0)
        assertNull(FuelCosts.parse("abc"))
        assertFalse(FuelSettings(0.0, 6.5).isValid)
        assertFalse(FuelSettings(7.0, 100.0).isValid)
        FuelCosts.save(app, FuelSettings(5.5, 6.29))
        assertEquals(5.5, FuelCosts.load(app)!!.litersPer100Km, 0.001)
        FuelCosts.save(app, null)
        assertNull(FuelCosts.load(app))
    }

    @Test
    fun parkingRoundTripAndClear() {
        val car = ParkedCar(52.2297, 21.0122, 1_765_000_000_000, "ul. Marszałkowska 12, Warszawa", automatic = true)
        ParkingStore.save(app, car)
        assertEquals(car, ParkingStore.load(app))
        assertEquals(car, ParkingStore.parked.value)
        ParkingStore.clear(app)
        assertNull(ParkingStore.load(app))
        assertNull(ParkingStore.parked.value)
    }

    @Test
    fun disconnectFromOtherDeviceDoesNotTouchParking() = runBlocking {
        ParkingStore.clear(app)
        CarAutoStart.setSelectedDevices(app, mapOf("AA:BB:CC:DD:EE:01" to "Toyota"))
        CarAutoStart.onDeviceDisconnected(app, "AA:BB:CC:DD:EE:99")
        assertNull(ParkingStore.load(app))
        // Wybrane auto, ale brak zgody na lokalizację: bez zapisu i bez błędu
        CarAutoStart.onDeviceDisconnected(app, "AA:BB:CC:DD:EE:01")
        assertNull(ParkingStore.load(app))
        assertTrue(true)
    }
}
