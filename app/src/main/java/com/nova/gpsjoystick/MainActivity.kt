package com.nova.gpsjoystick

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.widget.*

class MainActivity : Activity() {
    private lateinit var lat: EditText
    private lateinit var lon: EditText
    private lateinit var speed: SeekBar
    private lateinit var speedLabel: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 28, 24, 24)
            gravity = Gravity.CENTER_HORIZONTAL
        }
        root.addView(TextView(this).apply { text = "GPS JOYSTICK  •  v0.1"; textSize = 23f; gravity = Gravity.CENTER; setPadding(0,0,0,18) })
        root.addView(TextView(this).apply { text = "Coordenadas iniciais (latitude e longitude)" })
        lat = field("Latitude")
        lon = field("Longitude")
        root.addView(lat); root.addView(lon)
        speedLabel = TextView(this).apply { text = "Velocidade: 10 km/h"; textSize = 16f; setPadding(0,18,0,4) }
        root.addView(speedLabel)
        speed = SeekBar(this).apply { max = 50; progress = 10 }
        speed.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, p: Int, user: Boolean) { speedLabel.text = "Velocidade: ${p.coerceAtLeast(1)} km/h" }
            override fun onStartTrackingTouch(s: SeekBar?) {}
            override fun onStopTrackingTouch(s: SeekBar?) {}
        })
        root.addView(speed)
        val start = Button(this).apply { text = "ATIVAR JOYSTICK FLUTUANTE" }
        root.addView(start)
        start.setOnClickListener {
            val a = lat.text.toString().toDoubleOrNull()
            val b = lon.text.toString().toDoubleOrNull()
            if (a == null || b == null || a !in -90.0..90.0 || b !in -180.0..180.0) {
                Toast.makeText(this, "Informe latitude e longitude válidas.", Toast.LENGTH_LONG).show()
                return@setOnClickListener
            }
            if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION), 22)
                Toast.makeText(this, "Permita o acesso à localização e toque em ativar novamente.", Toast.LENGTH_LONG).show()
                return@setOnClickListener
            }
            if (!Settings.canDrawOverlays(this)) {
                startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
                Toast.makeText(this, "Permita exibir sobre outros apps e toque em ativar novamente.", Toast.LENGTH_LONG).show()
                return@setOnClickListener
            }
            val intent = Intent(this, JoystickService::class.java).apply {
                action = JoystickService.ACTION_START
                putExtra("lat", a); putExtra("lon", b); putExtra("speed", speed.progress.coerceAtLeast(1).toDouble())
            }
            startForegroundService(intent)
            Toast.makeText(this, "Joystick ativado. Você pode abrir outro app.", Toast.LENGTH_LONG).show()
        }
        val stop = Button(this).apply { text = "PARAR JOYSTICK" }
        root.addView(stop)
        stop.setOnClickListener { stopService(Intent(this, JoystickService::class.java)) }
        val dev = Button(this).apply { text = "ABRIR OPÇÕES DE DESENVOLVEDOR" }
        root.addView(dev)
        dev.setOnClickListener { startActivity(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)) }
        root.addView(TextView(this).apply {
            text = "Antes de usar: nas Opções do desenvolvedor, selecione GPS Joystick em “Selecionar app de local fictício”. Conceda também a permissão de sobreposição. O Android exige essas configurações para o funcionamento. Aplicativos podem detectar e bloquear localizações simuladas."
            textSize = 13f; setPadding(0,22,0,0)
        })
        setContentView(ScrollView(this).apply { addView(root) })
    }

    private fun field(which: String) = EditText(this).apply {
        hint = if (which == "Latitude") "Latitude (ex.: -10.000000)" else "Longitude (ex.: -59.000000)"
        setSingleLine(true)
        inputType = 8194
        setText(if (which == "Latitude") "-10.000000" else "-59.000000")
    }
}