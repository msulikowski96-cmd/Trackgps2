package com.example

import com.example.data.drivers.DriverRatingsRepository
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Odczyt odpowiedzi serwera „Oceń Kierowcę” (format jak w worker/src/index.js). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DriverRatingsTest {

    @Test
    fun plateNormalizationMatchesServer() {
        assertEquals("WA12345", DriverRatingsRepository.normalizePlate("wa 123-45"))
        assertTrue(DriverRatingsRepository.isValidPlate("KR 1AB"))
        assertFalse(DriverRatingsRepository.isValidPlate("AB1"))
        assertFalse(DriverRatingsRepository.isValidPlate("ABCDE12345"))
    }

    @Test
    fun parsesRanking() {
        val a = JSONArray("""[{"position":1,"plate":"WA12345","votes":5,"avg":4.8},{"position":2,"plate":"KR1AB","votes":3,"avg":4}]""")
        val r = DriverRatingsRepository.parseRanking(a)
        assertEquals(2, r.size)
        assertEquals("WA12345", r[0].plate)
        assertEquals(4.0, r[1].avg, 0.0)
    }

    @Test
    fun parsesPlateWithReviewsAndEmptyPlate() {
        val p = DriverRatingsRepository.parsePlate(JSONObject("""
            {"plate":"WA12345","votes":2,"avg":3.5,"ranked":false,"reviews":[
              {"id":7,"rating":5,"comment":"Płynna jazda","created_at":1763900000000,"author":"Marek"},
              {"id":8,"rating":2,"comment":null,"created_at":1763800000000,"author":"Ania"}]}
        """))
        assertEquals(3.5, p.avg!!, 0.0)
        assertFalse(p.ranked)
        assertEquals("Płynna jazda", p.reviews[0].comment)
        assertNull(p.reviews[1].comment)
        assertEquals(1763900000000L, p.reviews[0].createdAt)

        val empty = DriverRatingsRepository.parsePlate(JSONObject("""{"plate":"WA12345","votes":0,"avg":null,"ranked":false,"reviews":[]}"""))
        assertNull(empty.avg)
        assertTrue(empty.reviews.isEmpty())
    }

    @Test
    fun parsesProfileWithAndWithoutOwnPlate() {
        val me = DriverRatingsRepository.parseProfile(JSONObject("""
            {"id":1,"email":"a@b.pl","nickname":"Marek","plate":"WA1","myRating":{"plate":"WA1","votes":4,"avg":4.25,"ranked":true},"reviewsGiven":3}
        """))
        assertEquals(4.25, me.myAvg!!, 0.0)
        assertEquals(4, me.myVotes)
        val noPlate = DriverRatingsRepository.parseProfile(JSONObject("""{"id":2,"email":"c@d.pl","nickname":"Ola","plate":null,"myRating":null,"reviewsGiven":0}"""))
        assertNull(noPlate.plate)
        assertNull(noPlate.myAvg)
    }
}
