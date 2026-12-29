package dev.freedive

import android.accessibilityservice.AccessibilityServiceInfo
import android.app.ActivityManager
import android.app.UiAutomation
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo as Node
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Test

/** Physical tablet only. No click path to Call, Send, pairing a phone or permission dialogs. */
class TabletJourney {
    private val runner = InstrumentationRegistry.getInstrumentation()
    private val context = runner.targetContext
    private val ui = runner.getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES)
    private val number = "+12025550164"
    private val phone = "com.samsung.android.dialer"
    private val messages = "com.google.android.apps.messaging"
    private val mobile = context.packageName

    private fun signal(step: String) {
        runner.sendStatus(2, Bundle().apply { putString("tablet", step) })
    }

    private fun waitFor(label: String, seconds: Int = 60, test: () -> Boolean) {
        val end = SystemClock.elapsedRealtime() + seconds * 1000
        while (SystemClock.elapsedRealtime() < end) {
            if (test()) return
            SystemClock.sleep(160)
        }
        error("Did not observe $label")
    }

    private fun launch() {
        val launch = requireNotNull(context.packageManager.getLaunchIntentForPackage(mobile))
        check(launch.hasCategory(Intent.CATEGORY_LAUNCHER))
        context.startActivity(launch)
        waitFor("tablet app") { ui.rootInActiveWindow?.packageName?.toString() == mobile }
        val task = context.getSystemService(ActivityManager::class.java).appTasks
            .single { it.taskInfo.baseIntent.component == launch.component }
        check(task.taskInfo.baseIntent.flags and Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS == 0)
        SystemClock.sleep(400)
    }

    private fun find(label: String): Node? {
        val root = ui.rootInActiveWindow ?: return null
        if (root.packageName?.toString() != mobile) return null
        return root.findAccessibilityNodeInfosByText(label).singleOrNull { it.text?.toString() == label }
    }

    private fun press(label: String, vararg expected: String) {
        waitFor(label) { find(label) != null && expected.all { find(it) != null } }
        val button = requireNotNull(find(label))
        check(button.isClickable && button.performAction(Node.ACTION_CLICK))
        SystemClock.sleep(320)
    }

    private fun digits(): Node? = ui.rootInActiveWindow?.takeIf { it.packageName?.toString() == phone }
        ?.findAccessibilityNodeInfosByViewId("$phone:id/digits")?.singleOrNull()

    private fun normalized(node: Node?) = node?.text?.toString().orEmpty().replace(Regex("[ ().-]"), "")

    private fun replyEvidence() {
        val plan = org.json.JSONObject(runner.context.assets.open("read-reply.json").bufferedReader().use { it.readText() })
        val args = org.json.JSONObject().put("version", "b".repeat(64)).put("plan", plan)
            .put("values", org.json.JSONObject().put("clinic_line", "+12025550163")
                .put("number", number).put("reminder", "Test appointment A"))
        val step = Request("a".repeat(64), args).steps.last()
        val anchor = Observation(true, "Test appointment A")
        val first = Observation(false, "1")
        val second = Observation(false, "2")
        check(Match.result(step, listOf(anchor, first)) == "option_0")
        check(Match.result(step, listOf(anchor, second)) == "option_1")
        check(Match.result(step, listOf(first, anchor)) == "waiting")
        check(Match.result(step, listOf(anchor, first, second)) == "ambiguous")
        check(Match.result(step, listOf(anchor, anchor, first)) == "ambiguous")
        check(Match.result(step, listOf(anchor, Observation(false, "12"))) == "ambiguous")
        val alternative = step.copy(mapping = mapOf("yes" to "accepted", "no" to "declined"))
        check(Match.result(alternative, listOf(anchor, first)) == "ambiguous")
        check(Match.result(alternative, listOf(anchor, Observation(false, "no"))) == "option_1")
    }

    @Test fun usbJourney() {
        replyEvidence()
        signal("synthetic-reply-evidence")
        val info = ui.serviceInfo
        info.flags = info.flags or AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS
        ui.serviceInfo = info
        val temporary = object : ScreenAccess {
            override fun root() = ui.rootInActiveWindow
            // The test transport has no overlay. Exercise Stop through the actual adapter.
            override fun showStop(stop: () -> Unit) {}
            override fun hideStop() {}
        }
        runner.runOnMainSync {
            if (TabletControls.active == null) TabletControls.active = temporary
        }
        try {
            launch()
            signal(if (TabletControls.active === temporary) "instrumented" else "accessibility")
            if (find("tablet-demo") == null) press("Connect", "Connect to tablet-demo?")
            waitFor("linked") { find("tablet-demo") != null && find("Disconnect") != null }
            signal("linked")
            waitFor("stop review") { find("Open Clock") != null || find("Stop") != null }
            signal("stop-ready")
            waitFor("stopped") { find("Disconnect") != null }
            signal("stopped")
            press("Run once", "Use Calculator", "tablet-demo")
            waitFor("Calculator") { ui.rootInActiveWindow?.packageName == "com.sec.android.app.popupcalculator" }
            signal("calculator")
            SystemClock.sleep(2100)
            launch()
            signal("draft-ready")
            press("Run once", "Prepare a text", "tablet-demo", number, "Fictional check in")
            waitFor("Messages sign-in") {
                val root = ui.rootInActiveWindow
                // WebView virtual buttons are absent from Android's indexed text search.
                fun hasSignIn(n: Node): Boolean {
                    if (n.className?.toString()?.endsWith("Button") == true &&
                        listOf(n.text, n.contentDescription).any { it?.toString().equals("Sign In", true) }) return true
                    return (0 until n.childCount).any { n.getChild(it)?.let(::hasSignIn) == true }
                }
                root?.packageName == messages && hasSignIn(root)
            }
            signal("sign-in")
            SystemClock.sleep(2300)
            launch()
            for ((prefix, number) in listOf("" to number, "repeat-" to "+12025550165")) {
                signal(prefix + "dial-ready")
                press("Run once", "Prepare a call", "tablet-demo", number)
                waitFor("exact phone number", 25) { normalized(digits()) == number }
                signal(prefix + "exact-number")
                SystemClock.sleep(2300)
                val field = requireNotNull(digits())
                check(normalized(field) == number)
                if (!field.performAction(Node.ACTION_SET_TEXT, Bundle().apply {
                        putCharSequence(Node.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, "")
                    })) {
                    val root = requireNotNull(ui.rootInActiveWindow)
                    val clear = listOf("deleteButton", "delete_button", "deleteButtonContainer").flatMap {
                        root.findAccessibilityNodeInfosByViewId("$phone:id/$it")
                    }.single { it.isLongClickable }
                    check(normalized(digits()) == number && clear.performAction(Node.ACTION_LONG_CLICK))
                }
                waitFor("empty dial pad") { digits()?.let { normalized(it).isEmpty() } == true }
                signal(prefix + "cleared")
                launch()
                waitFor("ready") { find("Disconnect") != null }
            }
            signal("recorded")
        } finally {
            runner.runOnMainSync {
                if (TabletControls.active === temporary) TabletControls.active = null
            }
        }
    }
}
