package app.peak

import android.graphics.Color
import android.graphics.PointF
import kotlinx.coroutines.launch
import org.maplibre.android.style.layers.CircleLayer
import androidx.compose.material3.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapLibreMap
import androidx.compose.runtime.*
import androidx.compose.foundation.layout.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression.*
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.PropertyFactory.*
import org.maplibre.android.style.sources.GeoJsonSource

@Composable
fun RouteMap(points: List<List<Double>>, live: Boolean, modifier: Modifier, ski: Boolean) {
  val scope = rememberCoroutineScope()
  var pisteLabel by remember { mutableStateOf("Pistes") }
  val ctx = LocalContext.current
  val view = remember { MapLibre.getInstance(ctx); MapView(ctx).apply { onCreate(null) } }
  var style by remember { mutableStateOf<Style?>(null) }
  var map by remember { mutableStateOf<MapLibreMap?>(null) }
  var follow by remember { mutableStateOf(true) }
  val here = Tracker.fix
  fun center() {
    val m = map ?: return
    if (here.time == 0L) return
    val at = LatLng(here.lat, here.lon)
    m.easeCamera(if (m.cameraPosition.zoom < 5) CameraUpdateFactory.newLatLngZoom(at, 15.0) else CameraUpdateFactory.newLatLng(at))
  }
  DisposableEffect(view) {
    view.onStart(); view.onResume()
    view.getMapAsync { m ->
      map = m
      m.addOnCameraMoveStartedListener { if (it == MapLibreMap.OnCameraMoveStartedListener.REASON_API_GESTURE) follow = false }
      m.setStyle("https://tiles.openfreemap.org/styles/liberty") { s ->
        s.addSource(GeoJsonSource("pistes"))
        s.addLayer(LineLayer("pistes", "pistes").withProperties(lineWidth(3f), lineColor(toColor(get("c")))))
        s.addSource(GeoJsonSource("route"))
        s.addLayer(LineLayer("line", "route").withProperties(lineWidth(5f), lineCap("round"),
          lineColor(interpolate(linear(), get("s"), stop(-1, color(Color.GRAY)), stop(-0.1, color(Color.GRAY)), stop(0, color(Color.BLUE)),
            stop(8, color(Color.GREEN)), stop(20, color(Color.YELLOW)), stop(40, color(Color.RED))))))
        s.addSource(GeoJsonSource("gap"))
        s.addLayer(LineLayer("gap", "gap").withProperties(lineWidth(3f), lineColor(Color.GRAY), lineDasharray(arrayOf(2f, 2f))))
        s.addSource(GeoJsonSource("dot"))
        s.addLayer(CircleLayer("dot", "dot").withProperties(circleRadius(8f), circleColor(Color.WHITE), circleStrokeWidth(3f), circleStrokeColor(Color.BLACK)))
        style = s
      }
    }
    onDispose { view.onPause(); view.onStop(); view.onDestroy() }
  }
  val heightMode = byHeight
  LaunchedEffect(style, points, ski, heightMode) {
    val s = style ?: return@LaunchedEffect
    val json = withContext(Dispatchers.Default) {
      val every = maxOf(1, points.size / 800)
      val run = BooleanArray(points.size)
      if (ski) findRuns(points).forEach { for (i in it.from..it.to) run[i] = true }
      val lo = points.minOfOrNull { it[4] } ?: 0.0
      val span = maxOf((points.maxOfOrNull { it[4] } ?: 1.0) - lo, 1.0)
      val lines = points.indices.filter { it % every == 0 || it == points.lastIndex }.zipWithNext()
        .filter { (i, j) -> (i until j).none { points[it + 1][0] - points[it][0] >= 10000 } }.joinToString(",") { (i, j) ->
          val x = points[i]; val y = points[j]
          val v = if (ski && !run[j]) -1.0 else if (heightMode) (y[4] - lo) / span * 40 else y[3]
          """{"type":"Feature","properties":{"s":$v},"geometry":{"type":"LineString","coordinates":[[${x[2]},${x[1]}],[${y[2]},${y[1]}]]}}"""
        }
      """{"type":"FeatureCollection","features":[$lines]}"""
    }
    s.getSourceAs<GeoJsonSource>("route")?.setGeoJson(json)
    val gaps = points.zipWithNext().filter { (x, y) -> y[0] - x[0] >= 10000 }
      .joinToString(",") { (x, y) -> "[[${x[2]},${x[1]}],[${y[2]},${y[1]}]]" }
    s.getSourceAs<GeoJsonSource>("gap")?.setGeoJson("""{"type":"Feature","properties":{},"geometry":{"type":"MultiLineString","coordinates":[$gaps]}}""")
  }
  val dot = scrub
  LaunchedEffect(style, dot) {
    val coords = dot?.let { """{"type":"Feature","properties":{},"geometry":{"type":"Point","coordinates":[${it[2]},${it[1]}]}}""" } ?: ""
    style?.getSourceAs<GeoJsonSource>("dot")?.setGeoJson("""{"type":"FeatureCollection","features":[$coords]}""")
  }
  LaunchedEffect(map, points.firstOrNull()) {
    if (!live && points.size > 1) runCatching {
      follow = false
      val box = LatLngBounds.Builder().apply { points.forEach { include(LatLng(it[1], it[2])) } }.build()
      map?.moveCamera(CameraUpdateFactory.newLatLngBounds(box, 80))
    }
  }
  LaunchedEffect(live) { if (live) follow = true }
  LaunchedEffect(map, here.time, follow) { if (follow) center() }
  Box(modifier) {
    AndroidView({ view }, Modifier.fillMaxSize())
    Column(Modifier.align(Alignment.TopStart).padding(8.dp)) {
      Button({
        val mp = map ?: return@Button
        if (mp.cameraPosition.zoom < 11) { pisteLabel = "Zoom in first"; return@Button }
        val sw = mp.projection.fromScreenLocation(PointF(0f, view.height.toFloat()))
        val ne = mp.projection.fromScreenLocation(PointF(view.width.toFloat(), 0f))
        pisteLabel = "..."
        scope.launch {
          runCatching { pistes("${sw.latitude},${sw.longitude},${ne.latitude},${ne.longitude}") }
            .onSuccess { style?.getSourceAs<GeoJsonSource>("pistes")?.setGeoJson(it); pisteLabel = "Pistes" }
            .onFailure { pisteLabel = "Error" }
        }
      }) { Text(tr(pisteLabel)) }
      Button({ byHeight = !byHeight }) { Text(tr(if (byHeight) "Height" else "Speed")) }
    }
    OfflineButton(view, Modifier.align(Alignment.TopEnd).padding(8.dp))
    if (!follow && here.time > 0) Button({ follow = true; center() }, Modifier.align(Alignment.BottomCenter).padding(8.dp)) {
      Text(tr("Return to tracking"))
    }
  }
}
