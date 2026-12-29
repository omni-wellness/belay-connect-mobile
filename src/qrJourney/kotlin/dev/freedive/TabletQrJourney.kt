package dev.freedive

import android.app.UiAutomation
import android.graphics.Bitmap
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Test

/** Dedicated, unpaired debug installation. The signed local Belay scenario scans the rendered image. */
class TabletQrJourney {
    @Test fun linkFromSession() {
        val runner = InstrumentationRegistry.getInstrumentation()
        val context = runner.targetContext
        check(BuildConfig.DEBUG && context.packageName.endsWith(".qrtest"))
        val ui = runner.getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES)
        fun find(words: String, seconds: Int = 30): AccessibilityNodeInfo {
            val until = SystemClock.elapsedRealtime() + 1000 * seconds
            while (SystemClock.elapsedRealtime() < until) {
                val root = ui.rootInActiveWindow
                if (root?.packageName?.toString() == context.packageName) {
                    root.findAccessibilityNodeInfosByText(words).firstOrNull {
                        it.text?.toString() == words || it.contentDescription?.toString() == words
                    }?.let { return it }
                }
                SystemClock.sleep(250)
            }
            error("Missing tablet control: $words")
        }
        fun press(words: String) {
            check(find(words).performAction(AccessibilityNodeInfo.ACTION_CLICK))
        }
        context.startActivity(requireNotNull(context.packageManager.getLaunchIntentForPackage(context.packageName)))
        press("Show QR code")
        find("Tablet pairing QR code")
        val file = context.getFileStreamPath("challenge.png")
        try {
            runner.runOnMainSync {
                val qr = requireNotNull(Hosted.pairing)
                file.outputStream().use { check(qr.image.compress(Bitmap.CompressFormat.PNG, 100, it)) }
            }
            find("Link this tablet?", 105)
            find("Fictional integration clinic")
            find("Fictional Operator")
            find("My account")
            press("Link tablet")
            find("Tablet connected")
            check(!Hosted.enabled)
        } finally { file.delete() }
    }
}
