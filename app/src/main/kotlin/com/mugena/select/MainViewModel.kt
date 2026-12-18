package com.mugena.select

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.mugena.select.core.Candidate
import com.mugena.select.core.Cell
import com.mugena.select.core.CellKind
import com.mugena.select.core.CharFiles
import com.mugena.select.core.CharLine
import com.mugena.select.core.GridOps
import com.mugena.select.core.Locator
import com.mugena.select.core.MusicFiles
import com.mugena.select.core.PngDecoder
import com.mugena.select.core.Portrait
import com.mugena.select.core.SelectDef
import com.mugena.select.core.SelectSections
import com.mugena.select.core.SffReader
import com.mugena.select.core.StageFiles
import com.mugena.select.core.isBlankCell
import com.mugena.select.saf.SafTree
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

/** Portrait (sprite 9000,0) of a character or stage: still loading, unavailable, or ready. */
sealed interface Face {
    object Loading : Face
    object Missing : Face
    class Image(val bitmap: ImageBitmap, val info: String = "") : Face
}

/** PNG inside an .sff (SFF v2, formats 10/11/12) decoded by Android. */
internal val AndroidPng = PngDecoder { bytes ->
    val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return@PngDecoder null
    val px = IntArray(bmp.width * bmp.height)
    bmp.getPixels(px, 0, bmp.width, 0, 0, bmp.width, bmp.height)
    val out = Portrait(bmp.width, bmp.height, px)
    bmp.recycle()
    out
}

data class UiState(
    val loading: Boolean = false,
    val ready: Boolean = false,
    val hasFolder: Boolean = false,
    val folderName: String = "",
    val selectPath: String = "",
    val systemPath: String = "",
    /** The file in use was picked by hand (Menu → Choose select.def / system.def). */
    val selectManual: Boolean = false,
    val systemManual: Boolean = false,
    val rows: Int = 10,
    val columns: Int = 8,
    val cells: List<Cell?> = emptyList(),
    val selected: Int? = null,
    val canUndo: Boolean = false,
    val message: String? = null,
    val error: String? = null,
    /** Changes when the portraits must be read again (new folder, new characters). */
    val portraitEpoch: Int = 0,
    /** Stages known by select.def: [ExtraStages] first, then the ones only characters use. */
    val stages: List<String> = emptyList(),
    val stageEpoch: Int = 0,
    val arcadeMatches: List<Int> = emptyList(),
    val teamMatches: List<Int> = emptyList(),
)

class MainViewModel(app: Application) : AndroidViewModel(app) {

    private class Loaded(
        val tree: SafTree,
        val selectPath: String,
        val selectNodeId: String,
        val original: String,
        val def: SelectDef,
        val charsName: String,
        val charsUri: Uri,
        val rows: Int,
        val columns: Int,
        val systemPath: String?,
        val selectManual: Boolean = false,
        val systemManual: Boolean = false,
        val warnings: List<String> = emptyList(),
    )

    private val prefs = app.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    @Volatile private var loaded: Loaded? = null
    private var def: SelectDef? = null
    private var backupDone = false
    private val undoStack = ArrayDeque<List<Cell?>>()
    private val ioLock = Mutex()

    private val faces = ConcurrentHashMap<String, Face>()
    private val stageFaces = ConcurrentHashMap<String, Face>()
    private val defCache = ConcurrentHashMap<String, String>() // character entry -> .def path ("" = none)
    private val faceGate = Semaphore(3) // at most 3 .sff files open at the same time

    @Volatile private var musicCache: List<String>? = null

    init {
        prefs.getString(KEY_TREE, null)?.let { load(Uri.parse(it)) }
    }

    fun charsFolderUri(): Uri? = loaded?.charsUri

    // ---------- character .def ----------

    /**
     * Path (from the game root) of the .def of a select.def entry, or null when the app cannot find the character.
     * The .def named like the folder wins; otherwise the first real character .def inside the folder.
     */
    private fun resolveDef(l: Loaded, entry: String): String? {
        val key = entry.lowercase()
        defCache[key]?.let { return it.ifEmpty { null } }
        val found = findDef(l, entry)
        defCache[key] = found ?: ""
        return found
    }

