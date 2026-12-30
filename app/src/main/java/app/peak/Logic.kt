package app.peak

import java.time.Instant
import kotlin.math.*

// A run starts after 30 m of descent and ends after 15 m of climbing.
class Runs {
  var count = 0; var drop = 0.0; var down = false
  private var hi = Double.NaN; private var lo = 0.0
  fun add(a: Double) {
    if (hi.isNaN()) hi = a
    if (down) {
      if (a < lo) { drop += lo - a; lo = a } else if (a > lo + 15) { down = false; hi = a }
    } else {
      if (a > hi) { hi = a } else if (a < hi - 30) { down = true; count++; drop += hi - a; lo = a }
    }
  }
}

// A point is [time ms, lat, lon, speed m/s, height m].
data class Run(val from: Int, val to: Int, val length: Double, val drop: Double, val max: Double)

fun isSki(name: String) = "_Ski" in name || "_Snowboard" in name
fun meters(x: List<Double>, y: List<Double>) = 111195 * hypot(y[1] - x[1], (y[2] - x[2]) * cos(Math.toRadians(x[1])))

fun findRuns(p: List<List<Double>>): List<Run> {
  val out = mutableListOf<Run>(); val state = Runs(); var top = 0; var low = 0; var was = false
  fun close() {
    val part = p.subList(top, low + 1)
    out += Run(top, low, part.zipWithNext().sumOf { (x, y) -> meters(x, y) }, p[top][4] - p[low][4], part.maxOf { it[3] })
  }
  p.forEachIndexed { i, x ->
    state.add(x[4])
    if (state.down) {
      if (!was || x[4] < p[low][4]) low = i
    } else {
      if (was) { close(); top = i }
      if (x[4] > p[top][4]) top = i
    }
    was = state.down
  }
  if (was) close()
  return out
}

private fun iso(ms: Double) = Instant.ofEpochMilli(ms.toLong()).toString()

fun gpx(p: List<List<Double>>) = """<?xml version="1.0"?><gpx version="1.1" creator="Peak" xmlns="http://www.topografix.com/GPX/1/1"><trk><trkseg>""" +
  p.joinToString("") { """<trkpt lat="${it[1]}" lon="${it[2]}"><ele>${it[4]}</ele><time>${iso(it[0])}</time></trkpt>""" } +
  "</trkseg></trk></gpx>"

fun tcx(p: List<List<Double>>): String {
  if (p.isEmpty()) return ""
  val start = iso(p.first()[0])
  val head = """<?xml version="1.0"?><TrainingCenterDatabase xmlns="http://www.garmin.com/xmlschemas/TrainingCenterDatabase/v2"><Activities><Activity Sport="Other"><Id>$start</Id><Lap StartTime="$start">""" +
    "<TotalTimeSeconds>${(p.last()[0] - p.first()[0]) / 1000}</TotalTimeSeconds><DistanceMeters>${p.zipWithNext().sumOf { (x, y) -> meters(x, y) }}</DistanceMeters>" +
    "<Calories>0</Calories><Intensity>Active</Intensity><TriggerMethod>Manual</TriggerMethod><Track>"
  return head + p.joinToString("") { "<Trackpoint><Time>${iso(it[0])}</Time><Position><LatitudeDegrees>${it[1]}</LatitudeDegrees><LongitudeDegrees>${it[2]}</LongitudeDegrees></Position><AltitudeMeters>${it[4]}</AltitudeMeters></Trackpoint>" } +
    "</Track></Lap></Activity></Activities></TrainingCenterDatabase>"
}

data class Best(val km: Double, val speed: Double, val drop: Double)
fun isFriend(name: String) = "_friend" in name
fun activityOf(name: String) = name.removeSuffix(".csv").split("_").getOrElse(1) { "Other" }

// Top speed must hold for three fixes, and lifts do not count on ski trips.
fun summary(name: String, p: List<List<Double>>): Best {
  val runs = if (isSki(name)) findRuns(p) else emptyList()
  val parts = if (isSki(name)) runs.map { p.subList(it.from, it.to + 1) } else listOf(p)
  val speed = parts.maxOfOrNull { part -> part.windowed(3).maxOfOrNull { w -> w.minOf { it[3] } } ?: 0.0 } ?: 0.0
  val km = p.zipWithNext().sumOf { (x, y) -> if (y[3] > 0 && y[0] - x[0] < 10000) meters(x, y) else 0.0 } / 1000
  return Best(km, speed, runs.sumOf { it.drop })
}
