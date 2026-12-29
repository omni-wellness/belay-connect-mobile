package dev.freedive

import android.accessibilityservice.AccessibilityService
import android.app.KeyguardManager
import android.content.Context
import android.graphics.PixelFormat
import android.view.Gravity
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Button

interface ScreenAccess {
    fun root(): AccessibilityNodeInfo?
    fun showStop(stop: () -> Unit)
    fun hideStop()
}

class TabletControls : AccessibilityService(), ScreenAccess {
    private var button: Button? = null
    override fun onServiceConnected() {
        active = this
        Desk.activity?.render()
    }

    // No event text, screenshots, keystrokes or general-purpose gestures.
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() { Desk.interrupt() }
    override fun onDestroy() {
        if (active === this) {
            active = null
            Desk.interrupt()
            Desk.activity?.render()
        }
        super.onDestroy()
    }

    override fun root() = if (getSystemService(KeyguardManager::class.java).isDeviceLocked) null
                          else rootInActiveWindow

    override fun showStop(stop: () -> Unit) {
        val layout = WindowManager.LayoutParams(
            -2, -2, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.TOP or Gravity.START }
        val view = Button(this).apply {
            text = "Stop Belay"
            setOnClickListener { stop() }
        }
        getSystemService(WindowManager::class.java).addView(view, layout)
        button = view
    }

    override fun hideStop() {
        button?.let { getSystemService(WindowManager::class.java).removeView(it) }
        button = null
    }

    companion object {
        var active: ScreenAccess? = null
    }
}
