package com.pscontroller.overlay

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Point
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import kotlin.math.hypot

/**
 * Floating PlayStation controller.
 *
 * Each control is its own small overlay window so the rest of the screen stays
 * transparent to the app underneath (a full-screen window would swallow every touch).
 *
 * Every control has two independent points:
 *   - button position  : where the finger presses (the gamepad layout, draggable)
 *   - target position  : where the synthetic touch is injected (the game's own control)
 *
 * They are separate because an accessibility-injected touch lands on the topmost
 * touchable window at that coordinate. If the target sat under its own button the
 * overlay would eat its own gesture and loop. Edit mode therefore sets targets by
 * long-pressing a button and dragging the crosshair onto the game's control; the
 * crosshair is rejected if it lands on any overlay window.
 */
class FloatingControllerService : Service() {

    companion object {
        const val ACTION_TOGGLE_EDIT = "com.pscontroller.overlay.action.TOGGLE_EDIT"
        const val ACTION_STOP = "com.pscontroller.overlay.action.STOP"

        private const val CHANNEL_ID = "overlay_channel"
        private const val NOTIF_ID = 1
        private const val PREFS_LAYOUT = "ps_overlay_layout"
        private const val PREFS_FLAGS = "ps_overlay_prefs"

        private const val PTR_LSTICK = 1
        private const val PTR_RSTICK = 2
        private const val PTR_DPAD_UP = 11
        private const val PTR_DPAD_DOWN = 12
        private const val PTR_DPAD_LEFT = 13
        private const val PTR_DPAD_RIGHT = 14
        private const val PTR_TRIANGLE = 21
        private const val PTR_CIRCLE = 22
        private const val PTR_CROSS = 23
        private const val PTR_SQUARE = 24
        private const val PTR_L1 = 31
        private const val PTR_R1 = 32
        private const val PTR_L2 = 33
        private const val PTR_R2 = 34
    }

    private var wm: WindowManager? = null
    private val controls = ArrayList<Control>()
    private val handler = Handler(Looper.getMainLooper())

    private var overlayShown = false
    private var editMode = false
    private var handleView: ImageView? = null
    private var warnedNoService = false
    private lateinit var screen: Point

    private inner class Control(
        val key: String,
        val view: View,
        val widthPx: Int,
        val heightPx: Int,
        val pointerId: Int,
        val isStick: Boolean,
        val knob: View?,
        defaultX: Int,
        defaultY: Int
    ) {
        val params = WindowManager.LayoutParams(
            widthPx,
            heightPx,
            overlayType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = prefs().getInt("${key}_x", defaultX)
            y = prefs().getInt("${key}_y", defaultY)
        }

        var targetX = prefs().getInt("${key}_tx", Int.MIN_VALUE)
        var targetY = prefs().getInt("${key}_ty", Int.MIN_VALUE)

        var dragStartX = 0
        var dragStartY = 0
        var downRawX = 0f
        var downRawY = 0f
        var moved = false
        var aiming = false
        var crosshair: View? = null
        var crosshairParams: WindowManager.LayoutParams? = null
        var stickDownX = 0f
        var stickDownY = 0f
        var active = false
    }

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForeground(NOTIF_ID, buildNotification())

        when (intent?.action) {
            ACTION_STOP -> {
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_TOGGLE_EDIT -> {
                if (!overlayShown && !showOverlay()) {
                    stopSelf()
                    return START_NOT_STICKY
                }
                toggleEdit()
            }
            else -> if (!overlayShown && !showOverlay()) {
                stopSelf()
                return START_NOT_STICKY
            }
        }

        setActive(true)
        return START_STICKY
    }

    // ---------------------------------------------------------------- overlay build

