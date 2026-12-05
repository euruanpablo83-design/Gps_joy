package com.nova.gpsjoystick

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.net.Uri
import android.os.Bundle
import android.os.Build
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.widget.*
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.util.concurrent.atomic.AtomicBoolean

class MainActivity : Activity() {
    private lateinit var lat: EditText
    private lateinit var lon: EditText
    private lateinit var speed: SeekBar
    private lateinit var speedLabel: TextView
    private lateinit var diagnostics: TextView
    private lateinit var providerTestStatus: TextView
    private var providerTestManager: LocationManager? = null
    private var providerTestListener: LocationListener? = null
    private var pendingLocationManager: LocationManager? = null
    private var pendingListener: LocationListener? = null
    private lateinit var remoteIp: EditText
    private lateinit var remoteStatus: TextView
    private var relayListener: LocationListener? = null
    private var relayManager: LocationManager? = null
    private var relaySocket: DatagramSocket? = null
    private var receiverSocket: DatagramSocket? = null
    private var receiverThread: Thread? = null
    private val receiverRunning = AtomicBoolean(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 28, 24, 24)
            gravity = Gravity.CENTER_HORIZONTAL
        }
        root.addView(TextView(this).apply { text = "GPS JOYSTICK  •  v0.7"; textSize = 23f; gravity = Gravity.CENTER; setPadding(0,0,0,18) })
        root.addView(TextView(this).apply { text = "Coordenadas iniciais (latitude e longitude)" })
        lat = field("Latitude")
        lon = field("Longitude")
        root.addView(lat); root.addView(lon)

        val current = Button(this).apply { text = "USAR MINHA LOCALIZAÇÃO ATUAL" }
        root.addView(current)
        current.setOnClickListener { getCurrentLocation() }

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
                Toast.makeText(this, "Informe latitude e longitude válidas ou use sua localização atual.", Toast.LENGTH_LONG).show()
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
        stop.setOnClickListener { stopService(Intent(this, JoystickService::class.java)); refreshDiagnostics() }

        root.addView(TextView(this).apply { text = "DIAGNÓSTICO DO GPS"; textSize = 18f; setPadding(0,22,0,8) })
        diagnostics = TextView(this).apply { textSize = 14f; setPadding(10,10,10,10) }
        root.addView(diagnostics)
        val refresh = Button(this).apply { text = "ATUALIZAR DIAGNÓSTICO" }
        root.addView(refresh)
        refresh.setOnClickListener { refreshDiagnostics() }

        val testProvider = Button(this).apply { text = "TESTAR RECEBIMENTO PELO ANDROID" }
        root.addView(testProvider)
        providerTestStatus = TextView(this).apply { text = "Teste ainda não executado"; textSize = 14f; setPadding(10, 8, 10, 8) }
        root.addView(providerTestStatus)
        testProvider.setOnClickListener { testAndroidProvider() }

        root.addView(TextView(this).apply { text = "GPS REMOTO — TESTE ENTRE DOIS CELULARES"; textSize = 18f; setPadding(0,22,0,8) })
        root.addView(TextView(this).apply {
            text = "No receptor, inicie a recepção. No transmissor, informe o IP do receptor e inicie o envio. Os dados recebidos aparecem apenas neste diagnóstico; não são aplicados à localização do Android."
            textSize = 13f
        })
        remoteIp = EditText(this).apply {
            hint = "IP do celular receptor (ex.: 192.168.1.10)"
            setSingleLine(true)
            inputType = 1
        }
        root.addView(remoteIp)
        val receive = Button(this).apply { text = "RECEBER GPS REMOTO (ESTE CELULAR)" }
        root.addView(receive)
        receive.setOnClickListener { startRemoteReceiver() }
        val send = Button(this).apply { text = "TRANSMITIR MINHA LOCALIZAÇÃO REAL" }
        root.addView(send)
        send.setOnClickListener { startRemoteSender() }
        val stopRelay = Button(this).apply { text = "PARAR TRANSMISSÃO / RECEPÇÃO" }
        root.addView(stopRelay)
        stopRelay.setOnClickListener { stopRemoteRelay(); remoteStatus.text = "Transmissão e recepção paradas." }
        remoteStatus = TextView(this).apply {
            text = "Aguardando conexão na porta UDP 45454."
            textSize = 14f
            setPadding(10,8,10,8)
        }
        root.addView(remoteStatus)

        val dev = Button(this).apply { text = "ABRIR OPÇÕES DE DESENVOLVEDOR" }
        root.addView(dev)
        dev.setOnClickListener { startActivity(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)) }
        root.addView(TextView(this).apply {
            text = "O teste solicita ao Android uma atualização do provedor GPS e informa se a localização recebida está marcada como simulada. Outros aplicativos podem aplicar verificações próprias."
            textSize = 13f; setPadding(0,22,0,0)
        })
        setContentView(ScrollView(this).apply { addView(root) })
        refreshDiagnostics()
    }

    override fun onResume() {
        super.onResume()
        if (::diagnostics.isInitialized) refreshDiagnostics()
    }

    private fun testAndroidProvider() {
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED &&
            checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION), 24)
            providerTestStatus.text = "Permita o acesso à localização e execute o teste novamente."
            return
        }
        val lm = getSystemService(LOCATION_SERVICE) as LocationManager
        try {
            providerTestListener?.let { old -> try { providerTestManager?.removeUpdates(old) } catch (_: Exception) {} }
            val listener = object : LocationListener {
                override fun onLocationChanged(location: Location) {
                    val simulated: Any = if (Build.VERSION.SDK_INT >= 31) location.isMock else "não disponível nesta versão do Android"
                    providerTestStatus.text = "Android recebeu uma localização GPS.\n" +
                        "Latitude: %.7f\n".format(java.util.Locale.US, location.latitude) +
                        "Longitude: %.7f\n".format(java.util.Locale.US, location.longitude) +
                        "Precisão recebida: %.1f m\n".format(java.util.Locale.US, location.accuracy) +
                        "Marcada como simulada: $simulated\n" +
                        "Horário: " + java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.getDefault()).format(java.util.Date(location.time))
                    try { lm.removeUpdates(this) } catch (_: Exception) {}
                    providerTestListener = null
                    providerTestManager = null
                }
                @Deprecated("Deprecated by Android")
                override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
                override fun onProviderEnabled(provider: String) {}
                override fun onProviderDisabled(provider: String) { providerTestStatus.text = "O provedor GPS está desativado no Android." }
            }
            providerTestManager = lm
            providerTestListener = listener
            if (!lm.isProviderEnabled(LocationManager.GPS_PROVIDER)) { providerTestStatus.text = "Ative a localização do celular e confirme que o provedor GPS está disponível."; return }
            providerTestStatus.text = "Aguardando uma atualização do provedor GPS..."
            lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000L, 0f, listener, Looper.getMainLooper())
        } catch (e: SecurityException) { providerTestStatus.text = "Permissão de localização não concedida." }
        catch (e: Exception) { providerTestStatus.text = "Falha no teste: " + e.javaClass.simpleName + ": " + (e.message ?: "sem detalhes") }
    }


    private fun startRemoteReceiver() {
        stopReceiver()
        receiverRunning.set(true)
        receiverThread = Thread {
            try {
                val socket = DatagramSocket(45454)
                receiverSocket = socket
                val buffer = ByteArray(1024)
                runOnUiThread { remoteStatus.text = "Recebendo na porta UDP 45454. Aguardando o outro celular..." }
                while (receiverRunning.get()) {
                    val packet = DatagramPacket(buffer, buffer.size)
                    socket.receive(packet)
                    val message = String(packet.data, packet.offset, packet.length, Charsets.UTF_8)
                    val parts = message.split(",")
                    if (parts.size >= 3) {
                        val remoteLat = parts[0].toDoubleOrNull()
                        val remoteLon = parts[1].toDoubleOrNull()
                        val accuracy = parts[2].toFloatOrNull()
                        if (remoteLat != null && remoteLon != null && accuracy != null &&
                            remoteLat in -90.0..90.0 && remoteLon in -180.0..180.0) {
                            runOnUiThread {
                                remoteStatus.text = "DADOS RECEBIDOS DE ${packet.address.hostAddress}\n" +
                                    "Latitude: %.7f\n".format(java.util.Locale.US, remoteLat) +
                                    "Longitude: %.7f\n".format(java.util.Locale.US, remoteLon) +
                                    "Precisão: %.1f m\n".format(java.util.Locale.US, accuracy) +
                                    "Horário: " + java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.getDefault()).format(java.util.Date())
                            }
                        }
                    }
                }
            } catch (e: Exception) {
                if (receiverRunning.get()) runOnUiThread {
                    remoteStatus.text = "Erro na recepção: ${e.message ?: e.javaClass.simpleName}"
                }
            } finally {
                receiverSocket?.close()
                receiverSocket = null
            }
        }.apply { start() }
    }

    private fun startRemoteSender() {
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED &&
            checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION), 25)
            remoteStatus.text = "Permita a localização e toque em transmitir novamente."
            return
        }
        val host = remoteIp.text.toString().trim()
        if (host.isBlank()) {
            remoteStatus.text = "Informe o IP do celular receptor."
            return
        }
        try {
            val address = InetAddress.getByName(host)
            stopSender()
            val socket = DatagramSocket()
            relaySocket = socket
            val lm = getSystemService(LOCATION_SERVICE) as LocationManager
            val listener = object : LocationListener {
                override fun onLocationChanged(location: Location) {
                    try {
                        val payload = "${location.latitude},${location.longitude},${location.accuracy},${location.time}"
                        val bytes = payload.toByteArray(Charsets.UTF_8)
                        socket.send(DatagramPacket(bytes, bytes.size, address, 45454))
                        remoteStatus.text = "Transmitindo localização fornecida pelo Android para $host:45454\n" +
                            "Lat: %.7f  Lon: %.7f\n".format(java.util.Locale.US, location.latitude, location.longitude) +
                            "Precisão: %.1f m".format(java.util.Locale.US, location.accuracy)
                    } catch (e: Exception) {
                        remoteStatus.text = "Falha ao transmitir: ${e.message}"
                    }
                }
                @Deprecated("Deprecated by Android")
                override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
                override fun onProviderEnabled(provider: String) {}
                override fun onProviderDisabled(provider: String) {
                    runOnUiThread { remoteStatus.text = "GPS desativado no celular transmissor." }
                }
            }
            relayManager = lm
            relayListener = listener
            if (!lm.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
                remoteStatus.text = "Ative a localização do celular transmissor."
                stopSender()
                return
            }
            lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000L, 0f, listener, Looper.getMainLooper())
            remoteStatus.text = "Iniciando transmissão para $host..."
        } catch (e: Exception) {
            remoteStatus.text = "Não foi possível iniciar: ${e.message ?: e.javaClass.simpleName}"
        }
    }

    private fun stopSender() {
        relayListener?.let { try { relayManager?.removeUpdates(it) } catch (_: Exception) {} }
        relayListener = null
        relayManager = null
        relaySocket?.close()
        relaySocket = null
    }

    private fun stopReceiver() {
        receiverRunning.set(false)
        receiverSocket?.close()
        receiverSocket = null
        receiverThread = null
    }

    private fun stopRemoteRelay() {
        stopSender()
        stopReceiver()
    }

    private fun refreshDiagnostics() {
        if (!::diagnostics.isInitialized) return
        val p = getSharedPreferences(JoystickService.PREFS, MODE_PRIVATE)
        val updated = p.getLong("last_update", 0L)
        val time = if (updated > 0L) java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.getDefault()).format(java.util.Date(updated)) else "Ainda não recebeu atualização"
        diagnostics.text = listOf(
            "Estado: ${p.getString("status", "Aguardando ativação")}",
            "Latitude: ${p.getString("latitude", "—")}",
            "Longitude: ${p.getString("longitude", "—")}",
            "Precisão informada: ${p.getString("accuracy", "—")}",
            "Velocidade calculada: ${p.getString("speed", "—")}",
            "Provedor: ${p.getString("provider", "Não iniciado")}",
            "Atualizações enviadas: ${p.getLong("updates", 0L)}",
            "Última atualização: $time",
            "Último erro: ${p.getString("last_error", "Nenhum")}"
        ).joinToString("\n")
    }

    private fun getCurrentLocation() {
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED &&
            checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION), 23)
            Toast.makeText(this, "Permita o acesso à localização e toque no botão novamente.", Toast.LENGTH_LONG).show()
            return
        }
        val lm = getSystemService(LOCATION_SERVICE) as LocationManager
        try {
            val providers = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
            val last = providers.mapNotNull { provider ->
                try { lm.getLastKnownLocation(provider) } catch (_: Exception) { null }
            }.maxByOrNull { it.time }

            if (last != null && System.currentTimeMillis() - last.time < 120000L) {
                applyLocation(last)
                return
            }

            Toast.makeText(this, "Buscando sua posição atual... Aguarde em local aberto.", Toast.LENGTH_LONG).show()
            val listener = object : LocationListener {
                override fun onLocationChanged(location: Location) {
                    applyLocation(location)
                    try { lm.removeUpdates(this) } catch (_: Exception) {}
                    pendingListener = null
                    pendingLocationManager = null
                }
                @Deprecated("Deprecated by Android")
                override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
                override fun onProviderEnabled(provider: String) {}
                override fun onProviderDisabled(provider: String) {}
            }
            pendingLocationManager = lm
            pendingListener = listener
            var requested = false
            for (provider in providers) {
                try {
                    if (lm.isProviderEnabled(provider)) {
                        lm.requestLocationUpdates(provider, 1000L, 0f, listener, Looper.getMainLooper())
                        requested = true
                    }
                } catch (_: Exception) {}
            }
            if (!requested) Toast.makeText(this, "Ative a localização do celular e tente novamente.", Toast.LENGTH_LONG).show()
        } catch (_: SecurityException) {
            Toast.makeText(this, "Permissão de localização não concedida.", Toast.LENGTH_LONG).show()
        }
    }

    private fun applyLocation(location: Location) {
        lat.setText(location.latitude.toString())
        lon.setText(location.longitude.toString())
        Toast.makeText(this, "Localização encontrada! Precisão aproximada: ${location.accuracy.toInt()} m.", Toast.LENGTH_LONG).show()
    }

    override fun onDestroy() {
        providerTestListener?.let { listener -> try { providerTestManager?.removeUpdates(listener) } catch (_: Exception) {} }
        stopRemoteRelay()
        pendingListener?.let { listener ->
            try { pendingLocationManager?.removeUpdates(listener) } catch (_: Exception) {} 
        }
        super.onDestroy()
    }

    private fun field(which: String) = EditText(this).apply {
        hint = if (which == "Latitude") "Latitude (ex.: -10.000000)" else "Longitude (ex.: -59.000000)"
        setSingleLine(true)
        inputType = 8194
        setText(if (which == "Latitude") "-10.000000" else "-59.000000")
    }
}
