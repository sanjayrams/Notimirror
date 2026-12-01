package com.notimirror.app.mirror

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.util.DisplayMetrics
import android.util.Log
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent

class TouchForwardingService : AccessibilityService() {

    companion object {
        private const val TAG = "TouchForwardingService"

        @Volatile
        var instance: TouchForwardingService? = null
            private set

        val isEnabled: Boolean
            get() = instance != null
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        Log.i(TAG, "TouchForwardingService connected")
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        super.onDestroy()
        if (instance == this) instance = null
    }

    fun performGesture(normX1: Float, normY1: Float, normX2: Float, normY2: Float, durationMs: Long) {
        try {
            val wm = getSystemService(WINDOW_SERVICE) as WindowManager
            val metrics = DisplayMetrics()
            @Suppress("DEPRECATION")
            wm.defaultDisplay.getRealMetrics(metrics)
            val w = metrics.widthPixels.toFloat().coerceAtLeast(1f)
            val h = metrics.heightPixels.toFloat().coerceAtLeast(1f)

            val x1 = (normX1.coerceIn(0.01f, 0.99f)) * w
            val y1 = (normY1.coerceIn(0.01f, 0.99f)) * h
            val x2 = (normX2.coerceIn(0.01f, 0.99f)) * w
            val y2 = (normY2.coerceIn(0.01f, 0.99f)) * h

            val path = Path().apply {
                moveTo(x1, y1)
                if (kotlin.math.abs(x2 - x1) > 4f || kotlin.math.abs(y2 - y1) > 4f) {
                    lineTo(x2, y2)
                }
            }

            val stroke = GestureDescription.StrokeDescription(path, 0L, durationMs.coerceIn(40L, 1500L))
            val gesture = GestureDescription.Builder().addStroke(stroke).build()
            dispatchGesture(gesture, null, null)
        } catch (e: Exception) {
            Log.w(TAG, "Failed dispatching gesture: ${e.message}")
        }
    }
}
