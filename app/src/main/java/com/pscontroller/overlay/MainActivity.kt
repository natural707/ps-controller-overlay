package com.pscontroller.overlay

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.accessibility.AccessibilityManager
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat

class MainActivity : AppCompatActivity() {

    private lateinit var btnOverlayPermission: Button
    private lateinit var btnAccessibilityPermission: Button
    private lateinit var btnToggleOverlay: Button
    private lateinit var btnEditLayout: Button
    private lateinit var tvStatus: TextView

    companion object {
        const val OVERLAY_PERMISSION_REQUEST_CODE = 1001
        const val ACCESSIBILITY_SETTINGS_REQUEST = 1002
        const val NOTIFICATION_PERMISSION_REQUEST = 1003
        private const val PREFS_FLAGS = "ps_overlay_prefs"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        initViews()
        setupClickListeners()
        requestNotificationPermissionIfNeeded()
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
        btnEditLayout = findViewById(R.id.btnEditLayout)
        tvStatus = findViewById(R.id.tvStatus)
    }

    private fun setupClickListeners() {
        btnOverlayPermission.setOnClickListener { requestOverlayPermission() }
        btnAccessibilityPermission.setOnClickListener { openAccessibilitySettings() }
        btnToggleOverlay.setOnClickListener { toggleOverlay() }
        btnEditLayout.setOnClickListener { requestEditMode() }
    }

    private fun requestOverlayPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(this)) {
            val intent = Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:$packageName")
            )
            startActivityForResult(intent, OVERLAY_PERMISSION_REQUEST_CODE)
        } else {
            Toast.makeText(this, "Permissão de overlay já concedida", Toast.LENGTH_SHORT).show()
            updateUI()
        }
    }

    private fun openAccessibilitySettings() {
        startActivityForResult(
            Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS),
            ACCESSIBILITY_SETTINGS_REQUEST
        )
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(
                arrayOf(Manifest.permission.POST_NOTIFICATIONS),
                NOTIFICATION_PERMISSION_REQUEST
            )
        }
    }

    private fun toggleOverlay() {
        if (isOverlayActive()) {
            startService(Intent(this, FloatingControllerService::class.java).setAction(FloatingControllerService.ACTION_STOP))
        } else {
            val intent = Intent(this, FloatingControllerService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(intent)
            } else {
                startService(intent)
            }
        }
        // state is written by the service; refresh shortly after
        btnToggleOverlay.postDelayed({ updateUI() }, 400)
    }

    private fun requestEditMode() {
        if (!isOverlayActive()) return
        startService(
            Intent(this, FloatingControllerService::class.java)
                .setAction(FloatingControllerService.ACTION_TOGGLE_EDIT)
        )
    }

    private fun isOverlayActive(): Boolean =
        getSharedPreferences(PREFS_FLAGS, Context.MODE_PRIVATE)
            .getBoolean("overlay_active", false)

    private fun updateUI() {
        val hasOverlay = Build.VERSION.SDK_INT < Build.VERSION_CODES.M || Settings.canDrawOverlays(this)
        val hasAccessibility = isAccessibilityServiceEnabled()
        val active = isOverlayActive()

        btnOverlayPermission.alpha = if (hasOverlay) 0.5f else 1f
        btnOverlayPermission.isEnabled = !hasOverlay
        btnOverlayPermission.text =
            if (hasOverlay) "Overlay: Concedido ✓" else getString(R.string.permission_overlay)

        btnAccessibilityPermission.alpha = if (hasAccessibility) 0.5f else 1f
        btnAccessibilityPermission.isEnabled = !hasAccessibility
        btnAccessibilityPermission.text =
            if (hasAccessibility) "Acessibilidade: Ativado ✓" else getString(R.string.permission_accessibility)

        val canStart = hasOverlay && hasAccessibility
        // Always allow stopping a running overlay, even if a permission was revoked.
        btnToggleOverlay.isEnabled = canStart || active
        btnToggleOverlay.alpha = if (canStart || active) 1f else 0.5f
        btnEditLayout.isEnabled = active
        btnEditLayout.alpha = if (active) 1f else 0.4f

        if (active) {
            btnToggleOverlay.text = getString(R.string.btn_stop_controller)
            btnToggleOverlay.setBackgroundTintList(
                ContextCompat.getColorStateList(this, android.R.color.holo_red_dark)
            )
            tvStatus.text = getString(R.string.overlay_active)
            tvStatus.setTextColor(ContextCompat.getColor(this, android.R.color.holo_green_light))
        } else {
            btnToggleOverlay.text = getString(R.string.btn_start_controller)
            btnToggleOverlay.setBackgroundTintList(
                ContextCompat.getColorStateList(this, android.R.color.holo_green_dark)
            )
            tvStatus.text = getString(R.string.overlay_inactive)
            tvStatus.setTextColor(ContextCompat.getColor(this, android.R.color.darker_gray))
        }
    }

    private fun isAccessibilityServiceEnabled(): Boolean {
        val manager = getSystemService(Context.ACCESSIBILITY_SERVICE) as AccessibilityManager
        val enabled = manager.getEnabledAccessibilityServiceList(
            android.accessibilityservice.AccessibilityServiceInfo.FEEDBACK_ALL_MASK
        )
        return enabled.any { it.id.endsWith("PSAccessibilityService") }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == OVERLAY_PERMISSION_REQUEST_CODE || requestCode == ACCESSIBILITY_SETTINGS_REQUEST) {
            updateUI()
        }
    }
}
