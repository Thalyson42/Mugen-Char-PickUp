package com.mugena.select.core

/** Editing of the sections of select.def other than [Characters]: [ExtraStages] and [Options]. */
object SelectSections {

    private val SECTION = Regex("""^\s*\[([^\]]*)\]""")

    /** Normalized form used to compare stage paths. */
    fun normStage(s: String): String = s.substringBefore(',').trim().replace('\\', '/').trim('/').lowercase()

    private fun nameOf(line: String): String? = SECTION.find(line)?.groupValues?.get(1)?.trim()?.lowercase()

    /** Lines [start, end) of a section's body (after its header), or null when the section is not there. */
    private fun body(lines: List<String>, name: String): IntRange? {
        val h = lines.indexOfFirst { nameOf(it) == name }
        if (h < 0) return null
        var end = lines.size
        for (i in h + 1 until lines.size) if (nameOf(lines[i]) != null) { end = i; break }
        return (h + 1) until end
    }

    /** Tail lines to append a new section to, with one blank line separating it from what comes before. */
    private fun newSection(def: SelectDef): ArrayList<String> {
        val t = ArrayList(def.tail)
        val blankBefore = if (t.isEmpty()) def.trailing.lastOrNull()?.isBlank() == true else t.last().isBlank()
        if (!blankBefore) t.add("")
        return t
    }

    private fun code(line: String) = line.substringBefore(';').trim()

    // ------------------------------------------------------------------ [ExtraStages]

    /** Stage entries of the [ExtraStages] section, as written in the file. */
    fun extraStages(def: SelectDef): List<String> {
        for (lines in listOf(def.tail, def.head)) {
            val r = body(lines, "extrastages") ?: continue
            return r.map { code(lines[it]) }.filter { it.isNotEmpty() }
        }
        return emptyList()
    }

    /** Stages named on character lines (second field), without `random`. */
    fun characterStages(def: SelectDef): List<String> =
        def.cells.filterNotNull().mapNotNull { it.charLine()?.stage }.filter { !it.equals("random", true) }.distinct()

    /** Everything select.def knows about: [ExtraStages] first, then the ones only characters use. */
    fun allStages(def: SelectDef): List<String> {
        val seen = LinkedHashMap<String, String>()
        for (s in extraStages(def) + characterStages(def)) seen.putIfAbsent(normStage(s), s.substringBefore(',').trim())
        return seen.values.toList()
    }

    /**
     * Rewrites [ExtraStages] so that it holds [stages]: entries not in the list are removed, new ones are appended,
     * comments and the order of the rest stay. The section is created at the end when missing.
     */
    fun withExtraStages(def: SelectDef, stages: List<String>): SelectDef {
        val want = stages.map { normStage(it) }.toSet()
        fun edit(lines: List<String>): List<String>? {
            val r = body(lines, "extrastages") ?: return null
            val out = ArrayList<String>(lines.subList(0, r.first))
            val have = HashSet<String>()
            var lastEntry = out.size - 1
            for (i in r) {
                val c = code(lines[i])
                if (c.isNotEmpty()) {
                    val n = normStage(c)
                    if (n !in want || !have.add(n)) continue
                    out.add(lines[i]); lastEntry = out.size - 1
                } else out.add(lines[i])
            }
            val add = stages.filter { normStage(it) !in have }.distinctBy { normStage(it) }
            out.addAll(lastEntry + 1, add.map { it.trim() })
            out.addAll(lines.subList(r.last + 1, lines.size))
            return out
        }
        edit(def.tail)?.let { return def.withParts(newTail = it) }
        edit(def.head)?.let { return def.withParts(newHead = it) }
        if (stages.isEmpty()) return def
        val t = newSection(def)
        t.add("[ExtraStages]")
        t.addAll(stages.map { it.trim() })
        return def.withParts(newTail = t)
    }

    // ------------------------------------------------------------------ [Options]

    private fun keyRe(key: String) =
        Regex("""^(\s*${Regex.escape(key)}\s*=\s*)([^;]*?)(\s*(;.*)?)$""", RegexOption.IGNORE_CASE)

    /** Integer list of an [Options] key such as `arcade.maxmatches`; null when the key is not there. */
    fun option(def: SelectDef, key: String): List<Int>? {
        val re = keyRe(key)
        for (lines in listOf(def.tail, def.head)) {
            val r = body(lines, "options") ?: continue
            for (i in r) {
                val m = re.find(lines[i]) ?: continue
                return m.groupValues[2].split(',').map { it.trim() }.filter { it.isNotEmpty() }.map { it.toIntOrNull() ?: 0 }
            }
        }
        return null
    }

    /** Writes `key = a,b,c` in [Options], replacing the old line (comment kept) or adding it (the section is created if needed). */
    fun withOption(def: SelectDef, key: String, values: List<Int>): SelectDef {
        val text = values.joinToString(",")
        val re = keyRe(key)
        fun edit(lines: List<String>): List<String>? {
            val r = body(lines, "options") ?: return null
            val out = lines.toMutableList()
            for (i in r) {
                val m = re.find(out[i]) ?: continue
                out[i] = m.groupValues[1] + text + m.groupValues[3]
                return out
            }
            var at = r.last + 1
            while (at - 1 >= r.first && out[at - 1].isBlank()) at--
            out.add(at, "$key = $text")
            return out
        }
        edit(def.tail)?.let { return def.withParts(newTail = it) }
        edit(def.head)?.let { return def.withParts(newHead = it) }
        val t = newSection(def)
        t.add("[Options]")
        t.add("$key = $text")
        return def.withParts(newTail = t)
    }
}
