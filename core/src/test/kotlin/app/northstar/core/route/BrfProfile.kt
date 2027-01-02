package app.northstar.core.route

/**
 * Calculates with a BRouter profile (.brf) the way BRouter does, as far as Northstar's own profiles need it: enough to
 * test what a road costs instead of how the text looks. Prefix notation: `add a b`, `if a then b else c`,
 * `switch a b c`; `key=v1|v2` asks for a tag, `key=` for a missing one. Anything unknown fails.
 */
class BrfProfile(text: String) {
    private val sections = HashMap<String, MutableList<String>>()

    init {
        var current: MutableList<String>? = null
        for (line in text.lines()) {
            val l = line.substringBefore('#').trim()
            if (l.startsWith("---model:")) continue // knows the shape of a road, which costs nothing here
            if (l.startsWith("---context:")) current = sections.getOrPut(l.removePrefix("---context:")) { mutableListOf() }
            else if (l.isNotEmpty()) requireNotNull(current) { "text before the first context: $l" } += l.split(Regex("\\s+")).filter { it != "(" && it != ")" }
        }
    }

    /** All variables of [context] ("way" or "node") for something with [tags]. */
    fun values(context: String, tags: Map<String, String>): Map<String, Double> {
        val vars = HashMap<String, Double>()
        if (context != "global") vars += values("global", emptyMap())
        val run = Run(sections.getValue(context), tags, vars)
        while (!run.atEnd) run.assign()
        return vars
    }

    fun wayCost(vararg tags: String): Double = values("way", parse(tags)).getValue("costfactor")
    fun nodeCost(vararg tags: String): Double = values("node", parse(tags)).getValue("initialcost")
    private fun parse(tags: Array<out String>) = tags.associate { it.substringBefore('=') to it.substringAfter('=') }

    private class Run(private val tokens: List<String>, private val tags: Map<String, String>, private val vars: MutableMap<String, Double>) {
        private var at = 0
        val atEnd get() = at >= tokens.size
        private fun next() = tokens[at++]
        private fun word(w: String) = next().let { require(it == w) { "'$w' expected, found '$it'" } }

        fun assign() {
            word("assign")
            val name = next()
            if (tokens[at] == "=") at++
            vars[name] = eval()
        }

        private fun num(b: Boolean) = if (b) 1.0 else 0.0

        /** All parts are read, also those that don't count: the position in the text has to move on. */
        private fun eval(): Double {
            val t = next()
            return when (t) {
                "if" -> { val c = eval(); word("then"); val a = eval(); word("else"); val b = eval(); if (c != 0.0) a else b }
                "switch" -> { val c = eval(); val a = eval(); val b = eval(); if (c != 0.0) a else b }
                "or" -> { val a = eval(); val b = eval(); num(a != 0.0 || b != 0.0) }
                "and" -> { val a = eval(); val b = eval(); num(a != 0.0 && b != 0.0) }
                "not" -> num(eval() == 0.0)
                "add" -> eval() + eval()
                "multiply" -> eval() * eval()
                "greater" -> { val a = eval(); val b = eval(); num(a > b) }
                "true" -> 1.0
                "false" -> 0.0
                else -> if ('=' in t) {
                    val have = tags[t.substringBefore('=')]; val asked = t.substringAfter('=')
                    num(if (asked.isEmpty()) have == null else have != null && have in asked.split('|'))
                } else t.toDoubleOrNull() ?: requireNotNull(vars[t]) { "unknown word '$t'" }
            }
        }
    }
}