    private fun findDef(l: Loaded, entry: String): String? {
        val rel = CharFiles.defPath(entry) ?: return null
        val direct = "${l.charsName}/$rel"
        if (l.tree.resolveNode(direct, cached = true)?.isDir == false) return direct
        val folder = CharFiles.folderOf(entry)
        val dir = l.tree.resolveNode("${l.charsName}/$folder", cached = true)?.takeIf { it.isDir } ?: return null
        val files = l.tree.children(dir.id).filter { !it.isDir }
        val picked = CharFiles.pickDef(dir.name, files.map { it.name }) { name ->
            files.firstOrNull { it.name == name }?.let { l.tree.readNode(it.id) }
        } ?: return null
        return "${l.charsName}/${dir.name}/$picked"
    }

    // ---------- portraits ----------

    /** Immediate answer (no I/O): what is already known about this character's portrait. */
    fun peekFace(entry: String): Face = faces[entry.lowercase()] ?: Face.Loading

    /** Loads (or returns from the cache) the portrait of the character. */
    suspend fun face(entry: String): Face {
        val key = entry.lowercase()
        faces[key]?.let { return it }
        val l = loaded ?: return Face.Missing
        val result = faceGate.withPermit {
            withContext(Dispatchers.IO) { loadFace(l, entry) }
        }
        if (loaded === l) faces[key] = result // dropped if the folder changed while loading
        return result
    }

    private fun loadFace(l: Loaded, entry: String): Face {
        return try {
            val defPath = resolveDef(l, entry) ?: return Face.Missing
            val defNode = l.tree.resolveNode(defPath, cached = true)?.takeIf { !it.isDir } ?: return Face.Missing
            val defText = l.tree.readNode(defNode.id) ?: return Face.Missing
            val sprite = CharFiles.spriteFile(defText) ?: return Face.Missing
            loadSffFace(l, defPath.substringBeforeLast('/') + "/" + sprite, 192)
        } catch (e: Exception) {
            Face.Missing
        } catch (e: OutOfMemoryError) {
            Face.Missing
        }
    }

    private fun loadSffFace(l: Loaded, sffPath: String, maxSide: Int, stageDef: String? = null, wide: Boolean = false): Face {
        val sffNode = l.tree.resolveNode(sffPath, cached = true)?.takeIf { !it.isDir } ?: return Face.Missing
        val portrait = l.tree.openSource(sffNode.id)?.use { if (stageDef != null) SffReader.readStagePreview(it, stageDef, AndroidPng, wide) else SffReader.readSelectPortrait(it, AndroidPng) }
            ?: return Face.Missing
        var bmp = Bitmap.createBitmap(portrait.argb, portrait.width, portrait.height, Bitmap.Config.ARGB_8888)
        val big = maxOf(bmp.width, bmp.height)
        if (big > maxSide) { // huge portraits: shrink to save memory
            val k = maxSide.toFloat() / big
            bmp = Bitmap.createScaledBitmap(bmp, maxOf(1, (bmp.width * k).toInt()), maxOf(1, (bmp.height * k).toInt()), true)
        }
        return Face.Image(bmp.asImageBitmap(), portrait.info)
    }

    /** Character folders may have changed: forget listings and retry the ones that failed. */
    private fun refreshFaces() {
        loaded?.tree?.clearCache()
        defCache.clear()
        faces.values.removeAll { it === Face.Missing }
        stageFaces.values.removeAll { it === Face.Missing }
        musicCache = null
        _state.update { it.copy(portraitEpoch = it.portraitEpoch + 1, stageEpoch = it.stageEpoch + 1) }
    }

    // ---------- loading ----------

    fun onTreePicked(uri: Uri) {
        val changed = prefs.getString(KEY_TREE, null) != uri.toString()
        val e = prefs.edit().putString(KEY_TREE, uri.toString())
        // Manual choices are paths inside the old folder: they do not apply to another folder.
        if (changed) e.remove(KEY_SELECT).remove(KEY_SYSTEM)
        e.apply()
        load(uri)
    }

    fun reload() {
        prefs.getString(KEY_TREE, null)?.let { load(Uri.parse(it)) }
    }

