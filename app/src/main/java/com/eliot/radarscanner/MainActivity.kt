package com.eliot.radarscanner

import android.Manifest
import android.app.Activity
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.content.*
import android.content.pm.PackageManager
import android.graphics.*
import android.net.wifi.WifiManager
import android.os.*
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.*
import kotlin.math.*

class MainActivity : Activity() {
    private lateinit var radar: RadarView
    private lateinit var status: TextView
    private lateinit var list: TextView
    private lateinit var wifi: WifiManager
    private val devices = linkedMapOf<String, Device>()
    private var bleScanner: android.bluetooth.le.BluetoothLeScanner? = null
    private var callback: ScanCallback? = null
    private var scanning = false
    private var mode = "ALL"

    data class Device(val name: String, val kind: String, val rssi: Int)

    private val permissionRequest = 41
    private val requiredPermissions: Array<String>
        get() = if (Build.VERSION.SDK_INT >= 31) arrayOf(
            Manifest.permission.BLUETOOTH_SCAN,
            Manifest.permission.BLUETOOTH_CONNECT,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) else arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        wifi = applicationContext.getSystemService(WIFI_SERVICE) as WifiManager
        buildUi()
        requestNeededPermissions()
    }

    private fun buildUi() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(20, 18, 20, 14)
            setBackgroundColor(Color.rgb(8, 13, 18))
        }
        val title = TextView(this).apply {
            text = "RADAR SCANNER"
            textSize = 23f
            setTextColor(Color.rgb(65, 255, 160))
            gravity = Gravity.CENTER
            typeface = Typeface.DEFAULT_BOLD
        }
        val subtitle = TextView(this).apply {
            text = "Détection locale • Bluetooth LE & Wi-Fi"
            textSize = 12f
            setTextColor(Color.LTGRAY)
            gravity = Gravity.CENTER
        }
        radar = RadarView(this)
        status = TextView(this).apply {
            text = "Prêt à scanner"
            textSize = 13f
            setTextColor(Color.rgb(65, 255, 160))
            gravity = Gravity.CENTER
            setPadding(0, 8, 0, 8)
        }
        val buttons = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        buttons.addView(makeButton("TOUT", "ALL"))
        buttons.addView(makeButton("BLUETOOTH", "BT"))
        buttons.addView(makeButton("WI-FI", "WIFI"))
        val scan = Button(this).apply {
            text = "LANCER LE SCAN"
            setOnClickListener { startScan() }
        }
        val stop = Button(this).apply {
            text = "ARRÊTER"
            setOnClickListener { stopScan(); status.text = "Scan arrêté" }
        }
        val controls = LinearLayout(this).apply { gravity = Gravity.CENTER }
        controls.addView(scan); controls.addView(stop)
        list = TextView(this).apply {
            text = "Aucun appareil détecté pour le moment."
            textSize = 12f
            setTextColor(Color.WHITE)
            setPadding(4, 8, 4, 8)
        }
        val scroll = ScrollView(this).apply { addView(list) }
        root.addView(title)
        root.addView(subtitle)
        root.addView(radar, LinearLayout.LayoutParams(-1, 0, 1f))
        root.addView(status)
        root.addView(buttons)
        root.addView(controls)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 0.8f))
        setContentView(root)
    }

    private fun makeButton(label: String, value: String): Button =
        Button(this).apply { text = label; textSize = 10f; setOnClickListener { mode = value; refreshList() } }

    private fun requestNeededPermissions() {
        val missing = requiredPermissions.filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        if (missing.isNotEmpty()) requestPermissions(missing.toTypedArray(), permissionRequest)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == permissionRequest) status.text =
            if (grantResults.isNotEmpty() && grantResults.all { it == PackageManager.PERMISSION_GRANTED }) "Autorisations accordées"
            else "Autorisation nécessaire pour scanner. Active-la dans les paramètres."
    }

    private fun startScan() {
        if (requiredPermissions.any { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }) {
            requestNeededPermissions(); return
        }
        devices.clear()
        stopBleOnly()
        scanning = true
        status.text = "Scan en cours…"
        if (mode != "WIFI") startBluetooth()
        if (mode != "BT") scanWifi()
        refreshList()
        radar.invalidate()
    }

    private fun startBluetooth() {
        try {
            val manager = getSystemService(BLUETOOTH_SERVICE) as BluetoothManager
            val adapter = manager.adapter
            if (adapter == null || !adapter.isEnabled) {
                status.text = "Active le Bluetooth pour détecter les appareils."
                return
            }
            bleScanner = adapter.bluetoothLeScanner
            callback = object : ScanCallback() {
                override fun onScanResult(callbackType: Int, result: ScanResult) {
                    val name = try { result.scanRecord?.deviceName ?: result.device.name ?: "Bluetooth sans nom" }
                    catch (_: SecurityException) { "Bluetooth sans nom" }
                    val key = "BT:" + result.device.address
                    devices[key] = Device(name, "Bluetooth", result.rssi)
                    runOnUiThread { refreshList(); radar.invalidate() }
                }
                override fun onScanFailed(errorCode: Int) {
                    runOnUiThread { status.text = "Échec du scan Bluetooth ($errorCode)" }
                }
            }
            bleScanner?.startScan(callback)
        } catch (_: SecurityException) {
            status.text = "Permission Bluetooth refusée."
        } catch (_: Exception) {
            status.text = "Bluetooth indisponible sur cet appareil."
        }
    }

    private fun scanWifi() {
        try {
            if (!wifi.isWifiEnabled) {
                status.text = "Active le Wi-Fi pour détecter les réseaux."
                return
            }
            val receiver = object : BroadcastReceiver() {
                override fun onReceive(context: Context?, intent: Intent?) {
                    try {
                        for (r in wifi.scanResults) {
                            val name = if (r.SSID.isNullOrBlank()) "Réseau masqué" else r.SSID
                            val key = "WIFI:" + r.BSSID
                            devices[key] = Device("$name • canal ${frequencyToChannel(r.frequency)}", "Wi-Fi", r.level)
                        }
                        refreshList(); radar.invalidate()
                    } catch (_: SecurityException) {
                        status.text = "Autorisation de localisation requise pour le scan Wi-Fi."
                    } finally {
                        try { unregisterReceiver(this) } catch (_: Exception) {}
                    }
                }
            }
            registerReceiver(receiver, IntentFilter(WifiManager.SCAN_RESULTS_AVAILABLE_ACTION))
            val started = wifi.startScan()
            if (!started) status.text = "Scan Wi-Fi limité par Android. Réessaie dans quelques instants."
        } catch (_: Exception) {
            status.text = "Scan Wi-Fi indisponible. Vérifie Wi-Fi et localisation."
        }
    }

    private fun frequencyToChannel(freq: Int): Int = when {
        freq in 2412..2472 -> (freq - 2407) / 5
        freq == 2484 -> 14
        freq in 5000..5900 -> (freq - 5000) / 5
        else -> 0
    }

    private fun stopBleOnly() {
        try { callback?.let { bleScanner?.stopScan(it) } } catch (_: Exception) {}
        callback = null
    }

    private fun stopScan() {
        scanning = false
        stopBleOnly()
    }

    private fun refreshList() {
        val visible = devices.values.filter {
            mode == "ALL" || (mode == "BT" && it.kind == "Bluetooth") || (mode == "WIFI" && it.kind == "Wi-Fi")
        }
        list.text = if (visible.isEmpty()) "Aucun résultat. Garde le scan actif et vérifie les autorisations." else
            visible.sortedByDescending { it.rssi }.joinToString("\n\n") {
                "● ${it.kind}  |  ${it.name}\n   Signal : ${it.rssi} dBm"
            }
        radar.setDevices(visible)
        status.text = "${visible.size} résultat(s) • détection passive"
    }

    override fun onDestroy() {
        stopScan()
        super.onDestroy()
    }

    inner class RadarView(context: Context) : View(context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private var points: List<Device> = emptyList()
        private var angle = 0f
        private val handler = Handler(Looper.getMainLooper())
        private val tick = object : Runnable {
            override fun run() { angle = (angle + 3f) % 360f; invalidate(); handler.postDelayed(this, 45) }
        }
        init { handler.post(tick) }
        fun setDevices(items: List<Device>) { points = items; invalidate() }
        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val cx = width / 2f; val cy = height / 2f
            val radius = min(width, height) * 0.43f
            paint.style = Paint.Style.STROKE; paint.strokeWidth = 1.4f; paint.color = Color.argb(65, 130, 150, 160)
            for (i in 1..4) canvas.drawCircle(cx, cy, radius * i / 4f, paint)
            canvas.drawLine(cx - radius, cy, cx + radius, cy, paint)
            canvas.drawLine(cx, cy - radius, cx, cy + radius, paint)
            paint.style = Paint.Style.FILL
            val sweep = android.graphics.Path().apply {
                moveTo(cx, cy); lineTo(cx + radius * cos(Math.toRadians(angle.toDouble())).toFloat(), cy + radius * sin(Math.toRadians(angle.toDouble())).toFloat())
                arcTo(RectF(cx-radius, cy-radius, cx+radius, cy+radius), angle, 28f); close()
            }
            paint.color = Color.argb(45, 40, 255, 130); canvas.drawPath(sweep, paint)
            paint.color = Color.rgb(40, 255, 130); canvas.drawCircle(cx, cy, 7f, paint)
            points.forEachIndexed { index, d ->
                val a = (index * 137.5) * PI / 180.0
                val strength = ((d.rssi + 100) / 70f).coerceIn(0.12f, 0.95f)
                val r = radius * (1f - strength * 0.75f)
                val x = cx + cos(a).toFloat() * r
                val y = cy + sin(a).toFloat() * r
                paint.color = if (d.kind == "Bluetooth") Color.rgb(170, 110, 255) else Color.rgb(255, 155, 75)
                canvas.drawCircle(x, y, 5f, paint)
            }
            paint.color = Color.WHITE; paint.textSize = 12f; paint.textAlign = Paint.Align.CENTER
            canvas.drawText("VOUS", cx, cy + 24f, paint)
        }
    }
}
