package dev.freedive

import android.app.Activity
import android.app.KeyguardManager
import android.content.Intent
import android.provider.Settings
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

class MobileActivity : Activity() {
    private val ink = Color.rgb(16, 48, 47)
    private val teal = Color.rgb(6, 98, 85)
    private val muted = Color.rgb(71, 96, 94)
    private val soft = Color.rgb(224, 240, 234)
    private val red = Color.rgb(156, 39, 41)
    private fun dp(n: Int) = (resources.displayMetrics.density * n).toInt()
    private lateinit var card: LinearLayout
    internal var note = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        // Keep the app reachable in Recents without showing codes or request details.
        setRecentsScreenshotEnabled(false)
    }

    override fun onResume() {
        super.onResume()
        Desk.interrupt()
        Desk.activity = this
        Hosted.schedule()
        render()
    }

    override fun onPause() {
        if (Desk.activity === this) {
            Hosted.leaveQr()
            Desk.activity = null
            Desk.stop()
        }
        super.onPause()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!hasFocus && Desk.activity === this && (Desk.review != null || Desk.pending != null)) Desk.stop()
    }

    internal fun ready() = Desk.activity === this && hasWindowFocus() && !isFinishing &&
        !getSystemService(KeyguardManager::class.java).isDeviceLocked

    private fun panel(color: Int, radius: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radius).toFloat()
    }

    private fun row(view: View, top: Int) {
        card.addView(view, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(top) })
    }

    private fun label(words: String, size: Float = 17f, color: Int = muted, bold: Boolean = false, top: Int = 12) {
        row(TextView(this).apply {
            text = words
            textSize = size
            setLineSpacing(dp(3).toFloat(), 1f)
            setTextColor(color)
            if (bold) typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        }, top)
    }

    private fun action(words: String, primary: Boolean = false, stop: Boolean = false, tap: () -> Unit) {
        row(Button(this).apply {
            text = words
            isAllCaps = false
            textSize = 17f
            minHeight = dp(52)
            setTextColor(if (primary) Color.WHITE else if (stop) red else teal)
            background = panel(if (primary) teal else if (stop) Color.rgb(255, 238, 237) else soft, 14)
            filterTouchesWhenObscured = true
            setOnClickListener { if (ready()) tap() }
        }, 12)
    }

    private fun title(words: String) = label(words, 30f, ink, true, 20)

    internal fun render() {
        val qr = Hosted.pairing
        val practice = Desk.practice
        if (Hosted.enabled || qr != null) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val link = Desk.pending
        val offer = Desk.review
        val follow = Desk.followUp
        val padding = dp(if (resources.configuration.screenWidthDp < 500) 20 else 34)
        card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = panel(Color.WHITE, 24)
            setPadding(padding, padding, padding, padding)
        }
        val heading = TextView(this).apply {
            text = "Belay Connect Mobile"
            textSize = 18f
            setTextColor(teal)
            gravity = Gravity.CENTER_VERTICAL
            typeface = Typeface.DEFAULT_BOLD
            setCompoundDrawables(getDrawable(R.drawable.belay)?.apply { setBounds(0, 0, dp(30), dp(30)) }, null, null, null)
            compoundDrawablePadding = dp(12)
        }
        row(heading, 0)
        if (practice != null && Hosted.device == null && qr == null) label(practice, 15f, muted, top = 8)
        when {
            qr != null -> {
                val offer = qr.offer
                when {
                    qr.accepted != null -> title("Checking your connection…")
                    offer != null -> {
                        title("Link this tablet?")
                        label(offer.practice, 22f, ink, true)
                        label(if (offer.shared) "Practice default" else "My account")
                        if (offer.owner.isNotBlank()) label(offer.owner)
                        label(offer.id.takeLast(8).uppercase(), 28f, teal, true)
                        label("Check that the name and number match Omni. Routines stay off until you start them.")
                        action("Link tablet", primary = true) { Hosted.acceptQr(offer) }
                    }
                    else -> {
                        title("Scan with Omni")
                        label("Open Capture in Omni or choose Scan tablet in Belay. Point the camera at this code.")
                        row(ImageView(this).apply {
                            setImageBitmap(qr.image)
                            contentDescription = "Tablet pairing QR code"
                            adjustViewBounds = true
                            maxHeight = dp(300)
                            scaleType = ImageView.ScaleType.FIT_CENTER
                        }, 8)
                        label("Valid for five minutes. Keep this screen open.")
                    }
                }
                if (qr.problem.isNotBlank()) label(qr.problem, 16f, red)
                if (qr.accepted == null) action("Cancel") { Hosted.leaveQr(); render() }
            }
            TabletControls.active == null -> {
                title(if (Hosted.device == null) "Allow tablet control" else "Tablet connected")
                Hosted.device?.let { label("Tablet " + it.takeLast(8), 18f, ink, true) }
                label("To use this tablet, turn on Belay Connect Mobile in Accessibility under Installed apps.")
                action("Open Accessibility", primary = true) {
                    startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                }
                if (Hosted.device != null) action("Disconnect tablet") { Hosted.disconnect() }
            }
            Hosted.device != null -> {
                title(if (Hosted.enabled) "Routines are on" else "Tablet connected")
                label("Tablet " + Hosted.device!!.takeLast(8), 18f, ink, true)
                label("Keep the tablet plugged in and this screen open. Your clinic’s approved tasks can open apps, send messages or start calls without asking again. The screen stays awake while routines are on.")
                if (Hosted.message.isNotEmpty()) label(Hosted.message, 16f, red, true)
                if (Hosted.enabled) action("Pause routines", stop = true) { Hosted.enable(false) }
                else {
                    action("Start routines", primary = true) { Hosted.enable(true) }
                    action("Disconnect tablet") { Hosted.disconnect() }
                }
            }
            link != null -> {
                title("Connect to ${link.practice}?")
                label("Only connect to your own clinic computer. You’ll review each request here before anything opens, calls or sends.")
                action("Connect", primary = true) { Desk.pair(link) }
                action("Cancel", stop = true) { Desk.stop() }
            }
            practice == null -> {
                title("Connect your tablet")
            }
            offer != null -> {
                val job = offer.job
                title(job.title)
                label(offer.route.label, 18f, ink, true)
                for (value in job.preview) label(value, 19f, ink)
                val touches = job.steps.filter { it.op in setOf("tap", "select", "dismiss", "commit") }
                    .joinToString(" → ") { it.target.substringAfter(':').replace('_', ' ') }
                if (touches.isNotEmpty()) label("Controls to press", 15f, muted, true)
                if (touches.isNotEmpty()) label(touches, 16f, ink)
                if (job.steps.any { it.op == "inspect" }) label("Share control names with the connected computer.")
                if (job.commits) label("This can send a message or start a call. Check the details first.", 17f, red, true)
                action(if (job.commits) "Approve and submit" else "Run once", primary = true) { Desk.approve(offer) }
                action("Stop", stop = true) { Desk.stop() }
            }
            follow != null -> {
                title("What happened?")
                label("Only the outcome you choose goes back to Belay.")
                val options = listOf("Completed" to "reported_done", "Needs follow-up" to "follow_up",
                    "Didn’t go through" to "not_done")
                for ((words, result) in options) action(words) { Desk.conclude(follow, result) }
                action("I’m not sure") { Desk.conclude(follow, "unknown") }
            }
            else -> {
                title("Ready for a request")
                label("Keep this screen open. You’ll see the details of each request before you decide.")
                val outcome = when (note) {
                    "unknown", "interrupted", "blocked" -> "Check the last attempt before trying again."
                    "opened" -> "App opened."
                    "attention" -> "The other app needs your attention."
                    "submitted" -> "Check the result in the app."
                    "" -> ""
                    else -> "Outcome recorded."
                }
                if (outcome.isNotEmpty()) label(outcome, 17f, teal, true)
                action("Disconnect") { note = ""; Desk.disconnect() }
            }
        }
        if (qr == null && Hosted.device == null && link == null && offer == null && follow == null) {
            action("Show QR code", primary = true) { Hosted.showQr() }
            label("Scan with Omni to link your account or practice.")
            if (practice != null) label("Linking pauses USB control.", 15f)
            if (Hosted.message.isNotEmpty()) label(Hosted.message, 16f, red, true)
            if (TabletControls.active != null) manualPairing()
        }
        setContentView(ScrollView(this).apply {
            isFillViewport = true
            addView(FrameLayout(context).apply {
                setPadding(dp(16), dp(40), dp(16), dp(40))
                val width = minOf(dp(552), resources.displayMetrics.widthPixels - dp(32))
                addView(card, FrameLayout.LayoutParams(width, -2, Gravity.CENTER))
            })
        })
    }

    private fun manualPairing() {
        label("Or enter a code from Belay › Automations.", 15f)
        val entry = EditText(this).apply {
            hint = "Pairing code"
            isSingleLine = true
            isSaveEnabled = false
            importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
        }
        row(entry, 8)
        action("Link clinic") { Hosted.pair(entry.text.toString()) }
    }
}
