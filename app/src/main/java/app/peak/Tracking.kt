package app.peak

import android.annotation.SuppressLint
import android.app.*
import android.content.*
import android.content.pm.ServiceInfo
import android.hardware.*
import android.location.*
import androidx.core.location.LocationCompat
import androidx.core.location.altitude.AltitudeConverterCompat
import android.os.*
import androidx.compose.runtime.*
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.location.LocationListenerCompat
import java.io.File

data class Fix(val speed: Float = 0f, val alt: Double = 0.0, val vert: Double = 0.0, val max: Float = 0f,
  val dist: Float = 0f, val acc: Float = 0f, val lat: Double = 0.0, val lon: Double = 0.0,
  val heading: Float = 0f, val time: Long = 0, val seaLevel: Boolean = false,
  val paused: Boolean = false, val moving: Long = 0, val runs: Int = 0, val drop: Double = 0.0)

object Tracker : LocationListenerCompat, SensorEventListener {
  var fix by mutableStateOf(Fix())
  var recording by mutableStateOf(false)
  var file: File? = null
  var visible = false
  var onFix: (() -> Unit)? = null
  private var app: Context? = null
  private var thread: HandlerThread? = null
  private var baro: Double? = null
  private var offset: Double? = null
  private var last: Location? = null
  private val speeds = ArrayDeque<Float>()

  private var ski = Runs()
  var interval by mutableLongStateOf(1000L)
  @SuppressLint("MissingPermission")
  fun slow() {
    val lm = app?.getSystemService(LocationManager::class.java) ?: return
    val looper = thread?.looper ?: return
    if (interval > 1000L) return
    interval = 5000L; lm.removeUpdates(this)
    lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, interval, 0f, this, looper)
  }
  fun reset() { ski = Runs(); fix = Fix(); last = null; offset = null; speeds.clear() }

  @SuppressLint("MissingPermission")
  fun start(c: Context) {
    if (thread != null) return
    app = c.applicationContext
    val t = HandlerThread("gps").apply { start() }
    thread = t
    c.getSystemService(LocationManager::class.java)
      .requestLocationUpdates(LocationManager.GPS_PROVIDER, interval, 0f, this, t.looper)
    val sm = c.getSystemService(SensorManager::class.java)
    sm.getDefaultSensor(Sensor.TYPE_PRESSURE)?.let { sm.registerListener(this, it, SensorManager.SENSOR_DELAY_NORMAL) }
  }

  fun stop() {
    val c = app ?: return
    c.getSystemService(LocationManager::class.java).removeUpdates(this)
    c.getSystemService(SensorManager::class.java).unregisterListener(this)
    interval = 1000L; thread?.quitSafely(); thread = null; baro = null; offset = null; last = null
  }

  override fun onSensorChanged(e: SensorEvent) {
    baro = SensorManager.getAltitude(SensorManager.PRESSURE_STANDARD_ATMOSPHERE, e.values[0]).toDouble()
  }
  override fun onAccuracyChanged(s: Sensor?, a: Int) {}

  override fun onLocationChanged(location: Location) {
    val c = app ?: return
    if (location.accuracy > 50) return
    var gps = location.altitude
    var sea = false
    runCatching {
      AltitudeConverterCompat.addMslAltitudeToLocation(c, location)
      gps = LocationCompat.getMslAltitudeMeters(location); sea = true
    }
    val prefs = c.getSharedPreferences("s", 0)
    val act = prefs.getString("activity", "Walk")!!
    val prof = profile(act)
    val b = baro
    var alt = gps
    if (b != null && prof.baro) {
      val o = offset?.let { it + 0.02 * (gps - b - it) } ?: (gps - b)
      offset = o; alt = b + o
    }
    val raw = if (location.hasSpeed() && location.speed <= prof.limit) location.speed else 0f
    val paused = prefs.getBoolean("autopause", true) && raw < prof.pause
    val speed = if (paused || raw < 0.3f) 0f else raw
    val skiing = act == "Ski" || act == "Snowboard"
    if (skiing) ski.add(alt)
    speeds.addLast(speed); if (speeds.size > 3) speeds.removeFirst()
    val prev = last
    val dt = prev?.let { (location.time - it.time) / 1000.0 } ?: 0.0
    val step = if (prev != null && speed > 0 && dt < 10) prev.distanceTo(location) else 0f
    fix = Fix(speed, alt, if (dt > 0 && dt < 10) (alt - fix.alt) / dt else 0.0,
      if (speeds.size == 3 && (!skiing || ski.down)) maxOf(fix.max, speeds.min()) else fix.max,
      fix.dist + step, location.accuracy, location.latitude, location.longitude,
      location.bearing, location.time, sea, paused,
      fix.moving + if (speed > 0 && dt < 10) (dt * 1000).toLong() else 0, ski.count, ski.drop)
    last = location
    file?.appendText("${location.time},${location.latitude},${location.longitude},$speed,$alt\n")
    onFix?.invoke()
  }
}

class TrackingService : Service() {
  private var lock: PowerManager.WakeLock? = null
  override fun onBind(i: Intent?): IBinder? = null

  private fun note(): Notification {
    val stop = PendingIntent.getService(this, 0, Intent(this, javaClass).setAction("stop"), PendingIntent.FLAG_IMMUTABLE)
    return NotificationCompat.Builder(this, "t").setSmallIcon(android.R.drawable.ic_menu_mylocation)
      .setContentTitle(tr(if (Tracker.interval > 1000) "Battery low, GPS every 5 s" else "Recording"))
      .setContentText("%.0f km/h, %.0f m".format(Tracker.fix.speed * 3.6f, Tracker.fix.alt))
      .setOngoing(true).setOnlyAlertOnce(true).addAction(0, "Stop", stop).build()
  }

  @SuppressLint("WakelockTimeout", "MissingPermission")
  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    val p = getSharedPreferences("s", 0)
    if (intent?.action == "stop") {
      p.edit().remove("file").apply(); Tracker.file = null; Tracker.recording = false
      stopSelf(); return START_NOT_STICKY
    }
    val nm = getSystemService(NotificationManager::class.java)
    nm.createNotificationChannel(NotificationChannel("t", "Tracking", NotificationManager.IMPORTANCE_LOW))
    try { ServiceCompat.startForeground(this, 1, note(), ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION) }
    catch (e: Exception) { stopSelf(); return START_NOT_STICKY }
    val name = p.getString("file", null)
      ?: "${System.currentTimeMillis()}_${p.getString("activity", "Walk")}.csv".also {
        Tracker.reset(); p.edit().putString("file", it).apply() }
    Tracker.file = File(filesDir, name); Tracker.recording = true
    if (lock == null) lock = getSystemService(PowerManager::class.java)
      .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "peak:rec").apply { acquire() }
    Tracker.onFix = { val bm = getSystemService(BatteryManager::class.java)
      if (!bm.isCharging && bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) < 15) Tracker.slow()
      nm.notify(1, note()); PeakWidget.push(this) }
    Tracker.start(this)
    return START_STICKY
  }

  override fun onDestroy() {
    lock?.release(); Tracker.onFix = null
    Tracker.stop(); if (Tracker.visible) Tracker.start(this)
  }
}
