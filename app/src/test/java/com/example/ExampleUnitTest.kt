package com.example

import com.example.data.model.DaySessionEntity
import org.junit.Assert.*
import org.junit.Test

class ExampleUnitTest {
  @Test
  fun addition_isCorrect() {
    assertEquals(4, 2 + 2)
  }

  @Test
  fun testOdometerDistanceCalculation() {
    val session = DaySessionEntity(
      dateString = "2026-09-08",
      formattedDate = "8 września 2026",
      startTime = System.currentTimeMillis(),
      startOdometerKm = 145200.0,
      endOdometerKm = 145320.5
    )
    assertEquals(120.5, session.odometerDistanceKm ?: 0.0, 0.001)
  }

  @Test
  fun testOdometerDistanceNullWhenMissing() {
    val session1 = DaySessionEntity(
      dateString = "2026-09-08",
      formattedDate = "8 września 2026",
      startTime = System.currentTimeMillis(),
      startOdometerKm = 145200.0,
      endOdometerKm = null
    )
    assertNull(session1.odometerDistanceKm)

    val session2 = DaySessionEntity(
      dateString = "2026-09-08",
      formattedDate = "8 września 2026",
      startTime = System.currentTimeMillis(),
      startOdometerKm = 145300.0,
      endOdometerKm = 145200.0
    )
    assertNull(session2.odometerDistanceKm)
  }
}