    private fun showOverlay(): Boolean {
        if (overlayShown) return true
        if (!Settings.canDrawOverlays(this)) {
            toast(getString(R.string.overlay_permission_missing))
            setActive(false)
            return false
        }
        wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        screen = computeScreen()
        val w = screen.x
        val h = screen.y

        val cell = dp(64f)
        val step = cell + dp(6f)
        val margin = dp(16f)
        val stickSize = dp(150f)

        // Analog sticks
        val (lStick, lKnob) = buildStick()
        attachTouch(
            addControl("lstick", lStick, stickSize, stickSize, margin, h - stickSize - margin,
                PTR_LSTICK, true, lKnob)
        )
        val (rStick, rKnob) = buildStick()
        attachTouch(
            addControl("rstick", rStick, stickSize, stickSize, w - stickSize - margin, h - stickSize - margin,
                PTR_RSTICK, true, rKnob)
        )

        // D-pad cross
        val dpadX = margin
        val dpadY = maxOf(dp(24f), h - stickSize - margin - (2 * step + cell))
        attachTouch(addControl("dpad_up", buildButton(R.drawable.dpad_button_up), cell, cell,
            dpadX + step, dpadY, PTR_DPAD_UP, false, null))
        attachTouch(addControl("dpad_down", buildButton(R.drawable.dpad_button_down), cell, cell,
            dpadX + step, dpadY + 2 * step, PTR_DPAD_DOWN, false, null))
        attachTouch(addControl("dpad_left", buildButton(R.drawable.dpad_button_left), cell, cell,
            dpadX, dpadY + step, PTR_DPAD_LEFT, false, null))
        attachTouch(addControl("dpad_right", buildButton(R.drawable.dpad_button_right), cell, cell,
            dpadX + 2 * step, dpadY + step, PTR_DPAD_RIGHT, false, null))

        // Action cross
        val actX = w - margin - (2 * step + cell)
        val actY = maxOf(dp(24f), h - stickSize - margin - (2 * step + cell))
        attachTouch(addControl("triangle", buildButton(R.drawable.action_button_triangle), cell, cell,
            actX + step, actY, PTR_TRIANGLE, false, null))
        attachTouch(addControl("cross", buildButton(R.drawable.action_button_cross), cell, cell,
            actX + step, actY + 2 * step, PTR_CROSS, false, null))
        attachTouch(addControl("square", buildButton(R.drawable.action_button_square), cell, cell,
            actX, actY + step, PTR_SQUARE, false, null))
        attachTouch(addControl("circle", buildButton(R.drawable.action_button_circle), cell, cell,
            actX + 2 * step, actY + step, PTR_CIRCLE, false, null))

        // Shoulders
        val shW = dp(112f)
        val shH = dp(46f)
        val shY = dp(84f)
        attachTouch(addControl("l1", buildShoulder("L1", R.drawable.shoulder_button_l1), shW, shH,
            dp(24f), shY, PTR_L1, false, null))
        attachTouch(addControl("r1", buildShoulder("R1", R.drawable.shoulder_button_r1), shW, shH,
            w - shW - dp(24f), shY, PTR_R1, false, null))
        attachTouch(addControl("l2", buildShoulder("L2", R.drawable.shoulder_button_l2), shW, shH,
            dp(24f), shY + shH + dp(8f), PTR_L2, false, null))
        attachTouch(addControl("r2", buildShoulder("R2", R.drawable.shoulder_button_r2), shW, shH,
            w - shW - dp(24f), shY + shH + dp(8f), PTR_R2, false, null))

        // Drag / edit handle
        val handle = buildHandle()
        handleView = handle
        attachHandle(addControl("handle", handle, dp(46f), dp(46f), w / 2 - dp(23f), dp(24f), -1, false, null))
        updateHandleAppearance()

        overlayShown = true
        return true
    }

    private fun addControl(
        key: String,
        view: View,
        widthPx: Int,
        heightPx: Int,
        defaultX: Int,
        defaultY: Int,
        pointerId: Int,
        isStick: Boolean,
        knob: View?
    ): Control {
        val control = Control(key, view, widthPx, heightPx, pointerId, isStick, knob, defaultX, defaultY)
        try {
            wm?.addView(view, control.params)
        } catch (e: Exception) {
            toast("Não foi possível desenhar $key")
        }
        controls.add(control)
        return control
    }

    private fun buildButton(res: Int): View = View(this).apply {
        background = ContextCompat.getDrawable(this@FloatingControllerService, res)
    }

    private fun buildStick(): Pair<FrameLayout, View> {
        val container = FrameLayout(this)
        val base = ImageView(this).apply {
            setImageResource(R.drawable.analog_stick_base)
            scaleType = ImageView.ScaleType.FIT_XY
            isClickable = false
        }
        container.addView(
            base,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )
        val knob = View(this).apply {
            background = ContextCompat.getDrawable(this@FloatingControllerService, R.drawable.analog_stick_knob)
            isClickable = false
        }
        container.addView(knob, FrameLayout.LayoutParams(dp(64f), dp(64f), Gravity.CENTER))
        return container to knob
    }

    private fun buildShoulder(label: String, res: Int): View {
        val container = FrameLayout(this)
        container.background = ContextCompat.getDrawable(this, res)
        val text = TextView(this).apply {
            text = label
            setTextColor(Color.WHITE)
            textSize = 13f
            gravity = Gravity.CENTER
            isClickable = false
        }
        container.addView(
            text,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )
        return container
    }

    private fun buildHandle(): ImageView {
        val handle = ImageView(this)
        handle.setImageResource(R.drawable.ic_drag_handle)
        handle.background = ContextCompat.getDrawable(this, R.drawable.handle_background)
        handle.scaleType = ImageView.ScaleType.CENTER
        handle.contentDescription = getString(R.string.handle_desc)
        return handle
    }

    // ---------------------------------------------------------------- touch logic

