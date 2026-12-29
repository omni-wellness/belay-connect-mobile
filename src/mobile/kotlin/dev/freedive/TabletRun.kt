package dev.freedive

import android.app.KeyguardManager
import android.content.Context
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo as Node
import org.json.JSONArray

private val Node.key get() = viewIdResourceName?.substringAfterLast('/').orEmpty()
private val Node.words get() = text?.toString().orEmpty().ifBlank { contentDescription?.toString().orEmpty() }
private fun Node.empty() = text.isNullOrEmpty() || (isShowingHintText &&
    !hintText.isNullOrEmpty() && text.toString() == hintText.toString())
private fun Node.matches(selector: String): Boolean {
    val term = selector.substringAfter(':')
    return term.isNotEmpty() && when (selector.substringBefore(':')) {
        "id", "hold" -> key == term
        "text" -> words == term
        else -> false
    }
}

/** Interpret a reviewed workflow using fresh Android controls. No arbitrary code, coordinates or raw screen output. */
internal class TabletRun(
    private val context: Context, private val access: ScreenAccess, private val offer: Review
) {
    private enum class Phase { OPEN, STEP, READ_BACK, COMMIT, DONE }
    private var phase = Phase.OPEN
    private var index = 0
    private var typed = 0
    private var committing = false
    private var window = -1
    private var authorizedStep = -1
    private val guards = mutableListOf<Instruction>()
    private val main = Handler(Looper.getMainLooper())
    private val deadline = SystemClock.elapsedRealtime() + 30000
    val job = offer.job

    fun start() {
        access.showStop { stop() }
        later(400)
    }

    private fun later(delay: Long = 200) {
        main.postDelayed({
            if (phase != Phase.DONE) runCatching { tick() }
                .onFailure { finish(if (committing) "unknown" else "blocked") }
        }, delay)
    }

    private fun finish(result: String, controls: String? = null) {
        if (phase == Phase.DONE) return
        phase = Phase.DONE
        runCatching { access.hideStop() }
        Desk.finished(this, result, controls)
    }

    fun stop() = finish(if (committing) "unknown" else "interrupted")

    private fun valid() = phase != Phase.DONE && access === TabletControls.active &&
        SystemClock.elapsedRealtime() < deadline &&
        !context.getSystemService(KeyguardManager::class.java).isDeviceLocked

    private fun ready(node: Node): Boolean = valid() && node.refresh() && node.isVisibleToUser &&
        node.isEnabled && !node.isPassword && node.packageName?.toString() == job.pkg &&
        access.root()?.windowId == node.windowId

    private fun advance(delay: Long = 200) {
        index++
        typed = 0
        phase = Phase.STEP
        later(delay)
    }

    private fun tick() {
        if (!valid()) return finish(if (committing) "unknown" else "blocked")
        val root = access.root()
        if (root == null || root.packageName?.toString() != job.pkg) {
            if (phase == Phase.OPEN && (root == null || root.packageName?.toString() == context.packageName)) return later()
            return stop()
        }
        if (phase == Phase.OPEN) phase = Phase.STEP
        if (window >= 0 && root.windowId != window) return stop()
        val nodes = mutableListOf<Node>()
        var count = 0
        fun scan(node: Node, depth: Int) {
            check(++count <= 1800 && depth < 60)
            if (node.packageName?.toString() != job.pkg || node.isPassword) return
            if (node.isVisibleToUser && node.isEnabled) nodes.add(node)
            for (i in 0 until node.childCount) node.getChild(i)?.let { scan(it, depth + 1) }
        }
        scan(root, 0)
        fun one(selector: String): Node? {
            val candidates = nodes.filter { it.matches(selector) }
            check(candidates.size <= 1)
            return candidates.singleOrNull()
        }
        fun guarded() = guards.all { g ->
            one(g.target)?.let { ready(it) && it.matches(g.target) && !it.isShowingHintText && g.equal(it.words) } == true
        }
        // A pressed button alone proves no outcome. Observe a new matching item on
        // the same screen, with the other identity guards intact, without pressing again.
        if (committing) {
            if (!guarded()) return finish("unknown")
            val final = job.steps.last()
            val proof = nodes.filter { it.matches(final.guard) && final.equal(it.words) }
            if (proof.isEmpty()) return later()
            val found = proof.singleOrNull() ?: return finish("unknown")
            if (!ready(found) || found.isEditable || !found.matches(final.guard) || !final.equal(found.words) ||
                !guarded()) return finish("unknown")
            return finish("submission_seen")
        }
        if (!guarded()) return stop()
        val step = job.steps.getOrNull(index) ?: return finish(if (guards.isEmpty()) "opened" else "verified")
        if (job.id == Hosted.activeId && authorizedStep != index &&
            step.op in setOf("tap", "dismiss", "fill", "keys", "select", "commit") &&
            (step.op != "commit" || phase == Phase.COMMIT)) {
            return Hosted.checkLive(job.id) { ok ->
                if (!ok || !valid()) stop() else {
                    authorizedStep = index
                    later(0)
                }
            }
        }
        if (step.op == "inspect") {
            // Developer-assigned view IDs and control capabilities only. No text or content descriptions.
            val fields = nodes.mapNotNull {
                if (!it.key.matches(Regex("[a-zA-Z_][a-zA-Z0-9_]{0,70}"))) null
                else it.key + when { it.isEditable -> ":field"; it.isClickable -> ":button"; else -> ":view" }
            }.distinct().take(120)
            return finish("inspected", JSONArray(fields).toString())
        }
        if (step.op == "block") {
            if (nodes.any { it.matches(step.guard) }) return finish("attention")
            if (job.steps.getOrNull(index + 1)?.let { next -> nodes.any { it.matches(next.target) } } != true)
                return later()
            return advance()
        }
        if (step.op == "dismiss" && one(step.guard) == null) {
            val next = job.steps.getOrNull(index + 1) ?: return finish("blocked")
            return if (nodes.any { it.matches(next.target) }) advance() else later()
        }
        if (step.op == "match") {
            if (guards.isEmpty()) return finish("blocked")
            val messages = nodes.filter { it.matches(step.guard) || it.matches(step.target) }
            val evidence = messages.map {
                check(ready(it) && it.matches(step.guard) != it.matches(step.target))
                Observation(it.matches(step.guard), it.words)
            }
            if (!guarded()) return finish("ambiguous")
            return finish(Match.result(step, evidence))
        }
        val node = one(step.target) ?: return later()
        if (!ready(node) || !node.matches(step.target)) return stop()
        when (step.op) {
            "visible" -> advance()
            "expect" -> {
                if (node.isShowingHintText || !step.equal(node.words)) return stop()
                window = node.windowId
                guards.add(step)
                advance()
            }
            "keys" -> {
                val current = if (node.empty()) "" else node.text?.toString().orEmpty()
                val actual = if (step.phone) current.phone() else current
                if (typed == 0 && actual.isNotEmpty()) return finish("occupied")
                if (actual != step.value.take(typed)) {
                    if (typed > 0 && actual == step.value.take(typed - 1)) return later()
                    return stop()
                }
                if (typed == step.value.length) return advance()
                window = node.windowId
                val key = step.mapping.getValue(step.value[typed].toString())
                val button = one(key) ?: return later()
                val hold = key.startsWith("hold:")
                check(ready(button) && button.matches(key) && guarded() && ready(node))
                check(if (typed == 0) node.empty() else node.text?.toString() == current)
                check(if (hold) button.isLongClickable else button.isClickable)
                check(button.performAction(if (hold) Node.ACTION_LONG_CLICK else Node.ACTION_CLICK))
                typed++
                later(160)
            }
            "fill" -> {
                if (phase == Phase.READ_BACK) {
                    if (node.isShowingHintText || !step.equal(node.text?.toString().orEmpty())) return stop()
                    return advance()
                }
                if (!node.empty()) return finish("occupied")
                check(node.isEditable && (node.maxTextLength < 0 || step.value.length <= node.maxTextLength))
                check(guarded() && ready(node) && node.empty())
                phase = Phase.READ_BACK
                check(node.performAction(Node.ACTION_SET_TEXT, Bundle().apply {
                    putCharSequence(Node.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, step.value)
                }))
                later(450)
            }
            "tap", "dismiss", "select", "commit" -> {
                if (step.op == "select" && !step.equal(node.words)) return stop()
                if (step.op == "commit" && phase != Phase.COMMIT) {
                    check(guards.isNotEmpty())
                    phase = Phase.COMMIT
                    return later(1500)
                }
                val label = node.words
                check(guarded() && ready(node) && node.isClickable && node.matches(step.target) && label == node.words)
                val verify = step.op == "commit" && step.guard.isNotEmpty()
                if (verify) {
                    // A pre-existing identical item cannot supply fresh evidence.
                    if (nodes.any { it.matches(step.guard) && step.equal(it.words) }) return finish("occupied")
                    val changed = guards.filter { it.value == step.value && one(it.target)?.isEditable == true }
                    check(changed.size == 1 && guards.any { it.value != step.value })
                    check(guarded() && ready(node) && node.matches(step.target))
                    guards.removeAll(changed.toSet())
                }
                committing = step.op == "commit"
                val clicked = node.performAction(Node.ACTION_CLICK)
                if (clicked && verify) return later(450)
                if (committing) return finish(if (clicked) "submitted" else "unknown")
                check(clicked)
                advance(450)
            }
            else -> finish("blocked")
        }
    }
}
