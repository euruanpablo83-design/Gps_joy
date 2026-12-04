package com.nova.gpsjoystick

import android.app.*
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import android.view.Gravity
import android.view.WindowManager
import android.widget.TextView
import kotlin.math.*

class JoystickService : Service() {
    companion object {
        const val ACTION_START = "com.nova.gpsjoystick.START"
        private const val CHANNEL = "gps_joystick"
        private const val NOTIFICATION_ID = 41
    }
    private lateinit var wm: WindowManager
    private var overlay: JoystickView? = null
    private var baseLat = 0.0
    private var baseLon = 0.0
    private var speedKmh = 10.0
    private var vx = 0f
    private var vy = 0f
    private var lastTick = 0L
    private var mockReady = false

    override fun onCreate() {
        super.onCreate()
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        createChannel()
        startForeground(NOTIFICATION_ID, notification())
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_START) {
            baseLat = intent.getDoubleExtra("lat", 0.0)
            baseLon = intent.getDoubleExtra("lon", 0.0)
            speedKmh = intent.getDoubleExtra("speed", 10.0)
            showOverlay()
            prepareMockProvider()
            lastTick = SystemClock.elapsedRealtime()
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
            Notification.Builder(this, CHANNEL).setContentTitle("GPS Joystick ativo").setContentText("Controle flutuante em execução").setSmallIcon(android.R.drawable.ic_menu_mylocation).setContentIntent(pi).build()
        else @Suppress("DEPRECATION") Notification.Builder(this).setContentTitle("GPS Joystick ativo").setSmallIcon(android.R.drawable.ic_menu_mylocation).build()
    }

    private fun showOverlay() {
        if (overlay != null) return
        val v = JoystickView(this) { x, y -> vx = x; vy = y }
        overlay = v
        val type = if (Build.VERSION.SDK_INT >= 26) WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY else WindowManager.LayoutParams.TYPE_PHONE
        val p = WindowManager.LayoutParams(190, 190, type, WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN, PixelFormat.TRANSLUCENT)
        p.gravity = Gravity.RIGHT or Gravity.CENTER_VERTICAL
        p.x = 24
        wm.addView(v, p)
        v.setOnLongClickListener { stopSelf(); true }
    }

    private fun prepareMockProvider() {
        try {
            val lm = getSystemService(Context.LOCATION_SERVICE) as LocationManager
            if (!mockReady) {
                try { lm.addTestProvider(LocationManager.GPS_PROVIDER, false, false, false, false, true, true, true, 0, 5) } catch (_: IllegalArgumentException) {}
                lm.setTestProviderEnabled(LocationManager.GPS_PROVIDER, true)
                mockReady = true
            }
            sendLocation(lm)
        } catch (_: SecurityException) {
            // Android only accepts test locations when this app is selected as the mock-location app.
        } catch (_: Exception) {}
    }

    private fun sendLocation(lm: LocationManager) {
        val now = SystemClock.elapsedRealtime()
        val dt = ((now - lastTick).coerceAtMost(1000L)) / 1000.0
        lastTick = now
        val distance = (speedKmh / 3.6) * dt * hypot(vx.toDouble(), vy.toDouble())
        val bearing = Math.toRadians((atan2(vx.toDouble(), -vy.toDouble()) * 180.0 / PI + 360.0) % 360.0)
        val north = distance * cos(bearing)
        val east = distance * sin(bearing)
        baseLat += Math.toDegrees(north / 6378137.0)
        baseLon += Math.toDegrees(east / (6378137.0 * cos(Math.toRadians(baseLat)).coerceAtLeast(0.000001)))
        val l = Location(LocationManager.GPS_PROVIDER).apply {
            latitude = baseLat; longitude = baseLon; accuracy = 3f
            time = System.currentTimeMillis()
            elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos()
            speed = (speedKmh / 3.6 * hypot(vx, vy)).toFloat()
            bearing = Math.toDegrees(bearing).toFloat()
        }
        try { lm.setTestProviderLocation(LocationManager.GPS_PROVIDER, l) } catch (_: Exception) {}
    }

    override fun onDestroy() {
        overlay?.let { try { wm.removeView(it) } catch (_: Exception) {} }
        overlay = null
        try {
            val lm = getSystemService(Context.LOCATION_SERVICE) as LocationManager
            lm.setTestProviderEnabled(LocationManager.GPS_PROVIDER, false)
            lm.removeTestProvider(LocationManager.GPS_PROVIDER)
        } catch (_: Exception) {}
        super.onDestroy()
    }
    override fun onBind(intent: Intent?): IBinder? = null
}