    private fun attachTouch(c: Control) {
        val longPress = Runnable {
            if (!editMode) return@Runnable
            c.aiming = true
            showCrosshair(c)
            toast(getString(R.string.aim_hint))
        }

        c.view.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    c.moved = false
                    c.aiming = false
                    c.dragStartX = c.params.x
                    c.dragStartY = c.params.y
                    c.downRawX = event.rawX
                    c.downRawY = event.rawY
                    if (editMode) handler.postDelayed(longPress, 400L) else startPlay(c)
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - c.downRawX
                    val dy = event.rawY - c.downRawY
                    if (hypot(dx, dy) > dp(8f)) c.moved = true
                    when {
                        c.aiming -> moveCrosshair(c, event.rawX, event.rawY)
                        editMode -> if (c.moved) {
                            handler.removeCallbacks(longPress)
                            c.params.x = (c.dragStartX + dx).toInt()
                            c.params.y = (c.dragStartY + dy).toInt()
                            wm?.updateViewLayout(c.view, c.params)
                        }
                        else -> movePlay(c, event.rawX, event.rawY)
                    }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    handler.removeCallbacks(longPress)
                    when {
                        c.aiming -> {
                            if (event.actionMasked == MotionEvent.ACTION_UP) commitTarget(c)
                            hideCrosshair(c)
                        }
                        editMode -> if (c.moved) savePosition(c) else toast(getString(R.string.edit_hint))
                        else -> stopPlay(c)
                    }
                    true
                }
                else -> true
            }
        }
    }

    private fun attachHandle(c: Control) {
        val stop = Runnable { stopSelf() }
        var moved = false

        c.view.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    moved = false
                    c.dragStartX = c.params.x
                    c.dragStartY = c.params.y
                    c.downRawX = event.rawX
                    c.downRawY = event.rawY
                    handler.postDelayed(stop, 700L)
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - c.downRawX
                    val dy = event.rawY - c.downRawY
                    if (hypot(dx, dy) > dp(8f)) {
                        moved = true
                        handler.removeCallbacks(stop)
                        if (editMode) {
                            c.params.x = (c.dragStartX + dx).toInt()
                            c.params.y = (c.dragStartY + dy).toInt()
                            wm?.updateViewLayout(c.view, c.params)
                        }
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    handler.removeCallbacks(stop)
                    if (moved) savePosition(c) else toggleEdit()
                    true
                }
                MotionEvent.ACTION_CANCEL -> {
                    handler.removeCallbacks(stop)
                    true
                }
                else -> true
            }
        }
    }

    // ---------------------------------------------------------------- play mode

    private fun startPlay(c: Control) {
        c.active = false
        if (!hasValidTarget(c)) {
            toast(getString(R.string.target_not_set))
            return
        }
        val service = PSAccessibilityService.getInstance()
        if (service == null) {
            toastNoService()
            return
        }
        c.active = true
        if (c.isStick) {
            c.stickDownX = c.downRawX
            c.stickDownY = c.downRawY
            c.knob?.translationX = 0f
            c.knob?.translationY = 0f
        } else {
            c.view.isPressed = true
        }
        service.pointerDown(c.pointerId, c.targetX.toFloat(), c.targetY.toFloat())
    }

    private fun movePlay(c: Control, rawX: Float, rawY: Float) {
        if (!c.active || !c.isStick) return
        val service = PSAccessibilityService.getInstance() ?: return
        val dx = rawX - c.stickDownX
        val dy = rawY - c.stickDownY
        val distance = hypot(dx, dy)
        val radius = dp(46f).toFloat()
        val scale = if (distance > radius) radius / distance else 1f
        val nx = dx * scale
        val ny = dy * scale
        c.knob?.translationX = nx
        c.knob?.translationY = ny
        service.pointerMove(c.pointerId, c.targetX + nx, c.targetY + ny)
    }

    private fun stopPlay(c: Control) {
        if (c.isStick) {
            c.knob?.animate()?.translationX(0f)?.translationY(0f)?.setDuration(120)?.start()
        } else {
            c.view.isPressed = false
        }
        if (!c.active) return
        c.active = false
        PSAccessibilityService.getInstance()?.pointerUp(c.pointerId)
    }

    private fun hasValidTarget(c: Control): Boolean {
        if (c.targetX == Int.MIN_VALUE || c.targetY == Int.MIN_VALUE) return false
        return !targetBlocked(c.targetX, c.targetY)
    }

    // ---------------------------------------------------------------- edit mode

    private fun showCrosshair(c: Control) {
        val marker = ImageView(this).apply {
            setImageResource(R.drawable.target_crosshair)
            isClickable = false
        }
        val params = WindowManager.LayoutParams(
            dp(48f),
            dp(48f),
            overlayType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = c.params.x + c.widthPx / 2 - dp(24f)
            y = c.params.y + c.heightPx / 2 - dp(24f)
        }
        c.crosshair = marker
        c.crosshairParams = params
        try {
            wm?.addView(marker, params)
        } catch (_: Exception) {
            // window manager busy
        }
    }

    private fun moveCrosshair(c: Control, rawX: Float, rawY: Float) {
        val params = c.crosshairParams ?: return
        params.x = (rawX - dp(24f)).toInt()
        params.y = (rawY - dp(24f)).toInt()
        c.crosshair?.let { wm?.updateViewLayout(it, params) }
    }

    private fun commitTarget(c: Control) {
        val params = c.crosshairParams ?: return
        val tx = params.x + dp(24f)
        val ty = params.y + dp(24f)
        if (tx < 0 || ty < 0 || tx > screen.x || ty > screen.y) {
            toast(getString(R.string.target_invalid))
            return
        }
        if (targetBlocked(tx, ty)) {
            toast(getString(R.string.target_blocked))
            return
        }
        c.targetX = tx
        c.targetY = ty
        prefs().edit().putInt("${c.key}_tx", tx).putInt("${c.key}_ty", ty).apply()
        toast(getString(R.string.target_set))
    }

    private fun hideCrosshair(c: Control) {
        c.crosshair?.let {
            try {
                wm?.removeView(it)
            } catch (_: Exception) {
                // already gone
            }
        }
        c.crosshair = null
        c.crosshairParams = null
        c.aiming = false
    }

    private fun targetBlocked(tx: Int, ty: Int): Boolean {
        for (c in controls) {
            val left = c.params.x
            val top = c.params.y
            if (tx >= left && tx <= left + c.widthPx && ty >= top && ty <= top + c.heightPx) {
                return true
            }
        }
        return false
    }

    private fun toggleEdit() {
        editMode = !editMode
        for (c in controls) {
            hideCrosshair(c)
            c.active = false
        }
        PSAccessibilityService.getInstance()?.releaseAll()
        updateHandleAppearance()
        toast(if (editMode) getString(R.string.edit_mode_on) else getString(R.string.edit_mode_off))
    }

    private fun updateHandleAppearance() {
        handleView?.backgroundTintList = ColorStateList.valueOf(
            if (editMode) Color.parseColor("#FFB300") else Color.parseColor("#33FFFFFF")
        )
        handleView?.alpha = if (editMode) 1f else 0.8f
    }

    // ---------------------------------------------------------------- persistence

    private fun prefs() = getSharedPreferences(PREFS_LAYOUT, Context.MODE_PRIVATE)

    private fun savePosition(c: Control) {
        prefs().edit()
            .putInt("${c.key}_x", c.params.x)
            .putInt("${c.key}_y", c.params.y)
            .apply()
    }

    private fun setActive(active: Boolean) {
        getSharedPreferences(PREFS_FLAGS, Context.MODE_PRIVATE)
            .edit()
            .putBoolean("overlay_active", active)
            .apply()
    }

    // ---------------------------------------------------------------- helpers

    private fun computeScreen(): Point {
        val manager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = manager.currentWindowMetrics.bounds
            Point(bounds.width(), bounds.height())
        } else {
            val point = Point()
            @Suppress("DEPRECATION")
            manager.defaultDisplay.getRealSize(point)
            point
        }
    }

    @Suppress("DEPRECATION")
    private fun overlayType(): Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            WindowManager.LayoutParams.TYPE_PHONE
        }

    private fun dp(value: Float): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value, resources.displayMetrics).toInt()

    private fun toast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }

    private fun toastNoService() {
        if (warnedNoService) return
        warnedNoService = true
        toast(getString(R.string.service_not_ready))
    }

    // ---------------------------------------------------------------- notification

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.app_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.notif_channel_desc)
            }
            val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(): Notification {
        val editPending = PendingIntent.getService(
            this, 1,
            Intent(this, FloatingControllerService::class.java).setAction(ACTION_TOGGLE_EDIT),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stopPending = PendingIntent.getService(
            this, 2,
            Intent(this, FloatingControllerService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val openPending = PendingIntent.getActivity(
            this, 3,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(getString(R.string.notif_text))
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentIntent(openPending)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .addAction(android.R.drawable.ic_menu_edit, getString(R.string.notif_edit), editPending)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, getString(R.string.notif_stop), stopPending)
            .build()
    }

    // ---------------------------------------------------------------- lifecycle

    override fun onDestroy() {
        PSAccessibilityService.getInstance()?.releaseAll()
        handler.removeCallbacksAndMessages(null)
        for (c in controls) {
            hideCrosshair(c)
            try {
                wm?.removeView(c.view)
            } catch (_: Exception) {
                // already detached
            }
        }
        controls.clear()
        overlayShown = false
        editMode = false
        setActive(false)
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