    private fun load(uri: Uri) {
        _state.update { it.copy(loading = true, error = null, hasFolder = true, ready = false, selected = null) }
        viewModelScope.launch {
            try {
                val l = withContext(Dispatchers.IO) { openTree(uri) }
                loaded = l
                faces.clear()
                stageFaces.clear()
                defCache.clear()
                musicCache = null
                backupDone = false
                undoStack.clear()
                val cells = GridOps.normalize(l.def.cells, l.rows, l.columns)
                def = l.def.withCells(cells)
                _state.update {
                    it.copy(
                        loading = false, ready = true, hasFolder = true,
                        folderName = l.tree.rootId.substringAfterLast(':').substringAfterLast('/'),
                        selectPath = l.selectPath, systemPath = l.systemPath ?: "",
                        selectManual = l.selectManual, systemManual = l.systemManual,
                        message = l.warnings.joinToString(" ").ifEmpty { it.message },
                        rows = l.rows, columns = l.columns,
                        cells = cells, selected = null, canUndo = false, error = null,
                        portraitEpoch = it.portraitEpoch + 1, stageEpoch = it.stageEpoch + 1,
                        stages = SelectSections.extraStages(def!!),
                        arcadeMatches = SelectSections.option(def!!, "arcade.maxmatches").orEmpty(),
                        teamMatches = SelectSections.option(def!!, "team.maxmatches").orEmpty(),
                    )
                }
                // Characters whose folder is gone leave the list.
                val gone = withContext(Dispatchers.IO) { missingCells(l, cells) }
                if (gone.isNotEmpty()) removeMissing(cells, gone)
            } catch (e: Exception) {
                loaded = null
                def = null
                _state.update {
                    it.copy(loading = false, ready = false, error = e.message ?: e.toString())
                }
            }
        }
    }

    private fun openTree(uri: Uri): Loaded {
        val resolver = getApplication<Application>().contentResolver
        var tree = SafTree(resolver, uri)
        if (!(tree.exists("data") && tree.exists("chars"))) {
            // sometimes the user picks the parent folder: look one level down
            val sub = tree.children(tree.rootId).filter { it.isDir }.firstOrNull {
                val s = SafTree(resolver, uri, it.id)
                s.exists("data") && s.exists("chars")
            } ?: error("This folder does not look like the game root (it must contain the \"data\" and \"chars\" folders).")
            tree = SafTree(resolver, uri, sub.id)
        }
        lastTree = tree // kept before looking for the files: the manual picker needs it if the search fails
        val located = Locator.locate(tree, prefs.getString(KEY_SELECT, null), prefs.getString(KEY_SYSTEM, null))
            ?: error("Could not find select.def inside \"data\". Use Menu → Choose select.def.")
        val selectNode = tree.resolveNode(located.selectPath) ?: error("select.def not found.")
        val text = tree.readNode(selectNode.id) ?: error("Could not read select.def.")
        val parsed = SelectDef.parse(text)
        if (!parsed.hasCharactersSection) error("select.def has no [Characters] section.")
        val chars = tree.resolveNode("chars") ?: error("The chars folder was not found.")

        // The game's system.def is only read (never written): it tells the grid size.
        val rows = located.rows?.takeIf { it > 0 } ?: 10
        val cols = located.columns?.takeIf { it > 0 } ?: 8
        return Loaded(
            tree, located.selectPath, selectNode.id, text, parsed, chars.name, tree.docUri(chars.id),
            rows, cols, located.systemDefPath,
            located.selectManual, located.systemManual, located.warnings,
        )
    }

    // ---------- characters that disappeared from the folder ----------

    /** Grid positions whose character the app can no longer find in chars/. Empty if chars/ cannot be listed. */
    private fun missingCells(l: Loaded, cells: List<Cell?>): Set<Int> {
        val chars = l.tree.resolveNode(l.charsName) ?: return emptySet()
        if (l.tree.children(chars.id).isEmpty()) return emptySet() // never wipe the list because of an unreadable folder
        val out = LinkedHashSet<Int>()
        for ((i, c) in cells.withIndex()) {
            if (c == null) continue
            val missing = when (c.kind) {
                // zipped characters ("pack.zip:char.def") are not folders: never treat them as missing
                CellKind.CHAR -> c.entry?.let { !it.contains(".zip", ignoreCase = true) && resolveDef(l, it) == null } ?: false
                CellKind.SLOT -> c.members.isNotEmpty() && c.members.all { resolveDef(l, it) == null }
                else -> false
            }
            if (missing) out.add(i)
        }
        return out
    }

