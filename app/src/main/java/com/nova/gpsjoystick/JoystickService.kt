package com.nova.gpsjoystick

import android.app.*
import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.location.Location
import android.location.LocationManager
import android.location.Criteria
import android.util.Log
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.WindowManager
import kotlin.math.*

class JoystickService : Service() {
    companion object {
        const val ACTION_START = "com.nova.gpsjoystick.START"
        private const val CHANNEL = "gps_joystick"
        private const val NOTIFICATION_ID = 41
        const val PREFS = "gps_diagnostics"
    }
    private lateinit var wm: WindowManager
    private val handler = Handler(Looper.getMainLooper())
    private var overlay: JoystickView? = null
    private var overlayParams: WindowManager.LayoutParams? = null
    private var baseLat = 0.0
    private var baseLon = 0.0
    private var speedKmh = 10.0
    private var dragStartX = 0
    private var dragStartY = 0
    private var dragStartRawX = 0f
    private var dragStartRawY = 0f
    private var vx = 0f
    private var vy = 0f
    private var lastTick = 0L
    private var updateCount = 0L
    private var mockReady = false
    private val prefs by lazy { getSharedPreferences(PREFS, Context.MODE_PRIVATE) }
    private val ticker = object : Runnable {
        override fun run() {
            if (mockReady) {
                try {
                    val lm = getSystemService(Context.LOCATION_SERVICE) as LocationManager
                    sendLocation(lm)
                } catch (e: Exception) {
                    Log.e("GPSJoystick", "Falha ao enviar localização fictícia", e)
                    prefs.edit().putString("last_error", "${e.javaClass.simpleName}: ${e.message ?: "sem detalhes"}").apply()
                    updateStatus("Falha ao atualizar GPS: ${e.javaClass.simpleName}")
                }
            }
            handler.postDelayed(this, 1000L)
        }
    }

