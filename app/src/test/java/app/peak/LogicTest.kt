package app.peak

import org.junit.Assert.assertEquals
import org.junit.Test

class LogicTest {
  private fun track(heights: List<Double>) = heights.mapIndexed { i, h -> listOf(i * 1000.0, 47.0 + i * 0.0001, 11.0, 10.0, h) }

  @Test fun twoRunsWithOneLift() {
    val runs = findRuns(track((0..100).map { 2000.0 - it } + (1..100).map { 1900.0 + it } + (1..100).map { 2000.0 - it }))
    assertEquals(2, runs.size)
    assertEquals(100.0, runs[0].drop, 1.0)
  }

  @Test fun singleSpeedSpikeIsIgnored() {
    val p = track(List(10) { 500.0 }).toMutableList()
    p[5] = listOf(5000.0, 47.0005, 11.0, 99.0, 500.0)
    assertEquals(10.0, summary("1_Walk.csv", p).speed, 0.01)
  }

  @Test fun flatTrackHasNoRuns() {
    assertEquals(0, findRuns(track(List(100) { 500.0 })).size)
  }
}
