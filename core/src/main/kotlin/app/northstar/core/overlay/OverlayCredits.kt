package app.northstar.core.overlay

/** Sources, licenses and gaps of the packs as paragraphs for "About". */
object OverlayCredits {
    private val SENTENCE = Regex("(?<=[.]) (?=[A-Z])")

    /** What is said about every pack once at the top, then one paragraph per pack with the rest. Nothing is left out. */
    fun paragraphs(packs: List<OverlayPack>): List<String> {
        if (packs.isEmpty()) return emptyList()
        val said = packs.map { p -> "${p.note} ${p.attribution} License: ${p.license}.".trim().split(SENTENCE).distinct() }
        val common = if (packs.size == 1) emptyList() else said[0].filter { s -> said.all { s in it } }
        val each = packs.mapIndexed { i, p ->
            (listOf("${p.region}: ${p.source}, data of ${p.dataDate}.") + (said[i] - common.toSet())).joinToString(" ")
        }
        return listOfNotNull(common.joinToString(" ").takeIf { it.isNotEmpty() }) + each
    }
}