    private fun describe(cells: List<Cell?>, idx: Collection<Int>): String {
        val names = idx.take(5).mapNotNull { cells.getOrNull(it)?.label }.joinToString(", ")
        return names + if (idx.size > 5) " and ${idx.size - 5} more" else ""
    }

    private fun removeMissing(cells: List<Cell?>, gone: Set<Int>) {
        var out = cells
        for (i in gone) out = GridOps.remove(out, i)
        commit(out, msg = "Removed ${gone.size} missing character(s): ${describe(cells, gone)}", selected = null)
    }

    // ---------- grid interaction ----------

    fun select(index: Int) = _state.update { it.copy(selected = if (it.selected == index) null else index) }

    fun swap(from: Int, to: Int) {
        val cur = _state.value.cells
        if (from == to) return
        commit(GridOps.swap(cur, from, to), selected = to)
    }

    fun remove(index: Int) {
        val cur = _state.value.cells
        val cell = cur.getOrNull(index)
        if (cell.isBlankCell()) return
        commit(GridOps.remove(cur, index), msg = "Removed: ${cell?.label}", selected = index)
    }

    fun undo() {
        val prev = undoStack.removeLastOrNull() ?: return
        apply(prev, "Undone", null, save = true)
    }

    /** Puts a `randomselect` in the empty cell [index]. */
    fun placeRandom(index: Int) {
        val cur = _state.value.cells
        if (index !in cur.indices || !cur[index].isBlankCell()) return
        commit(GridOps.place(cur, index, Cell.randomSelect()), msg = "randomselect added", selected = index)
    }

    /** Adds the .def picked in the file picker at position [index]. */
    fun addManual(uri: Uri, index: Int) {
        val l = loaded ?: return
        val d = def ?: return
        val rel = l.tree.relativePathOf(uri)
        val prefix = l.charsName + "/"
        if (rel == null || !rel.startsWith(prefix, ignoreCase = true)) {
            say("Pick a .def file inside the ${l.charsName} folder of the game.")
            return
        }
        val entry = GridOps.entryFromRelativePath(rel.substring(prefix.length))
        if (entry == null) {
            say("Pick the .def file of the character.")
            return
        }
        val text = l.tree.readText(rel)
        if (text == null || !CharFiles.isCharacterDef(text)) {
            say("That .def file is not a character.")
            return
        }
        val cell = Cell.forEntry(entry)
        if (cell.key in d.knownKeys()) {
            say("${cell.label} is already in select.def.")
            return
        }
        val cur = _state.value.cells
        val target = if (cur.getOrNull(index).isBlankCell() && index in cur.indices) index
        else GridOps.firstBlank(cur).takeIf { it >= 0 } ?: cur.size
        refreshFaces() // the character folder may be new
        commit(GridOps.place(cur, target, cell), msg = "Added: ${cell.label}", selected = target)
    }

    /** "Update char list" button: drops the characters that left the folder, adds the new ones. */
    fun updateCharList() {
        val l = loaded ?: return
        val d = def ?: return
        _state.update { it.copy(loading = true) }
        viewModelScope.launch {
            try {
                refreshFaces() // forget old listings before looking again
                val cur = _state.value.cells
                val (found, gone) = withContext(Dispatchers.IO) { scanChars(l) to missingCells(l, cur) }
                var cells = cur
                for (i in gone) cells = GridOps.remove(cells, i)
                val known = d.withCells(cells).knownKeys()
                val result = GridOps.addMissing(cells, found, known)
                _state.update { it.copy(loading = false) }
                val parts = ArrayList<String>()
                if (gone.isNotEmpty()) parts += "${gone.size} removed (${describe(cur, gone)})"
                if (result.added.isNotEmpty()) {
                    val names = result.added.take(5).joinToString(", ") { it.folder }
                    val more = if (result.added.size > 5) " and ${result.added.size - 5} more" else ""
                    parts += "${result.added.size} added: $names$more"
                }
                if (parts.isEmpty()) {
                    say("Nothing new in ${l.charsName}.")
                } else {
                    commit(result.cells, msg = parts.joinToString("; "))
                }
            } catch (e: Exception) {
                _state.update { it.copy(loading = false, error = "Could not read the chars folder: ${e.message}") }
            }
        }
    }

