package com.mugena.select.core

/** How to find the files of a character from its select.def line. */
object CharFiles {

    /**
     * Path of the character .def relative to the `chars/` folder, as the game would read it.
     * "kfm" -> "kfm/kfm.def"; "ryu/ryu_alt.def" -> same; "chars/kfm/kfm.def" -> "kfm/kfm.def".
     */
    fun defPath(entry: String): String? {
        var e = entry.substringBefore(',').trim().replace('\\', '/').trimStart('/')
        if (e.isEmpty()) return null
        if (e.lowercase().startsWith("chars/")) e = e.substring(6)
        if (e.isEmpty()) return null
        return if (e.endsWith(".def", ignoreCase = true)) e else "$e/${e.substringAfterLast('/')}.def"
    }

    /** Value of `sprite =` in the [Files] section of a .def. */
    fun spriteFile(defText: String): String? {
        var inFiles = false
        for (raw in defText.lines()) {
            val line = raw.substringBefore(';').trim()
            if (line.startsWith("[")) {
                inFiles = line.substringBefore(']').removePrefix("[").trim().equals("files", ignoreCase = true)
                continue
            }
            if (!inFiles) continue
            val eq = line.indexOf('=')
            if (eq < 0) continue
            if (line.substring(0, eq).trim().equals("sprite", ignoreCase = true)) {
                val v = line.substring(eq + 1).trim().trim('"').replace('\\', '/')
                return v.ifEmpty { null }
            }
        }
        return null
    }

    /** Folder part of a select.def entry ("ryu/ryu_alt.def" -> "ryu"; "kfm" -> "kfm"). */
    fun folderOf(entry: String): String = SelectDef.displayName(entry)

    /**
     * True for the .def of a real character: it has a [Files] section with the sprite file and at least one of
     * cns/st/cmd/anim. Stage, storyboard and motif .def files do not.
     */
    fun isCharacterDef(defText: String): Boolean {
        val files = Ini.parse(defText).firstOrNull { it.name.equals("Files", ignoreCase = true) } ?: return false
        fun has(k: String) = !files[k].isNullOrBlank()
        return has("sprite") && (has("cns") || has("st") || has("cmd") || has("anim"))
    }

    /**
     * Picks the .def of a character folder: the one named like the folder; if there is none, the first (alphabetical)
     * .def inside the folder that is a real character ([isCharacterDef]). [files] are the names inside the folder and
     * [read] gives the text of one of them. Null when the folder has no character .def.
     */
    fun pickDef(folder: String, files: List<String>, read: (String) -> String?): String? {
        val defs = files.filter { it.endsWith(".def", ignoreCase = true) }.sortedBy { it.lowercase() }
        defs.firstOrNull { it.equals("$folder.def", ignoreCase = true) }?.let { return it }
        return defs.firstOrNull { name -> read(name)?.let(::isCharacterDef) == true }
    }
}
