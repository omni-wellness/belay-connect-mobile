package dev.freedive

import android.content.Context
import android.content.SharedPreferences
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import org.json.JSONObject
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

internal data class Link(val practice: String, val key: String)
internal data class Review(val job: Request, val route: LaunchableApp, val preview: Session,
                           val screen: Screen, val command: String)

/**
 * Main-thread owner. A USB preview needs a tap. Only the paired hosted channel can use a standing grant.
 * The ledger records the spent id BEFORE dispatch, never a phone number or message.
 * See formal/Tablet.tla and PROTOCOL.md for the transitions and recovery rules.
 */
internal object Desk {
    private lateinit var store: SharedPreferences
    private val main = Handler(Looper.getMainLooper())
    private val hex = Regex("[a-f0-9]{64}")
    private var pageRef = java.lang.ref.WeakReference<MobileActivity>(null)
    var activity: MobileActivity?
        get() = pageRef.get()
        set(value) { pageRef = java.lang.ref.WeakReference(value) }
    var pending: Link? = null
        private set
    var review: Review? = null
        private set
    private var running: TabletRun? = null
    private var deadline = 0L
    private var storageFailed = false
    val practice get() = store.getString("practice", null)
    private var inspection: Pair<String, String>? = null
    val followUp get() = store.getString("follow", null)
    fun state(id: String) = store.getString("job.$id", "missing")!!

    fun init(context: Context) {
        store = context.getSharedPreferences("mobile", Context.MODE_PRIVATE)
        Hosted.init(context)
    }

    private fun edit(block: SharedPreferences.Editor.() -> Unit) {
        check(!storageFailed)
        if (!store.edit().apply(block).commit()) {
            storageFailed = true
            error("Storage unavailable")
        }
    }

    private fun fingerprint(link: Link, job: Request): String {
        val payload = job.signature
        return Mac.getInstance("HmacSHA256").run {
            init(SecretKeySpec(link.key.toByteArray(), "HmacSHA256"))
            doFinal(payload.toByteArray()).joinToString("") { "%02x".format(it) }
        }
    }

    private fun expireLater() {
        deadline = SystemClock.elapsedRealtime() + Session.LIFETIME_MS
        val end = deadline
        main.postDelayed({
            if (deadline == end && (pending != null || review != null)) stop("expired")
        }, Session.LIFETIME_MS)
    }

    private fun current() = SystemClock.elapsedRealtime() < deadline
    private fun refresh() = activity?.render()
    private fun String.validPractice() = matches(Regex("[A-Za-z0-9_-]{1,48}"))

    fun receive(data: JSONObject): String {
        if (storageFailed) return "unknown"
        if (Hosted.device != null || Hosted.pairing != null) return "refused"
        if (!current() && (pending != null || review != null)) stop("expired")
        val op = data.getString("op")
        val link = Link(data.getString("practice"), data.getString("key"))
        require(link.practice.validPractice() && link.key.matches(hex))
        val linked = practice == link.practice && store.getString("key", null) == link.key
        val page = activity?.takeIf { it.ready() }
        if (op == "pair") {
            if (linked) return "linked"
            if (TabletControls.active == null) return "unsupported"
            if (practice != null || page == null) return "refused"
            if (pending != null) return if (pending == link) "pairing" else "busy"
            pending = link
            expireLater()
            refresh()
            return "pairing"
        }
        if (!linked) return "refused"
        if (op == "check") return when {
            TabletControls.active == null -> "unsupported"
            running != null -> "working"
            page == null -> "away"
            else -> "ready"
        }
        val id = data.getString("id")
        require(id.matches(hex))
        val item = review?.takeIf { it.job.id == id }
        val active = running?.takeIf { it.job.id == id }
        val saved = state(id)
        val version = data.getString("version")
        val originalVersion = store.getString("version.$id", null)
        if (originalVersion != null && originalVersion != version) return "conflict"
        val receipt = if (active != null) "working" else if (item != null) "review" else saved
        val job = Request(id, data)
        val tag = fingerprint(link, job)
        val original = store.getString("tag.$id", null)
        if (original != null && original != tag) return "conflict"
        if (op == "controls") return inspection?.takeIf { it.first == id }?.second ?: "missing"
        if (op == "status") return receipt
        if (op == "stop") {
            if (active != null) active.stop()
            else if (item != null) stop()
            else if (saved == "missing") edit { putString("job.$id", "stopped") }
            return state(id)
        }
        require(op == "submit")
        if (saved != "missing") return receipt
        if (running != null || review != null || followUp != null) return "busy"
        if (page == null) return "away"
        if (TabletControls.active == null) return "unsupported"
        val route = page.route(job) ?: return "unavailable"
        val preview = Session()
        val screen = Screen(0, emptyList())
        val command = "Launch app " + route.label
        if (preview.previewApp(command, screen, route) == null) return "unavailable"
        // A process loss during review discards the content and consumes the offer.
        edit {
            putString("version.$id", version)
            putString("tag.$id", tag)
            putString("job.$id", "expired")
        }
        inspection = null
        review = Review(job, route, preview, screen, command)
        expireLater()
        refresh()
        return "review"
    }