    private fun scanChars(l: Loaded): List<Candidate> {
        val chars = l.tree.resolveNode("chars") ?: return emptyList()
        val out = ArrayList<Candidate>()
        for (dir in l.tree.children(chars.id).filter { it.isDir }) {
            val files = l.tree.children(dir.id).filter { !it.isDir }
            val picked = CharFiles.pickDef(dir.name, files.map { it.name }) { name ->
                files.firstOrNull { it.name == name }?.let { l.tree.readNode(it.id) }
            }
            if (picked != null) out.add(Candidate(dir.name, picked))
        }
        return out
    }

    // ---------- per-character options (stage, music, order) ----------

    fun setCharStage(index: Int, stage: String?) =
        editLine(index, if (stage == null) "Stage cleared" else "Stage: $stage") { it.withStage(stage) }

    fun setCharMusic(index: Int, music: String?) =
        editLine(index, if (music == null) "Music cleared" else "Music: $music") { it.withParam("music", music) }

    fun setCharOrder(index: Int, order: Int?) =
        editLine(index, if (order == null) "Order cleared" else "Order: $order") { it.withParam("order", order?.toString()) }

    private fun editLine(index: Int, msg: String, change: (CharLine) -> CharLine) {
        val cur = _state.value.cells
        val cell = cur.getOrNull(index) ?: return
        val line = cell.charLine()
        if (line == null) {
            say("Only single character entries can be edited here.")
            return
        }
        commit(GridOps.place(cur, index, cell.withCharLine(change(line))), msg = msg, selected = index)
    }

    /** Music files found in the game's sound folder (paths from the game root). */
    suspend fun musicFiles(): List<String> {
        musicCache?.let { return it }
        val l = loaded ?: return emptyList()
        val list = withContext(Dispatchers.IO) {
            val out = ArrayList<String>()
            fun walk(id: String, path: String, depth: Int) {
                for (n in l.tree.children(id).sortedBy { it.name.lowercase() }) {
                    if (out.size >= 2000) return
                    if (n.isDir) { if (depth < 3) walk(n.id, "$path/${n.name}", depth + 1) }
                    else if (MusicFiles.isMusic(n.name)) out.add("$path/${n.name}")
                }
            }
            l.tree.resolveNode("sound")?.takeIf { it.isDir }?.let { walk(it.id, it.name, 1) }
            out
        }
        musicCache = list
        return list
    }

    // ---------- stages ----------

    fun stagesFolderUri(): Uri? = lastTree?.let { t -> t.resolveNode("stages")?.let { t.docUri(it.id) } }

    /** [wide] = everything the camera can reach (used by the single-column list); otherwise one screen. */
    suspend fun stageFace(entry: String, wide: Boolean = false): Face {
        val key = SelectSections.normStage(entry) + if (wide) "|wide" else ""
        stageFaces[key]?.let { return it }
        val l = loaded ?: return Face.Missing
        val result = faceGate.withPermit { withContext(Dispatchers.IO) { loadStageFace(l, entry, wide) } }
        if (loaded === l) stageFaces[key] = result
        return result
    }

    fun peekStageFace(entry: String, wide: Boolean = false): Face =
        stageFaces[SelectSections.normStage(entry) + if (wide) "|wide" else ""] ?: Face.Loading

    private fun loadStageFace(l: Loaded, entry: String, wide: Boolean): Face {
        return try {
            val path = entry.replace('\\', '/').trim('/')
            val node = (l.tree.resolveNode(path, cached = true) ?: l.tree.resolveNode("stages/$path", cached = true))
                ?.takeIf { !it.isDir } ?: return Face.Missing
            val text = l.tree.readNode(node.id) ?: return Face.Missing
            val parsed = StageFiles.parse(text) ?: return Face.Missing
            val spr = parsed.sprite ?: return Face.Missing
            val dir = path.substringBeforeLast('/', "")
            val candidates = listOf(if (dir.isEmpty()) spr else "$dir/$spr", "stages/$spr", spr)
            for (c in candidates) {
                val f = loadSffFace(l, c, if (wide) 1100 else 640, text, wide)
                if (f is Face.Image) return f
            }
            Face.Missing
        } catch (e: Exception) {
            Face.Missing
        } catch (e: OutOfMemoryError) {
            Face.Missing
        }
    }

