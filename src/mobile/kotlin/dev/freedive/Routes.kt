package dev.freedive

import android.content.Context
import org.json.JSONObject

// Device policy, separate from the workflows. Keep in sync with mobile_access.xml.
private val permitted = setOf(
    "com.samsung.android.dialer", "com.google.android.dialer", "com.google.android.apps.messaging",
    "com.spruce.messenger", "com.sec.android.app.popupcalculator", "com.google.android.calculator",
    "com.sec.android.app.clockpackage", "com.google.android.deskclock"
)

internal fun String.phone() = replace(Regex("[ ().-]"), "")
private fun String.plain() = isNotBlank() && length <= 500 &&
    none { it.isISOControl() || it.category == CharCategory.FORMAT }

internal data class Instruction(
    val op: String, val target: String, val guard: String, val value: String,
    val phone: Boolean, val mapping: Map<String, String>
) {
    fun equal(actual: String) = if (phone) actual.phone() == value else actual == value
}

internal class Request(val id: String, data: JSONObject) {
    private val plan = data.getJSONObject("plan")
    private val values = data.getJSONObject("values")
    val version = data.getString("version")
    val pkg = plan.getString("package")
    val title = plan.getString("title")
    val steps: List<Instruction>
    val commits get() = steps.lastOrNull()?.op == "commit"
    val signature get() = listOf(id, version, plan.toString(), values.toString()).joinToString("\u0000")
    val preview get() = values.keys().asSequence().map { values.getString(it) }.toList()

    init {
        require(pkg in permitted && title.plain() && title.length <= 70 && version.matches(Regex("[a-f0-9]{64}")))
        val inputs = plan.getJSONObject("inputs")
        require(inputs.keys().asSequence().toSet() == values.keys().asSequence().toSet())
        for (name in inputs.keys()) {
            val value = values.getString(name)
            require(value.plain() && when (inputs.getString(name)) {
                "phone" -> Regex("\\+[1-9][0-9]{7,14}").matches(value)
                "text" -> true
                else -> false
            })
        }
        val instructions = plan.getJSONArray("steps")
        require(instructions.length() <= 48)
        steps = (0 until instructions.length()).map { index ->
            val item = instructions.getJSONObject(index)
            val op = item.getString("op")
            val target = item.optString("target")
            val guard = item.optString("if", item.optString("after", item.optString("readback")))
            val name = item.optString("input")
            val mapping = item.optJSONObject("map") ?: item.optJSONObject("choices") ?: JSONObject()
            val entries = mapping.keys().asSequence().associateWith { mapping.getString(it) }
            require(op in setOf("visible","tap","dismiss","block","keys","fill","select","expect","match","commit","inspect"))
            if (op !in setOf("block", "inspect")) require(target.plain())
            if (op in setOf("dismiss","block","match")) require(guard.plain())
            if (op in setOf("keys","fill","select","expect","match")) require(inputs.has(name))
            if (op in setOf("match", "commit", "inspect")) require(index == instructions.length() - 1)
            if (op == "commit" && guard.isNotEmpty()) require(guard.startsWith("id:") && inputs.has(name))
            if (op == "match") require(entries.size in 1..12 && guard != target)
            if (op == "keys") require(values.getString(name).all { it.toString() in entries })
            Instruction(op, target, guard, values.optString(name), inputs.optString(name) == "phone", entries)
        }
        if (commits) require(steps.any { it.op == "expect" })
    }
}

internal fun Context.route(job: Request): LaunchableApp? {
    val apps = AppDirectory(this).entries()
    val match = apps.singleOrNull { it.packageName == job.pkg } ?: return null
    return resolveApp(match.label, apps)?.takeIf { it == match }
}
