@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
package app.peak

import android.Manifest.permission.*
import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.widget.Toast
import androidx.core.content.IntentCompat
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import android.os.*
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.core.view.WindowCompat
import androidx.activity.compose.*
import androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.*
import androidx.core.content.ContextCompat
import java.io.File
import java.text.DateFormat

val units = listOf("km/h" to 3.6f, "mph" to 2.23694f, "knots" to 1.94384f)

class MainActivity : ComponentActivity() {
  var tick by mutableIntStateOf(0)
  var unfinished by mutableStateOf(false)
  val prefs by lazy { getSharedPreferences("s", 0) }
  fun has(p: String) = checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED

  override fun onCreate(b: Bundle?) {
    super.onCreate(b)
    enableEdgeToEdge()
    setContent { App(this) }
    if (b == null) incoming(intent)
  }
  override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); incoming(intent) }
  private fun incoming(i: Intent) {
    val u = when (i.action) {
      Intent.ACTION_SEND -> IntentCompat.getParcelableExtra(i, Intent.EXTRA_STREAM, Uri::class.java)
      Intent.ACTION_VIEW -> i.data
      else -> null
    } ?: return
    Toast.makeText(this, tr(if (importTrip(this, u)) "Trip imported" else "Not a Peak trip"), Toast.LENGTH_LONG).show()
  }
  override fun onStart() {
    super.onStart(); Tracker.visible = true; tick++
    if (has(ACCESS_FINE_LOCATION)) {
      Tracker.start(this)
      unfinished = prefs.contains("file") && !Tracker.recording
    }
  }
  override fun onStop() { super.onStop(); Tracker.visible = false; if (!Tracker.recording) Tracker.stop() }
  fun record() { ContextCompat.startForegroundService(this, Intent(this, TrackingService::class.java)) }
  fun finishRecording() { startService(Intent(this, TrackingService::class.java).setAction("stop")) }
}

