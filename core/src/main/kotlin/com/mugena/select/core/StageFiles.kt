package com.mugena.select.core

/** What the app needs from a stage .def. */
class StageInfo(val name: String, val sprite: String?, val bgSprites: List<Pair<Int, Int>> = emptyList())

object StageFiles {
    /** Parses a stage .def; null when the text is not a stage (no [BGdef] section). */
    fun parse(defText: String): StageInfo? {
        val sections = Ini.parse(defText)
        val bg = sections.firstOrNull { it.name.equals("BGdef", ignoreCase = true) } ?: return null
        val info = sections.firstOrNull { it.name.equals("Info", ignoreCase = true) }
        val name = (info?.get("displayname") ?: info?.get("name") ?: "").trim().trim('"')
        val spr = bg["spr"]?.trim()?.trim('"')?.replace('\\', '/')?.ifEmpty { null }
        // Sprites of the normal background layers behind the fighters (layerno 0), in file order.
        val bgs = sections.filter { it.name.startsWith("BG ", ignoreCase = true) }.mapNotNull { sec ->
            if (!(sec["type"] ?: "normal").trim().equals("normal", true)) return@mapNotNull null
            if ((sec["layerno"] ?: "0").trim().toIntOrNull() != 0) return@mapNotNull null
            val parts = (sec["spriteno"] ?: return@mapNotNull null).split(',').map { it.trim() }
            val g = parts.getOrNull(0)?.toIntOrNull() ?: return@mapNotNull null
            g to (parts.getOrNull(1)?.toIntOrNull() ?: 0)
        }
        return StageInfo(name, spr, bgs)
    }

    /** Short label for a list: the stage name when known, else the file name without ".def". */
    fun label(entry: String, info: StageInfo?): String =
        info?.name?.takeIf { it.isNotEmpty() } ?: entry.substringAfterLast('/').removeSuffix(".def").removeSuffix(".DEF")
}

object MusicFiles {
    private val EXT = setOf("mp3", "ogg", "wav", "flac", "mid", "midi", "xm", "mod", "it", "s3m", "opus", "aac", "m4a", "wma")

    fun isMusic(fileName: String): Boolean = fileName.substringAfterLast('.', "").lowercase() in EXT
}
