package com.mugena.select.core

/** Useful data from the motif's (screenpack) system.def. */
data class MotifInfo(val rows: Int?, val columns: Int?, val selectFile: String?)

/** Read-only access to a game folder; relative paths with '/', case-insensitive. */
interface ReadOnlyFs {
    fun exists(path: String): Boolean
    fun readText(path: String): String?

    /** Names of the subfolders of [path] (used to find unknown screenpacks in data/). */
    fun listDirs(path: String): List<String> = emptyList()
}

data class Located(
    val selectPath: String,
    val systemDefPath: String?,
    val rows: Int?,
    val columns: Int?,
    /** The select.def/system.def came from a manual choice of the user (not from automatic detection). */
    val selectManual: Boolean = false,
    val systemManual: Boolean = false,
    /** Warnings to show to the user (e.g. a manual choice that no longer exists). */
    val warnings: List<String> = emptyList(),
)

fun parseSystemDef(text: String): MotifInfo {
    var section = ""
    var rows: Int? = null
    var cols: Int? = null
    var select: String? = null
    for (raw in text.lines()) {
        val line = raw.substringBefore(';').trim()
        if (line.isEmpty()) continue
        if (line.startsWith("[")) {
            section = line.substringBefore(']').removePrefix("[").trim().lowercase()
            continue
        }
        val eq = line.indexOf('=')
        if (eq < 0) continue
        val key = line.substring(0, eq).trim().lowercase()
        val value = line.substring(eq + 1).trim()
        when {
            section == "files" && key == "select" -> select = value.trim('"')
            section == "select info" && key == "rows" -> rows = value.toIntOrNull()
            section == "select info" && key == "columns" -> cols = value.toIntOrNull()
        }
    }
    return MotifInfo(rows, cols, select)
}

/** Reads the motif path (e.g. "data/ikemen1/system.def") from save/config.json. */
fun motifFromConfig(json: String): String? =
    Regex("\"motif\"\\s*:\\s*\"([^\"]+)\"", RegexOption.IGNORE_CASE).find(json)?.groupValues?.get(1)

/** Reads `Motif = data/ikemen1/system.def` from a config.ini or from data/mugen.cfg. */
fun motifFromIni(ini: String): String? =
    Regex("""^\s*motif\s*=\s*([^;\r\n]+)""", setOf(RegexOption.IGNORE_CASE, RegexOption.MULTILINE))
        .find(ini)?.groupValues?.get(1)?.trim()?.trim('"')?.takeIf { it.isNotEmpty() }

object Locator {
    /** Places to look for the motif's system.def, most likely first. */
    fun systemDefCandidates(fs: ReadOnlyFs): List<String> {
        val out = ArrayList<String>()
        fs.readText("save/config.json")?.let { motifFromConfig(it) }?.let { out += it }
        fs.readText("save/config.ini")?.let { motifFromIni(it) }?.let { out += it }
        fs.readText("data/mugen.cfg")?.let { motifFromIni(it) }?.let { out += it }
        out += "data/ikemen1/system.def" // default motif folder name of the engine
        out += "data/system.def" // classic M.U.G.E.N layout
        for (dir in fs.listDirs("data").sortedBy { it.lowercase() }) out += "data/$dir/system.def" // other screenpacks
        return out.map { it.replace('\\', '/').trim().trimStart('/') }.filter { it.isNotEmpty() }.distinct()
    }

    /**
     * Finds the select.def the game really uses. On Android the copy inside the motif folder
     * (e.g. data/ikemen1/select.def) is the one that counts, so it has priority.
     */
    fun locate(fs: ReadOnlyFs, selectOverride: String? = null, systemOverride: String? = null): Located? {
        val warnings = ArrayList<String>()
        fun clean(p: String?) = p?.replace('\\', '/')?.trim()?.trimStart('/')?.takeIf { it.isNotEmpty() }

        // A manual choice beats detection; if the file is gone, fall back to automatic detection.
        val manualSystem = clean(systemOverride)
        val systemOk = manualSystem?.let { fs.exists(it) } == true
        if (manualSystem != null && !systemOk) warnings += "The chosen system.def ($manualSystem) no longer exists; using automatic detection."
        val systemPath = if (systemOk) manualSystem else systemDefCandidates(fs).firstOrNull { fs.exists(it) }

        val info = systemPath?.let { fs.readText(it) }?.let { parseSystemDef(it) }
        val motifDir = systemPath?.substringBeforeLast('/', "") ?: "data"
        val selectName = (info?.selectFile ?: "select.def").replace('\\', '/')
        val candidates = listOf("$motifDir/$selectName", "data/$selectName", "data/select.def").distinct()

        val manualSelect = clean(selectOverride)
        val selectOk = manualSelect?.let { fs.exists(it) } == true
        if (manualSelect != null && !selectOk) warnings += "The chosen select.def ($manualSelect) no longer exists; using automatic detection."
        val found = (if (selectOk) manualSelect else candidates.firstOrNull { fs.exists(it) }) ?: return null
        return Located(found, systemPath, info?.rows, info?.columns, selectOk, systemOk, warnings)
    }
}
