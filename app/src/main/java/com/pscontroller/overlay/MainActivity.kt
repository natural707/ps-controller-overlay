package com.pscontroller.overlay

import android.Manifest
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.accessibility.AccessibilityManager
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat

class MainActivity : AppCompatActivity() {

    private lateinit var btnOverlayPermission: Button
    private lateinit var btnAccessibilityPermission: Button
    private lateinit var btnToggleOverlay: Button
    private lateinit var tvStatus: TextView

    private var isOverlayActive = false

    companion object {
        const val OVERLAY_PERMISSION_REQUEST_CODE = 1001
        const val ACCESSIBILITY_SETTINGS_REQUEST = 1002
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        initViews()
        setupClickListeners()
        updateUI()
    }

    override fun onResume() {
        super.onResume()
        updateUI()
    }

    private fun initViews() {
        btnOverlayPermission = findViewById(R.id.btnOverlayPermission)
        btnAccessibilityPermission = findViewById(R.id.btnAccessibilityPermission)
        btnToggleOverlay = findViewById(R.id.btnToggleOverlay)
        tvStatus = findViewById(R.id.tvStatus)
    }

    private fun setupClickListeners() {
        btnOverlayPermission.setOnClickListener {
            requestOverlayPermission()
        }

        btnAccessibilityPermission.setOnClickListener {
            openAccessibilitySettings()
        }

        btnToggleOverlay.setOnClickListener {
            toggleOverlay()
        }
    }

    private fun requestOverlayPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            if (!Settings.canDrawOverlays(this)) {
                val intent = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))
                startActivityForResult(intent, OVERLAY_PERMISSION_REQUEST_CODE)
            } else {
                Toast.makeText(this, "Permissão de overlay já concedida", Toast.LENGTH_SHORT).show()
                updateUI()
            }
        }
    }

    private fun openAccessibilitySettings() {
        val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
        startActivityForResult(intent, ACCESSIBILITY_SETTINGS_REQUEST)
    }

    private fun toggleOverlay() {
        val intent = Intent(this, FloatingControllerService::class.java)
        if (isOverlayActive) {
            stopService(intent)
        } else {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(intent)
            } else {
                startService(intent)
            }
        }
    }

    private fun updateUI() {
        val hasOverlay = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            Settings.canDrawOverlays(this)
        } else {
            true
        }

        val am = getSystemService(Context.ACCESSIBILITY_SERVICE) as AccessibilityManager
        val hasAccessibility = am.getEnabledAccessibilityServiceList(0).any {
            it.id == "$packageName/.PSAccessibilityService"
        }

        btnOverlayPermission.alpha = if (hasOverlay) 0.5f else 1f
        btnOverlayPermission.isEnabled = !hasOverlay
        btnOverlayPermission.text = if (hasOverlay) "Overlay: Concedido ✓" else getString(R.string.permission_overlay)

        btnAccessibilityPermission.alpha = if (hasAccessibility) 0.5f else 1f
        btnAccessibilityPermission.isEnabled = !hasAccessibility
        btnAccessibilityPermission.text = if (hasAccessibility) "Acessibilidade: Ativado ✓" else getString(R.string.permission_accessibility)

        val canStart = hasOverlay && hasAccessibility
        btnToggleOverlay.isEnabled = canStart
        btnToggleOverlay.alpha = if (canStart) 1f else 0.5f

        if (isOverlayActive) {
            btnToggleOverlay.text = getString(R.string.btn_stop_controller)
            btnToggleOverlay.setBackgroundTintList(ContextCompat.getColorStateList(this, android.R.color.holo_red_dark))
            tvStatus.text = getString(R.string.overlay_active)
            tvStatus.setTextColor(ContextCompat.getColor(this, android.R.color.holo_green_light))
        } else {
            btnToggleOverlay.text = getString(R.string.btn_start_controller)
            btnToggleOverlay.setBackgroundTintList(ContextCompat.getColorStateList(this, android.R.color.holo_green_dark))
            tvStatus.text = getString(R.string.overlay_inactive)
            tvStatus.setTextColor(ContextCompat.getColor(this, android.R.color.darker_gray))
        }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == OVERLAY_PERMISSION_REQUEST_CODE || requestCode == ACCESSIBILITY_SETTINGS_REQUEST) {
            updateUI()
        }
    }

    fun setOverlayActive(active: Boolean) {
        isOverlayActive = active
        updateUI()
    }
}