    /** "Update list": adds to select.def the stages found in the stages folder that it does not know yet. */
    fun updateStageList() {
        val l = loaded ?: return
        _state.update { it.copy(loading = true) }
        viewModelScope.launch {
            try {
                l.tree.clearCache()
                val found = withContext(Dispatchers.IO) { scanStages(l) }
                val d = def ?: return@launch
                val known = SelectSections.extraStages(d).map { SelectSections.normStage(it) }.toSet()
                val fresh = found.filter { SelectSections.normStage(it) !in known }
                _state.update { it.copy(loading = false) }
                if (fresh.isEmpty()) {
                    say("No new stages in the stages folder.")
                    return@launch
                }
                setExtraStages(SelectSections.extraStages(d) + fresh, "${fresh.size} stage(s) added")
            } catch (e: Exception) {
                _state.update { it.copy(loading = false, error = "Could not read the stages folder: ${e.message}") }
            }
        }
    }

    /** Stage .def files (up to two folder levels) of the stages folder, as "stages/…" paths. */
    private fun scanStages(l: Loaded): List<String> {
        val root = l.tree.resolveNode("stages")?.takeIf { it.isDir } ?: return emptyList()
        val out = ArrayList<String>()
        fun walk(id: String, path: String, depth: Int) {
            for (n in l.tree.children(id).sortedBy { it.name.lowercase() }) {
                if (n.isDir) {
                    if (depth < 2) walk(n.id, "$path/${n.name}", depth + 1)
                } else if (n.name.endsWith(".def", ignoreCase = true)) {
                    val text = l.tree.readNode(n.id) ?: continue
                    if (StageFiles.parse(text) != null) out.add("$path/${n.name}")
                }
            }
        }
        walk(root.id, root.name, 1)
        return out
    }

    /** Adds the stage .def picked in the file picker. */
    fun addStageManual(uri: Uri) {
        val l = loaded ?: return
        val d = def ?: return
        val rel = l.tree.relativePathOf(uri)
        if (rel == null) {
            say("Pick a stage .def file inside the game folder.")
            return
        }
        val text = if (rel.endsWith(".def", ignoreCase = true)) l.tree.readText(rel) else null
        if (text == null || StageFiles.parse(text) == null) {
            say("That file is not a stage .def.")
            return
        }
        if (SelectSections.normStage(rel) in SelectSections.extraStages(d).map { SelectSections.normStage(it) }) {
            say("That stage is already in select.def.")
            return
        }
        setExtraStages(SelectSections.extraStages(d) + rel, "Stage added: ${StageFiles.label(rel, null)}")
    }

    /** Removes the stage from [ExtraStages] and clears it from the characters that use it. */
    fun removeStage(entry: String) {
        val n = SelectSections.normStage(entry)
        setExtraStages(
            SelectSections.extraStages(def ?: return).filter { SelectSections.normStage(it) != n },
            "Stage removed: ${StageFiles.label(entry, null)}",
        )
    }

    private fun setExtraStages(list: List<String>, msg: String) {
        val d = def ?: return
        def = SelectSections.withExtraStages(d, list)
        apply(_state.value.cells, msg, _state.value.selected, save = true)
    }

    // ---------- [Options]: arcade.maxmatches / team.maxmatches ----------

    fun setMatches(arcade: List<Int>, team: List<Int>) {
        var d = def ?: return
        d = SelectSections.withOption(d, "arcade.maxmatches", arcade)
        d = SelectSections.withOption(d, "team.maxmatches", team)
        def = d
        _state.update { it.copy(arcadeMatches = arcade, teamMatches = team, message = "Matches saved") }
        save()
    }

    // ---------- manual choice of select.def / system.def ----------

    @Volatile private var lastTree: SafTree? = null

