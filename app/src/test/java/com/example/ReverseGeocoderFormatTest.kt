package com.example

import com.example.data.location.formatMapTilerFeature
import com.example.data.location.formatReverseResult
import com.example.data.location.parseMapTilerSearch
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ReverseGeocoderFormatTest {

  @Test
  fun `name, street with number and city`() {
    val json = JSONObject(
      """{"name":"Biedronka","address":{"road":"Długa","house_number":"5","city":"Kraków"}}"""
    )
    assertEquals("Biedronka, Długa 5, Kraków", formatReverseResult(json))
  }

  @Test
  fun `falls back to town or village when there is no city`() {
    val town = JSONObject("""{"address":{"road":"Polna","town":"Wieliczka"}}""")
    assertEquals("Polna, Wieliczka", formatReverseResult(town))

    val village = JSONObject("""{"address":{"village":"Zabierzów"}}""")
    assertEquals("Zabierzów", formatReverseResult(village))
  }

  @Test
  fun `name equal to road is not repeated`() {
    val json = JSONObject("""{"name":"Floriańska","address":{"road":"Floriańska","city":"Kraków"}}""")
    assertEquals("Floriańska, Kraków", formatReverseResult(json))
  }

  @Test
  fun `uses display name when address is empty`() {
    val json = JSONObject("""{"display_name":"A, B, C, D, Polska"}""")
    assertEquals("A, B, C", formatReverseResult(json))
  }

  @Test
  fun `returns null for empty response`() {
    assertNull(formatReverseResult(JSONObject("{}")))
  }

  @Test
  fun `MapTiler address with house number and city`() {
    val f = JSONObject(
      """{"place_type":["address"],"text":"Marszałkowska","address":"12",
         "place_name":"Marszałkowska 12, 00-001 Warszawa, Polska",
         "context":[{"id":"postal_code.1","text":"00-001"},{"id":"municipality.2","text":"Warszawa"},{"id":"country.3","text":"Polska"}]}"""
    )
    assertEquals("Marszałkowska 12, Warszawa", formatMapTilerFeature(f))
  }

  @Test
  fun `MapTiler POI keeps name, street and city`() {
    val f = JSONObject(
      """{"place_type":["poi"],"text":"Biedronka",
         "context":[{"id":"street.1","text":"Długa"},{"id":"place.2","text":"Kraków"}]}"""
    )
    assertEquals("Biedronka, Długa, Kraków", formatMapTilerFeature(f))
  }

  @Test
  fun `MapTiler falls back to place_name`() {
    val f = JSONObject("""{"place_type":["region"],"place_name":"A, B, C, D"}""")
    // brak "text" i kontekstu -> pierwsze trzy części pełnego adresu
    assertEquals("A, B, C", formatMapTilerFeature(f))
  }

  @Test
  fun `MapTiler search center is lon-lat`() {
    val body = """{"type":"FeatureCollection","features":[{"center":[21.0122,52.2297]}]}"""
    assertEquals(Pair(52.2297, 21.0122), parseMapTilerSearch(body)?.position)
    assertEquals(null, parseMapTilerSearch("""{"features":[]}"""))
  }
}