    fun pair(link: Link) {
        if (pending !== link || !current() || activity?.ready() != true) return
        pending = null
        edit {
            putString("practice", link.practice)
            putString("key", link.key)
        }
        refresh()
    }

    fun stop(result: String = "stopped") {
        pending = null
        val old = review
        review = null
        old?.preview?.cancel()
        if (old != null) edit { putString("job.${old.job.id}", result) }
        refresh()
    }

    fun disconnect() {
        inspection = null
        interrupt()
        stop()
        edit {
            remove("practice")
            remove("key")
            remove("follow")
        }
        refresh()
    }

    fun hosted(data: JSONObject): Boolean {
        val page = activity ?: return false
        val id = data.getString("id")
        if (storageFailed || id != Hosted.activeId || !Hosted.enabled || state(id) != "missing" ||
            pending != null || running != null || review != null || followUp != null || !page.ready()) return false
        val job = Request(id, data)
        require(job.steps.none { it.op == "inspect" })
        val route = page.route(job) ?: return false
        val preview = Session()
        val screen = Screen(0, emptyList())
        val command = "Launch app " + route.label
        if (preview.previewApp(command, screen, route) == null) return false
        val offer = Review(job, route, preview, screen, command)
        // A missing decision after a restart is an unknown outcome. Do not replay.
        edit { putString("job.$id", "unknown") }
        Hosted.launched(job.pkg)
        Hosted.checkLive(id) { allowed ->
            if (allowed && page.ready() && Hosted.activeId == id && review == null && running == null) {
                review = offer
                expireLater()
                approve(offer)
            }
            if (running?.job?.id != id) Hosted.finish(id, "interrupted")
        }
        return true
    }

    fun approve(offer: Review) {
        val page = activity ?: return
        if (review !== offer) return
        if (!current() || !page.ready()) return stop("expired")
        val job = offer.job
        if (runCatching { page.route(job) }.getOrNull() != offer.route) return stop("changed")
        val launch = offer.route.let { target ->
            val grant = offer.preview.confirm(offer.command, offer.screen) as? LaunchApp
            if (grant?.target != target) return stop("changed")
            AppDirectory(page).checkedIntent(target) ?: return stop("changed")
        }
        if (!current() || !page.ready()) return stop("expired")
        val access = TabletControls.active ?: return stop("unavailable")
        review = null
        val id = job.id
        edit { putString("job.$id", "unknown") }
        val run = TabletRun(page.applicationContext, access, offer)
        running = run
        page.note = ""
        runCatching {
            run.start()
            page.startActivity(launch)
        }.onFailure { run.stop() }
        refresh()
    }

    fun interrupt() {
        running?.stop()
    }

    fun finished(run: TabletRun, result: String, controls: String? = null) {
        if (running !== run) return
        running = null
        val id = run.job.id
        if (controls != null) inspection = id to controls
        edit {
            putString("job.$id", result)
            if (result == "submitted" && id != Hosted.activeId) putString("follow", id)
        }
        activity?.note = result
        Hosted.finish(id, result)
        refresh()
    }

    fun conclude(id: String, result: String) {
        if (activity?.ready() != true || id != followUp) return
        val choices = setOf("reported_done", "not_done", "follow_up")
        require(result in choices || result == "unknown")
        edit {
            putString("job.$id", result)
            remove("follow")
        }
        activity?.note = result
        refresh()
    }

}