    /** The game's data/ folder, so the file picker opens there. */
    fun dataFolderUri(): Uri? = lastTree?.let { t -> t.resolveNode("data")?.let { t.docUri(it.id) } }

    fun pickSelectDef(uri: Uri) = pickManual(uri, KEY_SELECT, isSelect = true)

    fun pickSystemDef(uri: Uri) = pickManual(uri, KEY_SYSTEM, isSelect = false)

    /** Erases the manual choices and goes back to automatic detection. */
    fun useAutoDetection() {
        prefs.edit().remove(KEY_SELECT).remove(KEY_SYSTEM).apply()
        reload()
    }

    private fun pickManual(uri: Uri, key: String, isSelect: Boolean) {
        val tree = lastTree ?: return
        viewModelScope.launch {
            val (problem, rel) = withContext(Dispatchers.IO) { checkManual(tree, uri, isSelect) }
            if (problem != null || rel == null) {
                say(problem ?: "Invalid file.")
                return@launch
            }
            prefs.edit().putString(key, rel).apply() // kept: the app uses this file every time it opens
            reload()
        }
    }

    /** Checks the picked file, so a wrong choice cannot break the app on every launch. */
    private fun checkManual(tree: SafTree, uri: Uri, isSelect: Boolean): Pair<String?, String?> {
        val rel = tree.relativePathOf(uri) ?: return "Pick a file inside the game folder." to null
        if (!rel.endsWith(".def", ignoreCase = true)) return "That file is not a .def." to null
        val text = tree.readText(rel) ?: return "Could not read that file." to null
        if (isSelect) {
            if (!SelectDef.parse(text).hasCharactersSection) return "That file has no [Characters] section." to null
        } else {
            val opts = setOf(RegexOption.IGNORE_CASE, RegexOption.MULTILINE)
            val looksLikeSystem = Regex("""^\s*\[\s*(files|select info)\s*]""", opts).containsMatchIn(text)
            if (!looksLikeSystem) return "That file does not look like a system.def (no [Files] or [Select Info])." to null
        }
        return null to rel
    }

    fun clearMessage() = _state.update { it.copy(message = null) }
    fun clearError() = _state.update { it.copy(error = null) }
    private fun say(msg: String) = _state.update { it.copy(message = msg) }

    // ---------- apply and save ----------

    private fun commit(newCells: List<Cell?>, msg: String? = null, selected: Int? = _state.value.selected) {
        undoStack.addLast(_state.value.cells)
        if (undoStack.size > 50) undoStack.removeFirst()
        apply(newCells, msg, selected, save = true)
    }

    private fun apply(cells: List<Cell?>, msg: String?, selected: Int?, save: Boolean) {
        val s = _state.value
        val norm = GridOps.normalize(cells, s.rows, s.columns)
        def = def?.withCells(norm)
        val stages = def?.let { SelectSections.extraStages(it) } ?: s.stages
        _state.update {
            it.copy(
                cells = norm, selected = selected, canUndo = undoStack.isNotEmpty(),
                message = msg ?: it.message, stages = stages, stageEpoch = it.stageEpoch + 1,
            )
        }
        if (save) save()
    }

    private fun save() {
        val l = loaded ?: return
        val d = def ?: return
        viewModelScope.launch(Dispatchers.IO) {
            ioLock.withLock {
                try {
                    if (!backupDone) {
                        backup(l)
                        backupDone = true
                    }
                    l.tree.writeNode(l.selectNodeId, d.write())
                } catch (e: Exception) {
                    _state.update { it.copy(error = "Could not save select.def: ${e.message}") }
                }
            }
        }
    }

    /** Keeps the original select.def as select.def.bak before the first change of the session. */
    private fun backup(l: Loaded) {
        val dir = l.tree.resolveNode(l.selectPath.substringBeforeLast('/', "")) ?: return
        val name = l.selectPath.substringAfterLast('/') + ".bak"
        val id = l.tree.children(dir.id).firstOrNull { it.name.equals(name, true) }?.id
            ?: l.tree.createFile(dir.id, name)?.id
            ?: return
        l.tree.writeNode(id, l.original)
    }

    private companion object {
        const val KEY_TREE = "tree"
        const val KEY_SELECT = "select_override"
        const val KEY_SYSTEM = "system_override"
    }
}
