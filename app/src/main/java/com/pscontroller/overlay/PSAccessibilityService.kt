package com.pscontroller.overlay

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Context
import android.graphics.Path
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import kotlin.math.abs

class PSAccessibilityService : AccessibilityService() {

    companion object {
        private const val TAG = "PSAccessibilityService"

        // Button type constants
        const val TYPE_DPAD = 0
        const val TYPE_ACTION = 1
        const val TYPE_SHOULDER = 2

        // D-Pad indices
        const val DPAD_UP = 0
        const val DPAD_DOWN = 1
        const val DPAD_LEFT = 2
        const val DPAD_RIGHT = 3

        // Action button indices
        const val ACTION_TRIANGLE = 0
        const val ACTION_CIRCLE = 1
        const val ACTION_CROSS = 2
        const val ACTION_SQUARE = 3

        // Shoulder button indices
        const val SHOULDER_L1 = 0
        const val SHOULDER_R1 = 1
        const val SHOULDER_L2 = 2
        const val SHOULDER_R2 = 3

        private var instance: PSAccessibilityService? = null
        private var pendingGestures: MutableList<GestureTask> = mutableListOf()
        private val handler = Handler(Looper.getMainLooper())

        fun getInstance(): PSAccessibilityService? = instance
    }

    override fun onCreate() {
        super.onCreate()
        instance = this
        Log.d(TAG, "Accessibility Service Created")
    }

    override fun onDestroy() {
        instance = null
        super.onDestroy()
        Log.d(TAG, "Accessibility Service Destroyed")
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Handle accessibility events if needed
    }

    override fun onInterrupt() {
        Log.d(TAG, "Accessibility Service Interrupted")
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        Log.d(TAG, "Accessibility Service Connected")
    }

    fun sendButtonPress(buttonType: Int, buttonIndex: Int, isPressed: Boolean) {
        if (instance == null) return

        val task = GestureTask(buttonType, buttonIndex, isPressed)
        pendingGestures.add(task)
        processGestures()
    }

    fun sendLeftStick(x: Float, y: Float) {
        // Left stick emulation via gestures
        if (instance == null) return
        // Map to dpad or analog movement
        if (abs(x) > 0.3f || abs(y) > 0.3f) {
            // Simulate directional input
            val dirX = if (x > 0.3f) DPAD_RIGHT else if (x < -0.3f) DPAD_LEFT else -1
            val dirY = if (y > 0.3f) DPAD_DOWN else if (y < -0.3f) DPAD_UP else -1

            if (dirX != -1) {
                sendButtonPress(TYPE_DPAD, dirX, true)
            }
            if (dirY != -1) {
                sendButtonPress(TYPE_DPAD, dirY, true)
            }
        } else {
            // Release all dpad
            sendButtonPress(TYPE_DPAD, DPAD_UP, false)
            sendButtonPress(TYPE_DPAD, DPAD_DOWN, false)
            sendButtonPress(TYPE_DPAD, DPAD_LEFT, false)
            sendButtonPress(TYPE_DPAD, DPAD_RIGHT, false)
        }
    }

    fun sendRightStick(x: Float, y: Float) {
        // Right stick for camera/aim control
        if (instance == null) return
        // Could implement swipe gestures for camera control
    }

    private fun processGestures() {
        handler.post {
            val task = pendingGestures.firstOrNull() ?: return
            pendingGestures.removeAt(0)

            executeGesture(task)
        }
    }

    private fun executeGesture(task: GestureTask) {
        val (buttonType, buttonIndex, isPressed) = task

        when (buttonType) {
            TYPE_DPAD -> {
                // D-Pad buttons: simulate swipe in direction
                val direction = when (buttonIndex) {
                    DPAD_UP -> "UP"
                    DPAD_DOWN -> "DOWN"
                    DPAD_LEFT -> "LEFT"
                    DPAD_RIGHT -> "RIGHT"
                    else -> "CENTER"
                }

                if (isPressed) {
                    // For d-pad, we can do a quick tap gesture or long press
                    simulateTapAtDirection(direction)
                }
            }
            TYPE_ACTION -> {
                // Action buttons (Triangle, Circle, Cross, Square)
                val buttonName = when (buttonIndex) {
                    ACTION_TRIANGLE -> "Triangle"
                    ACTION_CIRCLE -> "Circle"
                    ACTION_CROSS -> "Cross"
                    ACTION_SQUARE -> "Square"
                    else -> "Unknown"
                }

                if (isPressed) {
                    simulateActionPress(buttonName)
                }
            }
            TYPE_SHOULDER -> {
                // Shoulder buttons (L1, R1, L2, R2)
                val buttonName = when (buttonIndex) {
                    SHOULDER_L1 -> "L1"
                    SHOULDER_R1 -> "R1"
                    SHOULDER_L2 -> "L2"
                    SHOULDER_R2 -> "R2"
                    else -> "Unknown"
                }

                if (isPressed) {
                    simulateShoulderPress(buttonName)
                }
            }
        }

        // Process next gesture
        processGestures()
    }

