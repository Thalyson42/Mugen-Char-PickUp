package com.mugena.select.core

/**
 * One character line of select.def: `name, stage, key=value, key=value ; comment`.
 * Everything the app does not edit (unknown parameters, the trailing comment, the indentation) is kept.
 */
class CharLine(
    val name: String,
    /** Second field when it is not a `key=value` pair: a stage path, or `random`. */
    val stage: String?,
    /** `key=value` parameters in file order (music, order, includestage...). A pair with an empty key is an unknown raw field. */
    val params: List<Pair<String, String>>,
    private val indent: String = "",
    private val comment: String = "",
) {
    val music: String? get() = param("music")
    val order: Int? get() = param("order")?.toIntOrNull()

    fun param(key: String): String? = params.firstOrNull { it.first.equals(key, ignoreCase = true) }?.second

    fun withStage(value: String?): CharLine = CharLine(name, value?.trim()?.ifEmpty { null }, params, indent, comment)

    /** Sets (or removes, when [value] is null) a `key=value` parameter. */
    fun withParam(key: String, value: String?): CharLine {
        val out = params.filter { !it.first.equals(key, ignoreCase = true) }.toMutableList()
        val old = params.indexOfFirst { it.first.equals(key, ignoreCase = true) }
        if (value != null) {
            val pair = (if (old >= 0) params[old].first else key) to value.trim()
            if (old >= 0) out.add(minOf(old, out.size), pair) else out.add(pair)
        }
        return CharLine(name, stage, out, indent, comment)
    }

    fun render(): String {
        val parts = ArrayList<String>()
        parts.add(name)
        // MugenA always reads the 2nd field as the stage, so a line with parameters needs one.
        if (stage != null) parts.add(stage) else if (params.isNotEmpty()) parts.add("random")
        for ((k, v) in params) parts.add(if (k.isEmpty()) v else "$k=$v")
        val body = parts.joinToString(", ")
        return indent + body + (if (comment.isNotEmpty()) " $comment" else "")
    }

    companion object {
        fun parse(line: String): CharLine? {
            val indent = line.takeWhile { it == ' ' || it == '\t' }
            val semi = line.indexOf(';')
            val code = (if (semi >= 0) line.substring(0, semi) else line).trim()
            val comment = if (semi >= 0) line.substring(semi).trim() else ""
            if (code.isEmpty()) return null
            val tokens = code.split(',').map { it.trim() }
            val name = tokens[0]
            if (name.isEmpty()) return null
            var stage: String? = null
            val params = ArrayList<Pair<String, String>>()
            for ((i, t) in tokens.withIndex().drop(1)) {
                val eq = t.indexOf('=')
                when {
                    t.isEmpty() -> {}
                    eq > 0 -> params.add(t.substring(0, eq).trim() to t.substring(eq + 1).trim())
                    i == 1 && stage == null -> stage = t
                    else -> params.add("" to t)
                }
            }
            return CharLine(name, stage, params, indent, comment)
        }
    }
}
