package com.example

import com.example.data.location.formatReverseResult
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
}
