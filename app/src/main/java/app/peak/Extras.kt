package app.peak

import android.content.*
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import android.location.Location
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.*
import org.maplibre.android.maps.MapView
import org.maplibre.android.offline.*
import java.io.File
import java.text.DateFormat
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.lazy.*
import androidx.compose.ui.viewinterop.AndroidView
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression.get
import org.maplibre.android.style.expressions.Expression.toColor
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.PropertyFactory.*
import org.maplibre.android.style.sources.GeoJsonSource
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import org.json.JSONObject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

private val DE = mapOf("Records and compare" to "Bestwerte und Vergleich", "friend" to "Freund", "Resume the interrupted recording?" to "Unterbrochene Aufnahme fortsetzen?",
  "Resume" to "Fortsetzen", "Finish" to "Beenden", "Battery low, GPS every 5 s" to "Akku schwach, GPS alle 5 s", "Records" to "Bestwerte",
  "Compare (up to 5)" to "Vergleichen (bis zu 5)", "longest" to "längste", "top speed" to "Höchsttempo", "vertical" to "Höhenmeter", "Sun" to "Sonne", "Pistes" to "Pisten", "Error" to "Fehler", "Share" to "Teilen", "Import trip" to "Tour importieren", "Return to tracking" to "Zurück zum Tracking", "Trip imported" to "Tour importiert", "Not a Peak trip" to "Keine Peak-Tour",
  "Walk" to "Gehen",
  "Run" to "Laufen",
  "Bike" to "Rad",
  "Car" to "Auto",
  "Ski" to "Ski",
  "Snowboard" to "Snowboard",
  "Train" to "Zug",
  "Plane" to "Flugzeug",
  "Other" to "Sonstiges",
  "Live" to "Live",
  "Record" to "Aufnahme",
  "Settings" to "Einstellungen",
  "Speed unit" to "Einheit",
  "Theme" to "Design",
  "System" to "System",
  "Light" to "Hell",
  "Dark" to "Dunkel",
  "Auto-pause" to "Auto-Pause",
  "Paused" to "Pausiert",
  "Runs" to "Abfahrten",
  "Speed" to "Tempo",
  "Height" to "Höhe",
  "moving" to "in Bewegung",
  "Back" to "Zurück",
  "Delete" to "Löschen",
  "Allow" to "Erlauben",
  "Allowed" to "Erlaubt",
  "Precise location" to "Genauer Standort",
  "Notifications" to "Benachrichtigungen",
  "Location all the time (optional)" to "Standort immer (optional)",
  "Unrestricted battery use" to "Akku ohne Einschränkung",
  "Battery tips for your phone brand" to "Akku-Tipps für dein Handy",
  "Your data stays on this phone. Map tiles load from OpenFreeMap. Map: OpenMapTiles, data from OpenStreetMap (ODbL). MapLibre Native (BSD)." to "Deine Daten bleiben auf dem Handy. Karte: OpenFreeMap, OpenMapTiles, Daten von OpenStreetMap (ODbL). MapLibre Native (BSD).",
  "Waiting for GPS. Go outside or sit by a window." to "Warte auf GPS. Geh nach draußen oder ans Fenster.",
  "Height above sea level" to "Höhe über dem Meer",
  "GPS height, not corrected to sea level" to "GPS-Höhe, nicht korrigiert",
  "Max %.0f %s   Distance %.2f km" to "Max %.0f %s   Strecke %.2f km",
  "Vertical %+.1f m/s   Heading %.0f°" to "Vertikal %+.1f m/s   Kurs %.0f°",
  "%.5f, %.5f   accuracy %.0f m" to "%.5f, %.5f   Genauigkeit %.0f m",
  "Slow blue to fast red. OpenFreeMap © OpenMapTiles Data from OpenStreetMap" to "Blau langsam, rot schnell. OpenFreeMap © OpenMapTiles Daten von OpenStreetMap",
  "Max %.0f %s, height %.0f to %.0f m, %d min" to "Max %.0f %s, Höhe %.0f bis %.0f m, %d min",
  "Hold to stop" to "Zum Beenden halten",
  "Start recording" to "Aufnahme starten",
  "Recording" to "Aufnahme läuft",
  "Zoom in first" to "Erst hineinzoomen",
  "Save area offline" to "Gebiet offline speichern",
  "Saved" to "Gespeichert",
  "Area too large" to "Gebiet zu groß")
fun tr(s: String) = if (Locale.getDefault().language == "de") DE[s] ?: s else s

