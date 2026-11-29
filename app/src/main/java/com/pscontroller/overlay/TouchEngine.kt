package com.pscontroller.overlay

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.os.Handler
import android.os.Looper

/**
 * Single-gesture multi-touch engine.
 *
 * Android cancels any in-flight gesture the moment a new one is dispatched, so every
 * held pointer has to live inside one continuously-extended GestureDescription. Each
 * frame rebuilds the gesture: live pointers continue their stroke, new pointers start
 * a fresh stroke, released pointers end with willContinue=false. While at least one
 * pointer is held the frames keep firing every segmentMs as a keep-alive, so the touch
 * never lifts until up() is called.
 */
class TouchEngine(private val service: AccessibilityService) {

    private class Pointer(
        val id: Int,
        var x: Float,
        var y: Float,
        var endX: Float = x,
        var endY: Float = y,
        var stroke: GestureDescription.StrokeDescription? = null,
        var releasing: Boolean = false
    )

    private val handler = Handler(Looper.getMainLooper())
    private val pointers = LinkedHashMap<Int, Pointer>()
    private var dispatching = false
    private var stopped = false

    private val segmentMs = 40L
    private val maxPointers = 10

    fun down(id: Int, x: Float, y: Float) {
        if (stopped) return
        if (!pointers.containsKey(id) && pointers.size >= maxPointers) return
        pointers[id] = Pointer(id, x, y)
        frame()
    }

    fun move(id: Int, x: Float, y: Float) {
        val p = pointers[id] ?: return
        p.x = x
        p.y = y
        frame()
    }

    fun up(id: Int) {
        val p = pointers[id] ?: return
        p.releasing = true
        frame()
    }

    fun releaseAll() {
        if (pointers.isEmpty()) return
        pointers.values.forEach { it.releasing = true }
        frame()
    }

    fun shutdown() {
        stopped = true
        pointers.clear()
        handler.removeCallbacksAndMessages(null)
    }

    private fun frame() {
        if (dispatching || stopped || pointers.isEmpty()) return
        dispatching = true

        val order = ArrayList<Pointer>(pointers.size)
        val ends = ArrayList<FloatArray>(pointers.size)
        val builder = GestureDescription.Builder()
        for (p in pointers.values) {
            val willContinue = !p.releasing
            // A continued stroke MUST begin exactly where the previous segment ended,
            // otherwise the framework rejects it. So start at endX/endY (last dispatched
            // point) and line to the current position.
            val previous = p.stroke
            var stroke: GestureDescription.StrokeDescription? = null
            if (previous != null) {
                val path = Path().apply {
                    moveTo(p.endX, p.endY)
                    if (p.x != p.endX || p.y != p.endY) lineTo(p.x, p.y)
                }
                stroke = try {
                    previous.continueStroke(path, 0L, segmentMs, willContinue)
                } catch (_: Exception) {
                    null
                }
            }
            val finalStroke = stroke ?: GestureDescription.StrokeDescription(
                Path().apply { moveTo(p.x, p.y) },
                0L,
                segmentMs,
                willContinue
            )
            builder.addStroke(finalStroke)
            order.add(p)
            ends.add(floatArrayOf(p.x, p.y))
        }

        val gesture = builder.build()
        val accepted = service.dispatchGesture(gesture,
            object : AccessibilityService.GestureResultCallback() {
                override fun onCompleted(g: GestureDescription) {
                    dispatching = false
                    for (i in order.indices) {
                        val p = order[i]
                        // only hand the continued stroke back to the exact object still registered
                        if (pointers[p.id] === p) {
                            p.stroke = try {
                                g.getStroke(i)
                            } catch (_: Exception) {
                                null
                            }
                            p.endX = ends[i][0]
                            p.endY = ends[i][1]
                        }
                    }
                    val iterator = pointers.entries.iterator()
                    while (iterator.hasNext()) {
                        if (iterator.next().value.releasing) iterator.remove()
                    }
                    if (pointers.isNotEmpty() && !stopped) frame()
                }

                override fun onCancelled(g: GestureDescription) {
                    dispatching = false
                    pointers.clear()
                }
            }, handler)

        if (!accepted) {
            dispatching = false
            pointers.clear()
        }
    }
}
