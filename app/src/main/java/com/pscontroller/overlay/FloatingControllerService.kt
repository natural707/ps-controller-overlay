package com.pscontroller.overlay

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.os.Build
import android.os.IBinder
import android.util.DisplayMetrics
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat

class FloatingControllerService : Service() {

    private var windowManager: WindowManager? = null
    private var gamepadView: View? = null
    private var windowParams: WindowManager.LayoutParams? = null

    private var initialX = 0f
    private var initialY = 0f
    private var initialTouchX = 0f
    private var initialTouchY = 0f

    private lateinit var btnDpadUp: Button
    private lateinit var btnDpadDown: Button
    private lateinit var btnDpadLeft: Button
    private lateinit var btnDpadRight: Button
    private lateinit var btnTriangle: Button
    private lateinit var btnCircle: Button
    private lateinit var btnCross: Button
    private lateinit var btnSquare: Button
    private lateinit var btnL1: Button
    private lateinit var btnR1: Button
    private lateinit var btnL2: Button
    private lateinit var btnR2: Button
    private lateinit var leftStickKnob: View
    private lateinit var rightStickKnob: View
    private lateinit var leftStickContainer: FrameLayout
    private lateinit var rightStickContainer: FrameLayout
    private lateinit var btnOverlayHandle: ImageView

    private var leftStickActive = false
    private var rightStickActive = false
    private var leftStickStartX = 0f
    private var leftStickStartY = 0f
    private var rightStickStartX = 0f
    private var rightStickStartY = 0f

