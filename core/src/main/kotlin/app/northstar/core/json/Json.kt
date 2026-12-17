package app.northstar.core.json

/**
 * A small JSON reader for answers of routing and address services (network data: not trusted). Objects become
 * [Map], arrays [List], numbers [Double], plus [String], [Boolean] and null. Nesting depth and size are limited;
 * anything malformed throws [IllegalArgumentException].
 */
object Json {
    const val MAX_DEPTH = 64
    const val MAX_CHARS = 20_000_000

    fun parse(text: String): Any? {
        require(text.length <= MAX_CHARS) { "JSON too large" }
        val r = Reader(text)
        val v = try { r.value(0) } catch (e: IndexOutOfBoundsException) { throw IllegalArgumentException("JSON cut off", e) }
        r.ws()
        require(r.i == text.length) { "unexpected text after JSON at ${r.i}" }
        return v
    }

    private class Reader(val s: String) {
        var i = 0

        fun ws() { while (i < s.length && (s[i] == ' ' || s[i] == '\n' || s[i] == '\r' || s[i] == '\t')) i++ }

        fun value(depth: Int): Any? {
            require(depth <= MAX_DEPTH) { "JSON nested too deep" }
            ws()
            require(i < s.length) { "JSON cut off" }
            return when (val c = s[i]) {
                '{' -> obj(depth)
                '[' -> array(depth)
                '"' -> string()
                't' -> word("true", true)
                'f' -> word("false", false)
                'n' -> word("null", null)
                else -> if (c == '-' || c in '0'..'9') number() else throw IllegalArgumentException("unexpected '$c' at $i")
            }
        }

        private fun word(w: String, v: Any?): Any? {
            require(s.startsWith(w, i)) { "unexpected text at $i" }
            i += w.length
            return v
        }

        private fun obj(depth: Int): Map<String, Any?> {
            i++ // {
            val out = LinkedHashMap<String, Any?>()
            ws()
            if (s[i] == '}') { i++; return out }
            while (true) {
                ws()
                require(s[i] == '"') { "expected key at $i" }
                val k = string()
                ws()
                require(s[i] == ':') { "expected ':' at $i" }
                i++
                out[k] = value(depth + 1)
                ws()
                when (s[i++]) {
                    ',' -> continue
                    '}' -> return out
                    else -> throw IllegalArgumentException("expected ',' or '}' at ${i - 1}")
                }
            }
        }

        private fun array(depth: Int): List<Any?> {
            i++ // [
            val out = ArrayList<Any?>()
            ws()
            if (s[i] == ']') { i++; return out }
            while (true) {
                out += value(depth + 1)
                ws()
                when (s[i++]) {
                    ',' -> continue
                    ']' -> return out
                    else -> throw IllegalArgumentException("expected ',' or ']' at ${i - 1}")
                }
            }
        }

        private fun string(): String {
            i++ // "
            val sb = StringBuilder()
            while (true) {
                val c = s[i++]
                when {
                    c == '"' -> return sb.toString()
                    c == '\\' -> when (val e = s[i++]) {
                        'n' -> sb.append('\n'); 't' -> sb.append('\t'); 'r' -> sb.append('\r')
                        'b' -> sb.append('\b'); 'f' -> sb.append('\u000c')
                        'u' -> {
                            val hex = s.substring(i, i + 4)
                            sb.append(hex.toIntOrNull(16)?.toChar() ?: throw IllegalArgumentException("bad \\u escape at $i"))
                            i += 4
                        }
                        '"', '\\', '/' -> sb.append(e)
                        else -> throw IllegalArgumentException("bad escape at ${i - 1}")
                    }
                    else -> sb.append(c)
                }
            }
        }

        private fun number(): Double {
            val start = i
            if (s[i] == '-') i++
            while (i < s.length && (s[i] in '0'..'9' || s[i] == '.' || s[i] == 'e' || s[i] == 'E' || s[i] == '+' || s[i] == '-')) i++
            return s.substring(start, i).toDoubleOrNull() ?: throw IllegalArgumentException("bad number at $start")
        }
    }
}

/** Helpers to read parsed [Json] without casts all over: wrong types give null. */
fun Any?.obj(key: String): Map<*, *>? = (this as? Map<*, *>)?.get(key) as? Map<*, *>
fun Any?.arr(key: String): List<*>? = (this as? Map<*, *>)?.get(key) as? List<*>
fun Any?.str(key: String): String? = (this as? Map<*, *>)?.get(key) as? String
fun Any?.num(key: String): Double? = ((this as? Map<*, *>)?.get(key) as? Double)?.takeIf { it.isFinite() }