data class Profile(val pause: Float, val limit: Float, val baro: Boolean = true)
fun profile(a: String) = when (a) {
  "Walk" -> Profile(0.4f, 5f)
  "Run" -> Profile(0.7f, 13f)
  "Bike" -> Profile(1f, 35f)
  "Car" -> Profile(1.5f, 100f)
  "Ski", "Snowboard" -> Profile(0.8f, 55f)
  "Train" -> Profile(1.5f, 130f)
  "Plane" -> Profile(3f, 350f, false)
  else -> Profile(0.5f, 350f)
}

@Composable
fun Chart(label: String, v: List<Double>, color: Color) {
  Text(label + ": %.0f - %.0f".format(v.min(), v.max()), fontSize = 12.sp)
  Canvas(Modifier.fillMaxWidth().height(70.dp)) {
    val lo = v.min(); val span = maxOf(v.max() - lo, 1.0); val path = Path()
    for (i in v.indices step maxOf(1, v.size / 600)) {
      val x = size.width * i / (v.size - 1); val y = (size.height * (1 - (v[i] - lo) / span)).toFloat()
      if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    drawPath(path, color, style = Stroke(3f))
  }
}

@Composable
fun Detail(a: MainActivity, f: File, unit: Int, p: List<List<Double>>, close: () -> Unit) {
  var out by remember { mutableStateOf("") }
  val save = rememberLauncherForActivityResult(CreateDocument("application/octet-stream")) { uri ->
    if (uri != null) a.contentResolver.openOutputStream(uri)?.use { it.write(out.toByteArray()) }
  }
  val base = f.name.removeSuffix(".csv")
  Row(Modifier.horizontalScroll(rememberScrollState())) {
    TextButton(close) { Text(tr("Back")) }
    TextButton({ share(a, f) }) { Text(tr("Share")) }
    TextButton({ out = gpx(p); save.launch("$base.gpx") }) { Text("GPX") }
    TextButton({ out = tcx(p); save.launch("$base.tcx") }) { Text("TCX") }
    TextButton({ out = "time_ms,lat,lon,speed_mps,height_m\n" + f.readText(); save.launch("$base.csv") }) { Text("CSV") }
    TextButton({ f.delete(); close() }) { Text(tr("Delete")) }
  }
  if (p.size < 2) return
  val res = FloatArray(1); var dist = 0.0; var moving = 0.0; val runs = Runs()
  p.zipWithNext().forEach { (x, y) ->
    if (y[3] > 0 && y[0] - x[0] < 10000) {
      Location.distanceBetween(x[1], x[2], y[1], y[2], res); dist += res[0]; moving += y[0] - x[0]
    }
  }
  Text("%.2f km, %d min ".format(dist / 1000, (moving / 60000).toInt()) + tr("moving"))
  var pos by remember(f) { mutableFloatStateOf(0f) }
  Slider(pos, { pos = it; scrub = p[(it * (p.size - 1)).toInt()] })
  scrub?.let { Text("%.0f %s, %.0f m".format(it[3] * units[unit].second, units[unit].first, it[4])) }
  DisposableEffect(f) { onDispose { scrub = null } }
  if (isSki(f.name)) findRuns(p).forEachIndexed { i, run ->
    Text("${i + 1}. %.2f km, %.0f m, max %.0f %s".format(run.length / 1000, run.drop, run.max * units[unit].second, units[unit].first))
  }
  Chart(tr("Speed") + " (${units[unit].first})", p.map { it[3] * units[unit].second }, Color(0xFF2A9FD0))
  Chart(tr("Height") + " (m)", p.map { it[4] }, Color(0xFFE8590C))
}

@Composable
fun OfflineButton(view: MapView, modifier: Modifier) {
  val ctx = LocalContext.current
  var status by remember { mutableStateOf("") }
  Button({
    view.getMapAsync { map ->
      val z = map.cameraPosition.zoom
      if (z < 9) { status = tr("Zoom in first"); return@getMapAsync }
      val area = OfflineTilePyramidRegionDefinition("https://tiles.openfreemap.org/styles/liberty",
        map.projection.visibleRegion.latLngBounds, z, minOf(z + 3, 14.0), ctx.resources.displayMetrics.density)
      val manager = OfflineManager.getInstance(ctx)
      manager.setOfflineMapboxTileCountLimit(3000)
      manager.createOfflineRegion(area, "area".toByteArray(), object : OfflineManager.CreateOfflineRegionCallback {
        override fun onCreate(offlineRegion: OfflineRegion) {
          offlineRegion.setObserver(object : OfflineRegion.OfflineRegionObserver {
            override fun onStatusChanged(status0: OfflineRegionStatus) {
              if (status0.completedResourceSize > 50_000_000) offlineRegion.setDownloadState(OfflineRegion.STATE_INACTIVE)
              status = if (status0.isComplete) tr("Saved") else "%.1f MB".format(status0.completedResourceSize / 1e6)
            }
            override fun onError(error: OfflineRegionError) { status = error.message }
            override fun mapboxTileCountLimitExceeded(limit: Long) { status = tr("Area too large") }
          })
          offlineRegion.setDownloadState(OfflineRegion.STATE_ACTIVE)
        }
        override fun onError(error: String) { status = error }
      })
    }
  }, modifier) { Text(status.ifEmpty { tr("Save area offline") }) }
}

val ACTIVITIES = listOf("Walk", "Run", "Bike", "Car", "Ski", "Snowboard", "Train", "Plane", "Other")
var imported by mutableIntStateOf(0)

fun share(c: Context, f: File) {
  val uri = FileProvider.getUriForFile(c, "app.peak.files", f)
  val send = Intent(Intent.ACTION_SEND).setType("text/csv").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
  send.clipData = ClipData.newRawUri("", uri)
  c.startActivity(Intent.createChooser(send, null))
}

fun importTrip(c: Context, uri: Uri): Boolean = runCatching {
  val text = c.contentResolver.openInputStream(uri)!!.bufferedReader().use { it.readText() }
  val rows = text.lines().filter { line -> line.split(",").mapNotNull { it.toDoubleOrNull() }.size == 5 }
  val name = c.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
    ?.use { if (it.moveToFirst()) it.getString(0) else null } ?: ""
  val act = ACTIVITIES.firstOrNull { name.contains("_$it") } ?: "Other"
  File(c.filesDir, "${rows.first().substringBefore(",").toLong()}_${act}_friend.csv").writeText(rows.joinToString("\n", postfix = "\n"))
  imported++
}.isSuccess

fun colors(dark: Boolean, sun: Boolean): ColorScheme {
  if (sun) return lightColorScheme(primary = Color.Black, onPrimary = Color.White, secondary = Color.Black, secondaryContainer = Color.Black,
    onSecondaryContainer = Color.White, background = Color.White, surface = Color.White, onBackground = Color.Black, onSurface = Color.Black, surfaceContainer = Color.White)
  val accent = if (dark) Color(0xFF4CC9F0) else Color(0xFF00567A)
  val on = if (dark) Color(0xFF06121F) else Color.White
  val bg = if (dark) Color(0xFF0B1220) else Color.White
  val base = if (dark) darkColorScheme() else lightColorScheme()
  return base.copy(primary = accent, onPrimary = on, secondary = accent, secondaryContainer = accent,
    onSecondaryContainer = on, background = bg, surface = bg,
    surfaceContainer = if (dark) Color(0xFF17233A) else Color(0xFFEAF1F6))
}

var scrub by mutableStateOf<List<Double>?>(null)
var byHeight by mutableStateOf(false)

// Piste and lift data from OpenStreetMap (ODbL), fetched only when asked for.
suspend fun pistes(box: String): String = withContext(Dispatchers.IO) {
  val query = """[out:json][timeout:25];(way["piste:type"="downhill"]($box);way["aerialway"]($box););out geom;"""
  val c = URL("https://overpass-api.de/api/interpreter").openConnection() as HttpURLConnection
  c.doOutput = true; c.setRequestProperty("User-Agent", "Peak/0.4 (app.peak)")
  c.outputStream.use { it.write(("data=" + URLEncoder.encode(query, "UTF-8")).toByteArray()) }
  val list = JSONObject(c.inputStream.bufferedReader().readText()).getJSONArray("elements")
  val features = (0 until list.length()).mapNotNull { n ->
    val way = list.getJSONObject(n)
    val geo = way.optJSONArray("geometry") ?: return@mapNotNull null
    val tags = way.optJSONObject("tags")
    val color = if (tags?.has("aerialway") == true) "#777777" else when (tags?.optString("piste:difficulty")) {
      "novice" -> "#2e9e44"; "easy" -> "#1e6fe0"; "intermediate" -> "#d93025"; "advanced", "expert" -> "#111111"; else -> "#e8890c"
    }
    val line = (0 until geo.length()).joinToString(",") { val q = geo.getJSONObject(it); "[${q.getDouble("lon")},${q.getDouble("lat")}]" }
    """{"type":"Feature","properties":{"c":"$color"},"geometry":{"type":"LineString","coordinates":[$line]}}"""
  }
  """{"type":"FeatureCollection","features":[${features.joinToString(",")}]}"""
}

private val TRACK_COLORS = listOf("#d93025", "#1e6fe0", "#2e9e44", "#8e24aa", "#e8890c")
private fun day(f: File) = DateFormat.getDateInstance(DateFormat.SHORT).format(f.name.substringBefore("_").toLong())

@Composable
fun Compare(a: MainActivity, unit: Int, close: () -> Unit) {
  BackHandler(onBack = close)
  val (label, k) = units[unit]
  val all by produceState(emptyList<Pair<File, List<List<Double>>>>()) {
    value = withContext(Dispatchers.IO) {
      (a.filesDir.listFiles { f -> f.extension == "csv" }?.sortedDescending() ?: emptyList())
        .map { it to load(it) }.filter { it.second.size > 1 }
    }
  }
  var picked by remember { mutableStateOf(listOf<File>()) }
  val sums = remember(all) { all.associate { (f, p) -> f to summary(f.name, p) } }
  // Friends' trips never count towards your own records.
  val best = remember(sums) { sums.keys.filterNot { isFriend(it.name) }.groupBy { activityOf(it.name) } }
  val tracks = remember(all, picked) { picked.mapNotNull { f -> all.find { it.first == f }?.second } }
  Column(Modifier.fillMaxSize()) {
    TextButton(close) { Text(tr("Back")) }
    CompareMap(tracks, Modifier.fillMaxWidth().weight(1f))
    LazyColumn(Modifier.weight(1f)) {
      item { Text(tr("Records"), fontSize = 20.sp) }
      items(best.keys.toList()) { act ->
        val list = best.getValue(act)
        val far = list.maxBy { sums.getValue(it).km }
        val fast = list.maxBy { sums.getValue(it).speed }
        val high = list.maxBy { sums.getValue(it).drop }
        val drop = sums.getValue(high).drop
        Text(tr(act) + ": " + tr("longest") + " %.1f km (%s), ".format(sums.getValue(far).km, day(far)) +
          tr("top speed") + " %.0f %s (%s)".format(sums.getValue(fast).speed * k, label, day(fast)) +
          (if (drop > 0) ", " + tr("vertical") + " %.0f m (%s)".format(drop, day(high)) else ""), Modifier.padding(vertical = 4.dp))
      }
      item { Text(tr("Compare (up to 5)"), fontSize = 20.sp) }
      items(all) { (f, _) ->
        val i = picked.indexOf(f)
        Row(Modifier.fillMaxWidth().clickable { picked = if (i >= 0) picked - f else if (picked.size < 5) picked + f else picked }.padding(6.dp)) {
          Checkbox(i >= 0, null)
          val s = sums[f]
          Text("  " + title(f) + (if (i >= 0 && s != null) "\n  %.1f km, max %.0f %s".format(s.km, s.speed * k, label) else ""),
            color = if (i >= 0) Color(android.graphics.Color.parseColor(TRACK_COLORS[i])) else Color.Unspecified)
        }
      }
    }
  }
}

@Composable
fun CompareMap(tracks: List<List<List<Double>>>, modifier: Modifier) {
  val ctx = LocalContext.current
  val view = remember { MapLibre.getInstance(ctx); MapView(ctx).apply { onCreate(null) } }
  var style by remember { mutableStateOf<Style?>(null) }
  var map by remember { mutableStateOf<MapLibreMap?>(null) }
  DisposableEffect(view) {
    view.onStart(); view.onResume()
    view.getMapAsync { m ->
      map = m
      m.setStyle("https://tiles.openfreemap.org/styles/liberty") { s ->
        s.addSource(GeoJsonSource("c"))
        s.addLayer(LineLayer("c", "c").withProperties(lineWidth(4f), lineColor(toColor(get("c")))))
        style = s
      }
    }
    onDispose { view.onPause(); view.onStop(); view.onDestroy() }
  }
  LaunchedEffect(style, tracks) {
    val features = tracks.mapIndexed { n, p ->
      val every = maxOf(1, p.size / 800)
      val lines = p.filterIndexed { i, _ -> i % every == 0 }.zipWithNext().filter { (x, y) -> y[0] - x[0] < 10000.0 * every }
        .joinToString(",") { (x, y) -> "[[${x[2]},${x[1]}],[${y[2]},${y[1]}]]" }
      """{"type":"Feature","properties":{"c":"${TRACK_COLORS[n]}"},"geometry":{"type":"MultiLineString","coordinates":[$lines]}}"""
    }.joinToString(",")
    style?.getSourceAs<GeoJsonSource>("c")?.setGeoJson("""{"type":"FeatureCollection","features":[$features]}""")
    runCatching {
      val box = LatLngBounds.Builder().apply { tracks.flatten().forEach { include(LatLng(it[1], it[2])) } }.build()
      map?.moveCamera(CameraUpdateFactory.newLatLngBounds(box, 60))
    }
  }
  AndroidView({ view }, modifier)
}