    private val MAX_STICK_RADIUS = 55f

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val notification = createNotification()
        startForeground(1, notification)
        showGamepadOverlay()
        return START_STICKY
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                "overlay_channel",
                "PS Controller Overlay",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Serviço de overlay do controle PlayStation"
            }
            val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.createNotificationChannel(channel)
        }
    }

    private fun createNotification(): Notification {
        return NotificationCompat.Builder(this, "overlay_channel")
            .setContentTitle("PS Controller Overlay")
            .setContentText("Toque para abrir configurações")
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setOngoing(true)
            .build()
    }

    private fun showGamepadOverlay() {
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager

        val inflater = LayoutInflater.from(this)
        gamepadView = inflater.inflate(R.layout.overlay_gamepad, null)

        windowParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            } else {
                WindowManager.LayoutParams.TYPE_PHONE
            },
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                or WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH
                or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 0
            y = 0
        }

        initGamepadViews()
        setupGamepadListeners()
        setupDragHandle()

        windowManager?.addView(gamepadView, windowParams)
    }

    private fun initGamepadViews() {
        gamepadView?.let { view ->
            btnDpadUp = view.findViewById(R.id.btnDpadUp)
            btnDpadDown = view.findViewById(R.id.btnDpadDown)
            btnDpadLeft = view.findViewById(R.id.btnDpadLeft)
            btnDpadRight = view.findViewById(R.id.btnDpadRight)
            btnTriangle = view.findViewById(R.id.btnTriangle)
            btnCircle = view.findViewById(R.id.btnCircle)
            btnCross = view.findViewById(R.id.btnCross)
            btnSquare = view.findViewById(R.id.btnSquare)
            btnL1 = view.findViewById(R.id.btnL1)
            btnR1 = view.findViewById(R.id.btnR1)
            btnL2 = view.findViewById(R.id.btnL2)
            btnR2 = view.findViewById(R.id.btnR2)
            leftStickKnob = view.findViewById(R.id.leftStickKnob)
            rightStickKnob = view.findViewById(R.id.rightStickKnob)
            leftStickContainer = view.findViewById(R.id.leftStickContainer)
            rightStickContainer = view.findViewById(R.id.rightStickContainer)
            btnOverlayHandle = view.findViewById(R.id.btnOverlayHandle)
        }
    }

    private fun setupGamepadListeners() {
        // D-Pad
        setButtonTouchListener(btnDpadUp) { performTouch(0, 0) } // Up
        setButtonTouchListener(btnDpadDown) { performTouch(0, 1) } // Down
        setButtonTouchListener(btnDpadLeft) { performTouch(0, 2) } // Left
        setButtonTouchListener(btnDpadRight) { performTouch(0, 3) } // Right

        // Action Buttons
        setButtonTouchListener(btnTriangle) { performTouch(1, 0) } // Triangle
        setButtonTouchListener(btnCircle) { performTouch(1, 1) } // Circle
        setButtonTouchListener(btnCross) { performTouch(1, 2) } // Cross
        setButtonTouchListener(btnSquare) { performTouch(1, 3) } // Square

        // Shoulder Buttons
        setButtonTouchListener(btnL1) { performTouch(2, 0) } // L1
        setButtonTouchListener(btnR1) { performTouch(2, 1) } // R1
        setButtonTouchListener(btnL2) { performTouch(2, 2) } // L2
        setButtonTouchListener(btnR2) { performTouch(2, 3) } // R2

        // Analog Sticks
        setupAnalogStick(leftStickContainer, leftStickKnob, true)
        setupAnalogStick(rightStickContainer, rightStickKnob, false)
    }

    private fun setButtonTouchListener(button: Button, action: (Boolean) -> Unit) {
        button.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> action(true)
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> action(false)
            }
            true
        }
    }

    private fun setupAnalogStick(container: FrameLayout, knob: View, isLeft: Boolean) {
        container.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    if (isLeft) {
                        leftStickActive = true
                        leftStickStartX = event.rawX
                        leftStickStartY = event.rawY
                    } else {
                        rightStickActive = true
                        rightStickStartX = event.rawX
                        rightStickStartY = event.rawY
                    }
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    if (isLeft && leftStickActive) {
                        updateStickPosition(knob, event.rawX - leftStickStartX, event.rawY - leftStickStartY, true)
                    } else if (!isLeft && rightStickActive) {
                        updateStickPosition(knob, event.rawX - rightStickStartX, event.rawY - rightStickStartY, false)
                    }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (isLeft) {
                        leftStickActive = false
                        resetStickPosition(knob, true)
                    } else {
                        rightStickActive = false
                        resetStickPosition(knob, false)
                    }
                    true
                }
            }
        }
    }

    private fun updateStickPosition(knob: View, deltaX: Float, deltaY: Float, isLeft: Boolean) {
        val distance = Math.hypot(deltaX.toDouble(), deltaY.toDouble()).toFloat()
        val angle = Math.atan2(deltaY.toDouble(), deltaX.toDouble())

        val clampedDistance = minOf(distance, MAX_STICK_RADIUS)
        val newX = (clampedDistance * Math.cos(angle).toFloat()).toFloat()
        val newY = (clampedDistance * Math.sin(angle).toFloat()).toFloat()

        knob.x = newX
        knob.y = newY

        // Send analog stick data via accessibility
        val stickX = newX / MAX_STICK_RADIUS
        val stickY = newY / MAX_STICK_RADIUS
        if (isLeft) {
            PSAccessibilityService.getInstance()?.sendLeftStick(stickX, stickY)
        } else {
            PSAccessibilityService.getInstance()?.sendRightStick(stickX, stickY)
        }
    }

    private fun resetStickPosition(knob: View, isLeft: Boolean) {
        knob.animate().x(0f).y(0f).setDuration(100).start()
        if (isLeft) {
            PSAccessibilityService.sendLeftStick(0f, 0f)
        } else {
            PSAccessibilityService.sendRightStick(0f, 0f)
        }
    }

    private fun setupDragHandle() {
        btnOverlayHandle.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = windowParams?.x?.toFloat() ?: 0f
                    initialY = windowParams?.y?.toFloat() ?: 0f
                    initialTouchX = event.rawX
                    initialTouchY = event.rawY
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    windowParams?.x = (initialX + (event.rawX - initialTouchX)).toInt()
                    windowParams?.y = (initialY + (event.rawY - initialTouchY)).toInt()
                    windowManager?.updateViewLayout(gamepadView!!, windowParams!!)
                    true
                }
            }
        }
    }

    private fun performTouch(buttonType: Int, buttonIndex: Int, isPressed: Boolean = true) {
        PSAccessibilityService.getInstance()?.sendButtonPress(buttonType, buttonIndex, isPressed)
    }

    override fun onDestroy() {
        super.onDestroy()
        if (gamepadView != null && windowManager != null) {
            windowManager?.removeView(gamepadView)
            gamepadView = null
        }
        // Notify MainActivity via shared preference flag instead of instantiating Activity
        try {
            val prefs = getSharedPreferences("ps_overlay_prefs", Context.MODE_PRIVATE)
            prefs.edit().putBoolean("overlay_active", false).apply()
        } catch (e: Exception) {
            // Ignore
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null
}