package com.animeblue.ioslauncher

import android.content.Context
import android.content.Intent
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import kotlin.concurrent.thread

class MainActivity : AppCompatActivity() {

    private val allApps = mutableListOf<AppInfo>()
    private lateinit var adapter: AppAdapter
    private var isFlashOn = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        val rvApps = findViewById<RecyclerView>(R.id.rvApps)
        rvApps.layoutManager = GridLayoutManager(this, 4)
        rvApps.setHasFixedSize(true)

        adapter = AppAdapter(emptyList()) { app ->
            packageManager.getLaunchIntentForPackage(app.packageName)?.let {
                startActivity(it)
            }
        }
        rvApps.adapter = adapter

        loadAppsAsync()

        // Pencarian Aplikasi
        findViewById<EditText>(R.id.etSearch).addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(s: Editable?) {
                val q = s.toString().lowercase()
                adapter.updateList(allApps.filter { it.label.lowercase().contains(q) })
            }
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
        })

        // Dock Buttons
        findViewById<TextView>(R.id.btnSettings).setOnClickListener {
            startActivity(Intent(Settings.ACTION_SETTINGS))
        }
        findViewById<TextView>(R.id.btnWallpaper).setOnClickListener {
            startActivity(Intent(Intent.ACTION_SET_WALLPAPER))
        }
        findViewById<TextView>(R.id.btnBoost).setOnClickListener {
            System.gc()
            Toast.makeText(this, "RAM dioptimalkan! Mode Fast Aktif ⚡", Toast.LENGTH_SHORT).show()
        }

        setupControlCenter()
    }

    private fun setupControlCenter() {
        val overlay = findViewById<FrameLayout>(R.id.controlCenterOverlay)
        val island = findViewById<LinearLayout>(R.id.dynamicIsland)
        val btnClose = findViewById<TextView>(R.id.btnCloseCc)
        val btnWifi = findViewById<TextView>(R.id.btnCcWifi)
        val btnBluetooth = findViewById<TextView>(R.id.btnCcBluetooth)
        val btnFlash = findViewById<TextView>(R.id.btnCcFlash)
        val sbBrightness = findViewById<SeekBar>(R.id.sbBrightness)

        // Buka / Tutup Control Center dengan animasi ringan
        island.setOnClickListener {
            overlay.alpha = 0f
            overlay.visibility = View.VISIBLE
            overlay.animate().alpha(1f).setDuration(150).start()
        }

        val closeAction = View.OnClickListener {
            overlay.animate().alpha(0f).setDuration(120).withEndAction {
                overlay.visibility = View.GONE
            }.start()
        }
        btnClose.setOnClickListener(closeAction)
        overlay.setOnClickListener(closeAction)

        // Mencegah klik di dalam kartu ikut menutup overlay
        findViewById<LinearLayout>(R.id.controlCenterCard).setOnClickListener { }

        // 1. Tombol WiFi (Panel Pop-up resmi Android 10+)
        btnWifi.setOnClickListener {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startActivity(Intent(Settings.Panel.ACTION_WIFI))
            } else {
                startActivity(Intent(Settings.ACTION_WIFI_SETTINGS))
            }
        }

        // 2. Tombol Bluetooth
        btnBluetooth.setOnClickListener {
            startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
        }

        // 3. Tombol Senter (Langsung nyala/mati tanpa keluar layar)
        btnFlash.setOnClickListener {
            toggleFlashlight(btnFlash)
        }

        // 4. Slider Kecerahan Layar (Brightness)
        try {
            val currentBrightness = Settings.System.getInt(
                contentResolver,
                Settings.System.SCREEN_BRIGHTNESS
            )
            sbBrightness.progress = currentBrightness
        } catch (_: Exception) { }

        sbBrightness.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                if (!fromUser) return
                val value = progress.coerceIn(10, 255)
                if (Settings.System.canWrite(this@MainActivity)) {
                    Settings.System.putInt(
                        contentResolver,
                        Settings.System.SCREEN_BRIGHTNESS,
                        value
                    )
                }
                val lp = window.attributes
                lp.screenBrightness = value / 255f
                window.attributes = lp
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) {
                if (!Settings.System.canWrite(this@MainActivity)) {
                    Toast.makeText(
                        this@MainActivity,
                        "Aktifkan izin Ubah Pengaturan Sistem agar kecerahan tersimpan",
                        Toast.LENGTH_SHORT
                    ).show()
                    val intent = Intent(
                        Settings.ACTION_MANAGE_WRITE_SETTINGS,
                        Uri.parse("package:$packageName")
                    )
                    startActivity(intent)
                }
            }

            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        })
    }

    private fun toggleFlashlight(btnFlash: TextView) {
        try {
            val camManager = getSystemService(Context.CAMERA_SERVICE) as CameraManager
            val cameraId = camManager.cameraIdList.firstOrNull { id ->
                camManager.getCameraCharacteristics(id)
                    .get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            }
            if (cameraId != null) {
                isFlashOn = !isFlashOn
                camManager.setTorchMode(cameraId, isFlashOn)
                btnFlash.text = if (isFlashOn) "🔦
ON" else "🔦
Senter"
                btnFlash.alpha = if (isFlashOn) 1.0f else 0.8f
            } else {
                Toast.makeText(this, "Lampu flash tidak ditemukan", Toast.LENGTH_SHORT).show()
            }
        } catch (e: Exception) {
            Toast.makeText(this, "Gagal menyalakan senter", Toast.LENGTH_SHORT).show()
        }
    }

    private fun loadAppsAsync() {
        thread {
            val intent = Intent(Intent.ACTION_MAIN, null).apply {
                addCategory(Intent.CATEGORY_LAUNCHER)
            }
            val resolved = packageManager.queryIntentActivities(intent, 0)
                .map {
                    AppInfo(
                        label = it.loadLabel(packageManager).toString(),
                        packageName = it.activityInfo.packageName,
                        icon = it.loadIcon(packageManager)
                    )
                }
                .sortedBy { it.label.lowercase() }

            runOnUiThread {
                allApps.clear()
                allApps.addAll(resolved)
                adapter.updateList(allApps)
            }
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        val overlay = findViewById<FrameLayout>(R.id.controlCenterOverlay)
        if (overlay.visibility == View.VISIBLE) {
            overlay.visibility = View.GONE
        }
    }
}
