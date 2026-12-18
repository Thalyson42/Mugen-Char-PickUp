package com.mugena.select.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MugenATests {

    private val file = listOf(
        "[Characters]",
        "kfm, stages/kfm.def",
        "kfm720, stages/kfm.def ; keep me",
        "empty",
        "ryu",
        "",
        "[ExtraStages]",
        ";comment",
        "stages/stage0-720.def",
        "",
        "[Options]",
        "arcade.maxmatches = 6,1,1,0 ; comment",
        "team.maxmatches = 4,1",
        "",
    ).joinToString("\n")

    @Test
    fun paramsWithoutStageGetRandomStage() {
        val l = CharLine.parse("kfm")!!.withParam("music", "a.mp3")
        assertEquals("kfm, random, music=a.mp3", l.render())
    }

    @Test
    fun charLineRoundTripsUntouchedLines() {
        for (l in listOf("kfm", "kfm, stages/kfm.def", "  ryu/ryu.def, random, music=sound/a.mp3, order=3 ; hi", "a, random, order=2")) {
            assertEquals(l, CharLine.parse(l)!!.render())
        }
    }

    @Test
    fun charLineEditsStageMusicAndOrder() {
        val l = CharLine.parse("kfm, stages/kfm.def ; keep")!!
        assertEquals("stages/kfm.def", l.stage)
        assertEquals("kfm, random ; keep", l.withStage("random").render())
        assertEquals("kfm, stages/kfm.def, music=sound/a.mp3 ; keep", l.withParam("music", "sound/a.mp3").render())
        assertEquals("kfm, random, music=sound/a.mp3, order=4", CharLine.parse("kfm")!!.withParam("music", "sound/a.mp3").withParam("order", "4").render())
        val full = CharLine.parse("kfm, stages/x.def, music=a.mp3, order=3")!!
        assertEquals(3, full.order)
        assertEquals("kfm, stages/x.def, order=3", full.withParam("music", null).render())
        assertEquals("kfm, random, music=a.mp3, order=3", full.withStage(null).render())
        assertEquals("kfm, stages/x.def, music=a.mp3, order=9", full.withParam("ORDER", "9").render())
    }

    @Test
    fun cellEditKeepsTheRestOfTheFile() {
        val def = SelectDef.parse(file)
        val c = def.cells[1]!!
        val edited = c.withCharLine(c.charLine()!!.withParam("order", "5"))
        val out = def.withCells(listOf(def.cells[0], edited, def.cells[2], def.cells[3])).write()
        assertEquals(file.replace("kfm720, stages/kfm.def ; keep me", "kfm720, stages/kfm.def, order=5 ; keep me"), out)
    }

    @Test
    fun randomSelectCell() {
        val def = SelectDef.parse(file)
        val out = def.withCells(listOf(def.cells[0], def.cells[1], Cell.randomSelect(), def.cells[3])).write()
        assertTrue(out.contains("\nrandomselect\n"))
        assertEquals(CellKind.RANDOM, SelectDef.parse(out).cells[2]!!.kind)
    }

    @Test
    fun readsAndEditsExtraStages() {
        val def = SelectDef.parse(file)
        assertEquals(listOf("stages/stage0-720.def"), SelectSections.extraStages(def))
        assertEquals(listOf("stages/stage0-720.def", "stages/kfm.def"), SelectSections.allStages(def))
        // a stage used only by a character is not part of [ExtraStages]
        assertEquals(listOf("stages/stage0-720.def"), SelectSections.extraStages(def))
        val added = SelectSections.withExtraStages(def, listOf("stages/stage0-720.def", "stages/new.def"))
        assertEquals(file.replace("stages/stage0-720.def\n", "stages/stage0-720.def\nstages/new.def\n"), added.write())
        val removed = SelectSections.withExtraStages(added, listOf("STAGES/new.def"))
        assertEquals(file.replace("stages/stage0-720.def\n", "stages/new.def\n"), removed.write())
    }

    @Test
    fun createsExtraStagesSectionWhenMissing() {
        val def = SelectDef.parse("[Characters]\nkfm\n")
        val out = SelectSections.withExtraStages(def, listOf("stages/a.def")).write()
        assertEquals("[Characters]\nkfm\n\n[ExtraStages]\nstages/a.def\n", out)
    }

    @Test
    fun readsAndEditsOptions() {
        val def = SelectDef.parse(file)
        assertEquals(listOf(6, 1, 1, 0), SelectSections.option(def, "arcade.maxmatches"))
        assertEquals(listOf(4, 1), SelectSections.option(def, "TEAM.maxmatches"))
        assertNull(SelectSections.option(def, "other"))
        val out = SelectSections.withOption(def, "arcade.maxmatches", listOf(2, 2, 0)).write()
        assertEquals(file.replace("6,1,1,0 ; comment", "2,2,0 ; comment"), out)
        val added = SelectSections.withOption(def, "survival.maxmatches", listOf(3)).write()
        assertEquals(file.replace("team.maxmatches = 4,1\n", "team.maxmatches = 4,1\nsurvival.maxmatches = 3\n"), added)
        val noSection = SelectSections.withOption(SelectDef.parse("[Characters]\nkfm\n"), "arcade.maxmatches", listOf(1)).write()
        assertEquals("[Characters]\nkfm\n\n[Options]\narcade.maxmatches = 1\n", noSection)
    }

    @Test
    fun stageAndMusicFiles() {
        val st = StageFiles.parse("[Info]\nname = \"Dojo\"\n[BGdef]\nspr = dojo.sff\n")!!
        assertEquals("Dojo", st.name)
        assertEquals("dojo.sff", st.sprite)
        assertNull(StageFiles.parse("[Files]\nsprite = a.sff\n"))
        assertEquals("kfm", StageFiles.label("stages/kfm.def", null))
        assertTrue(MusicFiles.isMusic("Song.MP3"))
        assertFalse(MusicFiles.isMusic("readme.txt"))
    }

    @Test
    fun characterDefDetection() {
        assertTrue(CharFiles.isCharacterDef("[Files]\nsprite = a.sff\nanim = a.air\n"))
        assertFalse(CharFiles.isCharacterDef("[Files]\nsprite = a.sff\n"))
        assertFalse(CharFiles.isCharacterDef("[Info]\nname = x\n"))
    }

    @Test
    fun stageBackgroundSprites() {
        val def = "[BGdef]\nspr = a.sff\n[BG sky]\ntype=normal\nspriteno=1,0\n[BG fg]\ntype = normal\nspriteno = 0,0\nlayerno = 1\n[BG anim]\ntype=anim\nactionno=5\n"
        assertEquals(listOf(1 to 0), StageFiles.parse(def)!!.bgSprites)
    }

    @Test
    fun defaultMotifIsMugenAFolder() {
        val fs = object : ReadOnlyFs {
            val f = mapOf("data/MugenA/system.def" to "[Files]\nselect = select.def", "data/select.def" to "[Characters]")
            override fun exists(path: String) = path in f
            override fun readText(path: String) = f[path]
        }
        val loc = Locator.locate(fs)!!
        assertEquals("data/MugenA/system.def", loc.systemDefPath)
        assertEquals("data/select.def", loc.selectPath)
    }
}