@Composable
fun App(a: MainActivity) {
  var tab by remember { mutableIntStateOf(0) }
  var unit by remember { mutableIntStateOf(a.prefs.getInt("unit", 0)) }
  val ask = rememberLauncherForActivityResult(RequestMultiplePermissions()) {
    a.tick++; if (a.has(ACCESS_FINE_LOCATION)) Tracker.start(a)
  }
  val basics = {
    ask.launch(if (Build.VERSION.SDK_INT >= 33) arrayOf(ACCESS_FINE_LOCATION, ACCESS_COARSE_LOCATION, POST_NOTIFICATIONS)
      else arrayOf(ACCESS_FINE_LOCATION, ACCESS_COARSE_LOCATION))
  }
  LaunchedEffect(Unit) { if (!a.has(ACCESS_FINE_LOCATION)) basics() }
  var theme by remember { mutableIntStateOf(a.prefs.getInt("theme", 0)) }
  var pause by remember { mutableStateOf(a.prefs.getBoolean("autopause", true)) }
  val dark = theme == 2 || theme == 0 && isSystemInDarkTheme()
  SideEffect { WindowCompat.getInsetsController(a.window, a.window.decorView).apply {
    isAppearanceLightStatusBars = !dark; isAppearanceLightNavigationBars = !dark } }
  MaterialTheme(colors(dark, theme == 3)) {
    if (a.unfinished) AlertDialog({}, title = { Text(tr("Resume the interrupted recording?")) },
      confirmButton = { TextButton({ a.unfinished = false; a.record() }) { Text(tr("Resume")) } },
      dismissButton = { TextButton({ a.unfinished = false; a.prefs.edit().remove("file").apply() }) { Text(tr("Finish")) } })
    Scaffold(bottomBar = {
      NavigationBar {
        listOf("Live" to Icons.Default.LocationOn, "Record" to Icons.Default.PlayArrow,
          "Settings" to Icons.Default.Settings).forEachIndexed { i, (name, icon) ->
          NavigationBarItem(tab == i, { tab = i }, { Icon(icon, null) }, label = { Text(tr(name)) })
        }
      }
    }) { pad ->
      Box(Modifier.padding(pad).fillMaxSize().padding(16.dp)) {
        when (tab) {
          0 -> Live(unit)
          1 -> Record(a, unit)
          else -> Column(Modifier.verticalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
            a.tick
            Button({ unit = (unit + 1) % 3; a.prefs.edit().putInt("unit", unit).apply() }) { Text(tr("Speed unit") + ": ${units[unit].first}") }
            Button({ theme = (theme + 1) % 4; a.prefs.edit().putInt("theme", theme).apply() }) { Text(tr("Theme") + ": " + tr(listOf("System", "Light", "Dark", "Sun")[theme])) }
            Row(verticalAlignment = Alignment.CenterVertically) { Text(tr("Auto-pause"), Modifier.weight(1f))
              Switch(pause, { pause = it; a.prefs.edit().putBoolean("autopause", it).apply() }) }
            val battery = a.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(a.packageName)
            Check(tr("Precise location"), a.has(ACCESS_FINE_LOCATION), basics)
            if (Build.VERSION.SDK_INT >= 33) Check(tr("Notifications"), a.has(POST_NOTIFICATIONS), basics)
            Check(tr("Location all the time (optional)"), a.has(ACCESS_BACKGROUND_LOCATION)) { ask.launch(arrayOf(ACCESS_BACKGROUND_LOCATION)) }
            @SuppressLint("BatteryLife")
            val exempt = { a.startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${a.packageName}"))) }
            Check(tr("Unrestricted battery use"), battery, exempt)
            TextButton({ a.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://dontkillmyapp.com"))) }) { Text(tr("Battery tips for your phone brand")) }
            Text(tr("Your data stays on this phone. Map tiles load from OpenFreeMap. Map: OpenMapTiles, data from OpenStreetMap (ODbL). MapLibre Native (BSD)."))
          }
        }
      }
    }
  }
}

@Composable
fun Check(name: String, ok: Boolean, fix: () -> Unit) {
  Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
    Text(tr(name), Modifier.weight(1f))
    if (ok) Text(tr("Allowed"), color = Color(0xFF5EE08A))
    else OutlinedButton(fix) { Text(tr("Allow"), color = Color(0xFFFF7A70)) }
  }
}

@Composable
fun Live(unit: Int) {
  val f = Tracker.fix
  val (label, k) = units[unit]
  val num = TextStyle(fontFeatureSettings = "tnum")
  Column(Modifier.fillMaxSize(), Arrangement.SpaceEvenly, Alignment.CenterHorizontally) {
    Text("%.0f".format(f.speed * k), style = num, fontSize = 128.sp)
    Text(label)
    Text("%.0f m".format(f.alt), style = num, fontSize = 64.sp, color = MaterialTheme.colorScheme.primary)
    Text(if (f.time == 0L) tr("Waiting for GPS. Go outside or sit by a window.")
      else if (f.seaLevel) tr("Height above sea level") else tr("GPS height, not corrected to sea level"))
    Text(tr("Max %.0f %s   Distance %.2f km").format(f.max * k, label, f.dist / 1000), style = num)
    Text(tr("Vertical %+.1f m/s   Heading %.0f°").format(f.vert, f.heading), style = num)
    if (Tracker.interval > 1000) Text(tr("Battery low, GPS every 5 s"))
    if (f.paused) Text(tr("Paused"))
    if (f.runs > 0) Text(tr("Runs") + ": ${f.runs}, %.0f m".format(f.drop))
    Text(tr("%.5f, %.5f   accuracy %.0f m").format(f.lat, f.lon, f.acc), style = num)
  }
}

fun load(f: File) = if (!f.exists()) emptyList() else f.readLines().mapNotNull { line ->
  val v = line.split(",").mapNotNull { it.toDoubleOrNull() }
  if (v.size == 5) v else null
}

fun title(f: File) = tr(activityOf(f.name)) + (if (isFriend(f.name)) " (" + tr("friend") + ")" else "") + ", " +
  DateFormat.getDateTimeInstance().format(f.name.substringBefore("_").toLong())

@Composable
fun Record(a: MainActivity, unit: Int) {
  var compare by remember { mutableStateOf(false) }
  if (compare) { Compare(a, unit) { compare = false }; return }
  var open by remember { mutableStateOf<File?>(null) }
  var activity by remember { mutableStateOf(a.prefs.getString("activity", "Walk")!!) }
  var removed by remember { mutableIntStateOf(0) }
  val rec = Tracker.recording
  val shown = if (rec) Tracker.file else open
  val points by produceState(emptyList<List<Double>>(), shown, if (rec) Tracker.fix.time / 3000 else 0L) {
    value = withContext(Dispatchers.IO) { shown?.let { load(it) } ?: emptyList() }
  }
  Column(Modifier.fillMaxSize(), Arrangement.spacedBy(8.dp)) {
    var menu by remember { mutableStateOf(false) }
    if (!rec) Box {
      OutlinedButton({ menu = true }, Modifier.fillMaxWidth()) { Text(tr(activity) + "  \u25BE") }
      DropdownMenu(menu, { menu = false }) {
        ACTIVITIES.forEach { DropdownMenuItem({ Text(tr(it)) }, { activity = it; menu = false; a.prefs.edit().putString("activity", it).apply() }) }
      }
    }
    RouteMap(points, rec, Modifier.fillMaxWidth().weight(1f), isSki(shown?.name ?: ""))
    Text(tr("Slow blue to fast red. OpenFreeMap © OpenMapTiles Data from OpenStreetMap"), fontSize = 10.sp)
    if (points.size > 1) {
      val k = units[unit]
      Text(tr("Max %.0f %s, height %.0f to %.0f m, %d min").format((if (isSki(shown?.name ?: "")) findRuns(points).maxOfOrNull { it.max } ?: 0.0 else points.maxOf { it[3] }) * k.second, k.first,
        points.minOf { it[4] }, points.maxOf { it[4] }, ((points.last()[0] - points.first()[0]) / 60000).toInt()))
    }
    if (rec) Surface(color = Color(0xFFE8590C), shape = MaterialTheme.shapes.large,
      modifier = Modifier.fillMaxWidth().combinedClickable(onClick = {}, onLongClick = { open = Tracker.file; a.finishRecording() })) {
      Text(tr("Hold to stop"), Modifier.padding(20.dp), fontSize = 20.sp)
    } else {
      Button({ if (a.has(ACCESS_FINE_LOCATION)) a.record() }, Modifier.fillMaxWidth().height(56.dp),
        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFE8590C))) { Text(tr("Start recording")) }
      val pick = rememberLauncherForActivityResult(OpenDocument()) { u -> if (u != null && importTrip(a, u)) removed++ }
      Row {
        TextButton({ pick.launch(arrayOf("*/*")) }) { Text(tr("Import trip")) }
        TextButton({ compare = true }) { Text(tr("Records and compare")) }
      }
      val files = remember(removed, rec, imported) { a.filesDir.listFiles { f -> f.extension == "csv" }?.sortedDescending() ?: emptyList() }
      val o = open
      if (o != null) Column(Modifier.height(260.dp).verticalScroll(rememberScrollState())) { Detail(a, o, unit, points) { open = null; removed++ } }
      else LazyColumn(Modifier.height(140.dp)) {
        items(files) { f -> Text(title(f), Modifier.fillMaxWidth().clickable { open = f }.padding(12.dp)) }
      }
    }
  }
}
