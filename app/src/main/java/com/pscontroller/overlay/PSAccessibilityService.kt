package com.pscontroller.overlay

import android.accessibilityservice.AccessibilityService
import android.util.Log
import android.view.accessibility.AccessibilityEvent

/**
 * Thin bridge between the floating overlay and the gesture engine. The overlay calls
 * pointerDown / pointerMove / pointerUp with a stable pointer id per control; the engine
 * combines them into one multi-touch gesture so simultaneous holds work.
 */
class PSAccessibilityService : AccessibilityService() {

    companion object {
        private const val TAG = "PSAccessibilityService"

        @Volatile
        private var instance: PSAccessibilityService? = null

        fun getInstance(): PSAccessibilityService? = instance
    }

    private var engine: TouchEngine? = null

    override fun onCreate() {
        super.onCreate()
        instance = this
        engine = TouchEngine(this)
        Log.d(TAG, "created")
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        if (engine == null) engine = TouchEngine(this)
        instance = this
        Log.d(TAG, "connected")
    }

    override fun onDestroy() {
        engine?.shutdown()
        engine = null
        instance = null
        super.onDestroy()
        Log.d(TAG, "destroyed")
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // not needed: the overlay drives gestures directly
    }

    override fun onInterrupt() {
        Log.d(TAG, "interrupted")
    }

    fun pointerDown(id: Int, x: Float, y: Float) = engine?.down(id, x, y)

    fun pointerMove(id: Int, x: Float, y: Float) = engine?.move(id, x, y)

    fun pointerUp(id: Int) = engine?.up(id)

    fun releaseAll() = engine?.releaseAll()
}