    private fun simulateTapAtDirection(direction: String) {
        // Get screen dimensions
        val display = (getSystemService(Context.WINDOW_SERVICE) as WindowManager).defaultDisplay
        val size = android.graphics.Point()
        display?.getRealSize(size)
        val screenWidth = size.x
        val screenHeight = size.y

        // Define tap regions based on direction (lower portion of screen for game controls)
        val centerX = screenWidth / 2
        val centerY = screenHeight * 3 / 4

        val (tapX, tapY) = when (direction) {
            "UP" -> centerX to (centerY - 200)
            "DOWN" -> centerX to (centerY + 200)
            "LEFT" -> (centerX - 200) to centerY
            "RIGHT" -> (centerX + 200) to centerY
            else -> centerX to centerY
        }

        val path = Path().apply {
            moveTo(tapX.toFloat(), tapY.toFloat())
        }

        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0L, 50L))
            .build()

        dispatchGesture(gesture, object : GestureResultCallback() {
            override fun onCompleted(gestureDescription: GestureDescription) {
                super.onCompleted(gestureDescription)
            }

            override fun onCancelled(gestureDescription: GestureDescription) {
                super.onCancelled(gestureDescription)
            }
        }, null)
    }

    private fun simulateActionPress(buttonName: String) {
        // Action buttons - typically on right side
        val display = (getSystemService(Context.WINDOW_SERVICE) as WindowManager).defaultDisplay
        val size = android.graphics.Point()
        display?.getRealSize(size)
        val screenWidth = size.x
        val screenHeight = size.y

        val centerX = screenWidth * 4 / 5
        val centerY = screenHeight * 3 / 4

        val (tapX, tapY) = when (buttonName) {
            "Triangle" -> centerX to (centerY - 100)
            "Circle" -> (centerX + 100) to centerY
            "Cross" -> centerX to (centerY + 100)
            "Square" -> (centerX - 100) to centerY
            else -> centerX to centerY
        }

        val path = Path().apply {
            moveTo(tapX.toFloat(), tapY.toFloat())
        }

        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0L, 50L))
            .build()

        dispatchGesture(gesture, object : GestureResultCallback() {
            override fun onCompleted(gestureDescription: GestureDescription) {
                super.onCompleted(gestureDescription)
            }
        }, null)
    }

    private fun simulateShoulderPress(buttonName: String) {
        // Shoulder buttons - top of screen
        val display = (getSystemService(Context.WINDOW_SERVICE) as WindowManager).defaultDisplay
        val size = android.graphics.Point()
        display?.getRealSize(size)
        val screenWidth = size.x
        val screenHeight = size.y

        val (tapX, tapY) = when (buttonName) {
            "L1" -> (screenWidth / 4) to (screenHeight / 6)
            "R1" -> (screenWidth * 3 / 4) to (screenHeight / 6)
            "L2" -> (screenWidth / 4) to (screenHeight / 4)
            "R2" -> (screenWidth * 3 / 4) to (screenHeight / 4)
            else -> (screenWidth / 2) to (screenHeight / 2)
        }

        val path = Path().apply {
            moveTo(tapX.toFloat(), tapY.toFloat())
        }

        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0L, 50L))
            .build()

        dispatchGesture(gesture, object : GestureResultCallback() {
            override fun onCompleted(gestureDescription: GestureDescription) {
                super.onCompleted(gestureDescription)
            }
        }, null)
    }

    private data class GestureTask(
        val buttonType: Int,
        val buttonIndex: Int,
        val isPressed: Boolean
    )
}