    override fun onCreate() {
        super.onCreate()
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        createChannel()
        startForeground(NOTIFICATION_ID, notification())
        handler.post(ticker)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_START) {
            baseLat = intent.getDoubleExtra("lat", 0.0)
            baseLon = intent.getDoubleExtra("lon", 0.0)
            speedKmh = intent.getDoubleExtra("speed", 10.0)
            lastTick = SystemClock.elapsedRealtime()
            updateCount = 0L
            prefs.edit().clear().putString("status", "Iniciando provedor").apply()
            showOverlay()
            prepareMockProvider()
        }
        return START_STICKY
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            val c = NotificationChannel(CHANNEL, "GPS Joystick", NotificationManager.IMPORTANCE_LOW)
            (getSystemService(NOTIFICATION_SERVICE) as NotificationManager).createNotificationChannel(c)
        }
    }

    private fun notification(): Notification {
        val pi = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        return if (Build.VERSION.SDK_INT >= 26)
            Notification.Builder(this, CHANNEL).setContentTitle("GPS Joystick v0.4").setContentText(statusText).setSmallIcon(android.R.drawable.ic_menu_mylocation).setContentIntent(pi).build()
        else @Suppress("DEPRECATION") Notification.Builder(this).setContentTitle("GPS Joystick v0.4").setContentText(statusText).setSmallIcon(android.R.drawable.ic_menu_mylocation).build()
    }

    private var statusText = "Iniciando provedor de localização..."
    private fun updateStatus(message: String) {
        statusText = message
        prefs.edit().putString("status", message).apply()
        try { (getSystemService(NOTIFICATION_SERVICE) as NotificationManager).notify(NOTIFICATION_ID, notification()) } catch (_: Exception) {}
    }

    private fun showOverlay() {
        if (overlay != null) return
        val v = JoystickView(this) { x, y -> vx = x; vy = y }
        overlay = v
        val type = if (Build.VERSION.SDK_INT >= 26) WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY else WindowManager.LayoutParams.TYPE_PHONE
        val p = WindowManager.LayoutParams(190, 190, type, WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN, PixelFormat.TRANSLUCENT)
        p.gravity = Gravity.TOP or Gravity.START
        val metrics = resources.displayMetrics
        p.x = (metrics.widthPixels - 214).coerceAtLeast(0)
        p.y = (metrics.heightPixels - 190) / 2
        overlayParams = p
        v.onDragHandleDown = { rawX, rawY ->
            dragStartX = overlayParams?.x ?: 0
            dragStartY = overlayParams?.y ?: 0
            dragStartRawX = rawX
            dragStartRawY = rawY
        }
        v.onDragHandleMoved = { rawX, rawY ->
            val params = overlayParams
            if (params != null) {
                params.x = (dragStartX + rawX - dragStartRawX).toInt().coerceAtLeast(0)
                params.y = (dragStartY + rawY - dragStartRawY).toInt().coerceAtLeast(0)
                try { wm.updateViewLayout(v, params) } catch (e: Exception) {
                    Log.w("GPSJoystick", "Não foi possível mover o joystick", e)
                }
            }
        }
        wm.addView(v, p)
        v.setOnLongClickListener { stopSelf(); true }
    }

    private fun prepareMockProvider() {
        try {
            val lm = getSystemService(Context.LOCATION_SERVICE) as LocationManager
            if (!mockReady) {
                try {
                    lm.addTestProvider(
                        LocationManager.GPS_PROVIDER,
                        false, false, false, false,
                        true, true, true,
                        Criteria.POWER_HIGH,
                        Criteria.ACCURACY_FINE
                    )
                } catch (_: IllegalArgumentException) {
                    // O provedor já pode existir; tentamos habilitá-lo abaixo.
                }
                lm.setTestProviderEnabled(LocationManager.GPS_PROVIDER, true)
                mockReady = true
            }
            sendLocation(lm)
            updateStatus("Provedor ativo • diagnóstico disponível")
        } catch (e: SecurityException) {
            mockReady = false
            Log.e("GPSJoystick", "Sem autorização para criar provedor fictício", e)
            prefs.edit().putString("last_error", "SecurityException: ${e.message}").apply()
            updateStatus("Sem autorização. Confira o app de local fictício nas Opções do desenvolvedor.")
        } catch (e: Exception) {
            mockReady = false
            Log.e("GPSJoystick", "Não foi possível iniciar provedor fictício", e)
            prefs.edit().putString("last_error", "${e.javaClass.simpleName}: ${e.message}").apply()
            updateStatus("Erro ao iniciar GPS: ${e.javaClass.simpleName}")
        }
    }

    private fun sendLocation(lm: LocationManager) {
        val now = SystemClock.elapsedRealtime()
        val dt = ((now - lastTick).coerceAtMost(1500L)) / 1000.0
        lastTick = now
        val magnitude = hypot(vx.toDouble(), vy.toDouble()).coerceAtMost(1.0)
        val distance = (speedKmh / 3.6) * dt * magnitude
        val bearingRad = atan2(vx.toDouble(), -vy.toDouble())
        val north = distance * cos(bearingRad)
        val east = distance * sin(bearingRad)
        baseLat += Math.toDegrees(north / 6378137.0)
        baseLon += Math.toDegrees(east / (6378137.0 * cos(Math.toRadians(baseLat)).coerceAtLeast(0.000001)))
        baseLon = ((baseLon + 540.0) % 360.0) - 180.0
        if (!baseLat.isFinite() || !baseLon.isFinite() || baseLat !in -90.0..90.0) {
            throw IllegalArgumentException("Coordenadas fora do intervalo válido")
        }
        val l = Location(LocationManager.GPS_PROVIDER).apply {
            latitude = baseLat
            longitude = baseLon
            accuracy = 3f
            time = System.currentTimeMillis()
            elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos()
            speed = (speedKmh / 3.6 * magnitude).toFloat()
            bearing = Math.toDegrees(bearingRad).toFloat().let { (it + 360f) % 360f }
        }
        lm.setTestProviderLocation(LocationManager.GPS_PROVIDER, l)
        updateCount++
        val providerEnabled = try { lm.isProviderEnabled(LocationManager.GPS_PROVIDER) } catch (_: Exception) { false }
        prefs.edit()
            .putString("latitude", "%.7f".format(java.util.Locale.US, baseLat))
            .putString("longitude", "%.7f".format(java.util.Locale.US, baseLon))
            .putString("accuracy", "3 m (informada)")
            .putString("speed", "%.1f km/h".format(java.util.Locale.US, speedKmh * magnitude))
            .putString("provider", if (providerEnabled) "GPS_PROVIDER ativo" else "GPS_PROVIDER desativado")
            .putLong("updates", updateCount)
            .putLong("last_update", System.currentTimeMillis())
            .putString("last_error", "Nenhum erro registrado")
            .putString("status", "Enviando atualizações")
            .apply()
    }

    override fun onDestroy() {
        handler.removeCallbacks(ticker)
        overlay?.let { try { wm.removeView(it) } catch (_: Exception) {} }
        overlay = null
        overlayParams = null
        try {
            val lm = getSystemService(Context.LOCATION_SERVICE) as LocationManager
            lm.setTestProviderEnabled(LocationManager.GPS_PROVIDER, false)
            lm.removeTestProvider(LocationManager.GPS_PROVIDER)
        } catch (_: Exception) {}
        prefs.edit().putString("status", "Serviço parado").apply()
        mockReady = false
        super.onDestroy()
    }
    override fun onBind(intent: Intent?): IBinder? = null
}
