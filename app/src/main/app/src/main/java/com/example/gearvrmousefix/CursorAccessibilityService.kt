package com.example.gearvrmousefix

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Color
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent

class CursorAccessibilityService : AccessibilityService() {

    companion object {
        var instance: CursorAccessibilityService? = null
    }

    private lateinit var windowManager: WindowManager
    private lateinit var cursorView: View
    private lateinit var params: WindowManager.LayoutParams

    var cursorX = 500f
    var cursorY = 1000f

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this

        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        val dm = resources.displayMetrics
        cursorX = dm.widthPixels / 2f
        cursorY = dm.heightPixels / 2f

        cursorView = View(this).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.WHITE)
                setStroke(4, Color.BLACK)
            }
        }

        val size = 36
        params = WindowManager.LayoutParams(
            size, size,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = cursorX.toInt()
            y = cursorY.toInt()
        }

        windowManager.addView(cursorView, params)
    }

    fun moveBy(dx: Float, dy: Float) {
        val dm = resources.displayMetrics
        cursorX = (cursorX + dx).coerceIn(0f, dm.widthPixels.toFloat())
        cursorY = (cursorY + dy).coerceIn(0f, dm.heightPixels.toFloat())
        cursorView.post {
            params.x = cursorX.toInt()
            params.y = cursorY.toInt()
            windowManager.updateViewLayout(cursorView, params)
        }
    }

    fun tap() {
        val path = Path().apply { moveTo(cursorX, cursorY) }
        val stroke = GestureDescription.StrokeDescription(path, 0, 50)
        dispatchGesture(GestureDescription.Builder().addStroke(stroke).build(), null, null)
    }

    fun pressBack() {
        performGlobalAction(GLOBAL_ACTION_BACK)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}

    override fun onDestroy() {
        super.onDestroy()
        if (::cursorView.isInitialized) windowManager.removeView(cursorView)
        instance = null
    }
}
