package dev.freedive

/** Ordered visible evidence only. A partial history never proves absence outside the current window. */
internal class Observation(val outgoing: Boolean, val value: String)

internal object Match {
    fun result(step: Instruction, evidence: List<Observation>): String {
        require(step.op == "match")
        val anchor = evidence.indexOfLast { it.outgoing }
        if (anchor < 0 || !step.equal(evidence[anchor].value) ||
            evidence.count { it.outgoing && step.equal(it.value) } != 1) return "ambiguous"
        if (anchor == evidence.lastIndex) return "waiting"
        if (anchor + 1 != evidence.lastIndex) return "ambiguous"
        val choice = step.mapping.keys.indexOf(evidence.last().value)
        return if (choice == -1) "ambiguous" else "option_$choice"
    }
}
