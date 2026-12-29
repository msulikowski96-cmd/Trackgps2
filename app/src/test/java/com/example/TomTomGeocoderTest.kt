package com.example

import com.example.data.location.TomTomGeocoder
import com.example.data.location.parseMapTilerSearch
import com.example.data.location.parseNominatimSearch
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException

/** Drugie źródło adresów; zamiast TomTom odpowiedzi w jego formacie, bez łączenia z internetem. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class TomTomGeocoderTest {
    private val key = "abcdefghijklmnop1234567890ABCDEF"
    private val asked = mutableListOf<String>()

    private fun result(type: String, number: String?, town: String = "Leszno", confidence: Double = 1.0, lat: Double = 51.84, lon: Double = 16.57) =
        """{"type":"$type","matchConfidence":{"score":$confidence},"address":{${number?.let { "\"streetNumber\":\"$it\"," }.orEmpty()}
            "streetName":"Słowiańska","municipality":"$town","postalCode":"64-100"},"position":{"lat":$lat,"lon":$lon}}"""

    private fun answering(vararg results: String, code: Int = 200) {
        TomTomGeocoder.fetch = { asked += it; TomTomGeocoder.Reply(code, """{"summary":{},"results":[${results.joinToString(",")}]}""") }
    }

    private fun find(query: String, street: Pair<Double, Double>? = null, now: Long = 0L) = TomTomGeocoder.find(key, query, street, now)

    @Before fun fresh() = TomTomGeocoder.reset()

    @After fun offline() {
        TomTomGeocoder.reset()
        TomTomGeocoder.fetch = { throw IOException("offline") }
    }

    @Test fun houseNumberIsReadFromPolishAddress() {
        mapOf(
            "Słowiańska 10, 64-100 Leszno" to "10", "64-100 Leszno, ul. 3 Maja 12/4" to "12", "Kąkolewo 15A" to "15",
            "os. Jagiellońskie 5 m. 7, Leszno" to "5", "Długa 8 lok. 21, Poznań" to "8",
            "Rynek, Leszno" to null, "64-100 Leszno" to null
        ).forEach { (address, number) -> assertEquals(address, number, TomTomGeocoder.houseNumber(address)) }
        assertTrue(TomTomGeocoder.sameNumber("12", "12A"))
        assertTrue(TomTomGeocoder.sameNumber("12", "12/14"))
        assertFalse(TomTomGeocoder.sameNumber("12", "120"))
        assertFalse(TomTomGeocoder.sameNumber("12", null))
    }

    @Test fun buildingIsTakenOnlyWhenNumberAndTownMatch() {
        answering(result("Point Address", "10", town = "Rawicz"), result("Street", null), result("Point Address", "11"),
            result("Point Address", "10", confidence = 0.4), result("Point Address", "10", lat = 51.85))
        assertEquals(51.85 to 16.57, find("Słowiańska 10/2, Leszno", street = 51.84 to 16.57).position)
        assertTrue("ukośnik nie może rozciąć adresu strony", asked.single().contains("/geocode/S%C5%82owia%C5%84ska%2010%2F2%2C%20Leszno.json?key=$key"))

        answering(result("Point Address", "10", lat = 52.4))
        assertNull("za daleko od ulicy z OSM", find("Słowiańska 10, Leszno", street = 51.84 to 16.57).position)
        answering(result("Geography", null))
        assertNull("środek miasta to nie adres", find("Słowiańska 10, Leszno").position)
        answering(result("Street", null))
        assertNull("ulicę zna już OSM", find("Słowiańska 10, Leszno", street = 51.84 to 16.57).position)
        assertEquals("lepsza ulica niż nic", 51.84 to 16.57, find("Słowiańska 10, Leszno").position)
        answering(result("Point Address", "4", town = "Łódź"))
        assertEquals(51.84 to 16.57, find("piotrkowska 4 lodz").position)
    }

    @Test fun refusalStopsAskingForHalfAnHour() {
        assertFalse(TomTomGeocoder.find("", "Słowiańska 10, Leszno", null).answered)
        assertTrue(asked.isEmpty())
        answering(code = 403)
        assertFalse(find("Słowiańska 10, Leszno").answered)
        assertFalse(find("Słowiańska 11, Leszno", now = 60_000L).answered)
        assertEquals(1, asked.size)
        answering(result("Point Address", "11"))
        assertEquals(51.84 to 16.57, find("Słowiańska 11, Leszno", now = 31 * 60_000L).position)
        TomTomGeocoder.fetch = { throw IOException("brak sieci") }
        assertFalse(find("Słowiańska 12, Leszno").answered)
    }

    @Test fun osmAnswersTellWhetherBuildingWasFound() {
        val osm = parseNominatimSearch("""[{"lat":"51.84","lon":"16.57","address":{"road":"Słowiańska","house_number":"10"}}]""")!!
        assertEquals("10", osm.houseNumber)
        assertEquals(51.84 to 16.57, osm.position)
        assertNull(parseNominatimSearch("""[{"lat":"51.84","lon":"16.57","address":{"road":"Słowiańska"}}]""")!!.houseNumber)
        assertNull(parseNominatimSearch("[]"))
        assertEquals("10", parseMapTilerSearch("""{"features":[{"center":[16.57,51.84],"address":"10"}]}""")!!.houseNumber)
    }
}
