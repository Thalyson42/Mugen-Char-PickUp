package com.mugena.select.core

import kotlin.math.roundToInt

/**
 * Static picture of a stage: its background layers ([BG ...] sections) drawn the way the engine draws them
 * with the camera at its starting position (no movement, first frame of every animation).
 */
object StagePreview {
    private class Frame(val group: Int, val image: Int, val x: Int, val y: Int, val flags: String)

    private enum class Blend { NONE, ADD, ADD1, SUB, ALPHA }

    private class Mode(val blend: Blend, val srcA: Int = 256, val dstA: Int = 0)

    /** First valid frame of every `[Begin Action n]`. */
    private fun firstFrames(text: String): Map<Int, Frame> {
        val out = HashMap<Int, Frame>()
        var cur: Int? = null
        for (raw in text.lineSequence()) {
            val line = raw.substringBefore(';').trim()
            if (line.isEmpty()) continue
            if (line.startsWith("[")) {
                val name = line.substringBefore(']').removePrefix("[").trim()
                cur = if (name.startsWith("Begin Action", ignoreCase = true)) name.substring(12).trim().toIntOrNull() else null
                continue
            }
            val id = cur ?: continue
            if (id in out) continue
            val t = line.split(',').map { it.trim() }
            if (t.size < 2) continue
            val g = t[0].toIntOrNull() ?: continue
            val i = t[1].toIntOrNull() ?: continue
            if (g < 0 || i < 0) continue // loop markers and "no sprite" frames
            out[id] = Frame(g, i, t.getOrNull(2)?.toIntOrNull() ?: 0, t.getOrNull(3)?.toIntOrNull() ?: 0, t.getOrNull(5) ?: "")
        }
        return out
    }

    private fun pair(v: String?): List<Float> = v?.split(',')?.mapNotNull { it.trim().toFloatOrNull() } ?: emptyList()

    private fun mode(trans: String?, alpha: List<Float>, frameFlags: String): Mode {
        val t = (trans ?: "none").trim().lowercase()
        return when {
            t == "add" -> Mode(Blend.ADD)
            t == "add1" -> Mode(Blend.ADD1)
            t == "sub" -> Mode(Blend.SUB)
            t == "addalpha" -> Mode(Blend.ALPHA, alpha.getOrNull(0)?.toInt() ?: 256, alpha.getOrNull(1)?.toInt() ?: 0)
            else -> {
                val f = frameFlags.uppercase().filter { it != 'H' && it != 'V' }
                when {
                    f.startsWith("A1") -> Mode(Blend.ADD1)
                    f.startsWith("AS") -> {
                        val s = Regex("AS(\\d+)").find(f)?.groupValues?.get(1)?.toIntOrNull() ?: 256
                        val d = Regex("D(\\d+)").find(f)?.groupValues?.get(1)?.toIntOrNull() ?: 0
                        Mode(Blend.ALPHA, s, d)
                    }
                    f.startsWith("A") -> Mode(Blend.ADD)
                    f.startsWith("S") -> Mode(Blend.SUB)
                    else -> Mode(Blend.NONE)
                }
            }
        }
    }

    private fun blend(dst: Int, src: Int, m: Mode): Int {
        val sr = (src shr 16) and 255
        val sg = (src shr 8) and 255
        val sb = src and 255
        val dr = (dst shr 16) and 255
        val dg = (dst shr 8) and 255
        val db = dst and 255
        fun f(s: Int, d: Int): Int = when (m.blend) {
            Blend.NONE -> s
            Blend.ADD -> minOf(255, d + s)
            Blend.ADD1 -> minOf(255, d + s / 2)
            Blend.SUB -> maxOf(0, d - s)
            Blend.ALPHA -> minOf(255, (s * m.srcA + d * m.dstA) / 256)
        }
        return -0x1000000 or (f(sr, dr) shl 16) or (f(sg, dg) shl 8) or f(sb, db)
    }

    private class Canvas(val w: Int, val h: Int) {
        val px = IntArray(w * h) { -0x1000000 }
        fun put(x: Int, y: Int, c: Int, m: Mode) {
            if (x < 0 || y < 0 || x >= w || y >= h) return
            val i = y * w + x
            px[i] = if (m.blend == Blend.NONE) c else blend(px[i], c, m)
        }
    }

    /** Draws [spr] scaled by [sx],[sy] with its axis at ([ox],[oy]), optionally repeated. Returns true if anything was drawn. */
    private fun drawNormal(
        cv: Canvas, spr: Portrait, ox: Float, oy: Float, sx: Float, sy: Float, flipH: Boolean, flipV: Boolean,
        tileX: Int, tileY: Int, spaceX: Int, spaceY: Int, m: Mode,
    ) {
        val dw = (spr.width * sx).roundToInt().coerceAtLeast(1)
        val dh = (spr.height * sy).roundToInt().coerceAtLeast(1)
        val ax = if (flipH) spr.width - 1 - spr.axisX else spr.axisX
        val ay = if (flipV) spr.height - 1 - spr.axisY else spr.axisY
        var x0 = (ox - ax * sx).roundToInt()
        var y0 = (oy - ay * sy).roundToInt()
        val stepX = dw + spaceX
        val stepY = dh + spaceY
        var nx = 1
        var ny = 1
        if (tileX == 1 && stepX > 0) {
            // endless: shift to the left-most copy that still touches the canvas
            x0 -= ((x0 + dw).coerceAtLeast(0) / stepX + 1) * stepX
            nx = (cv.w - x0) / stepX + 2
        } else if (tileX > 1) nx = tileX
        if (tileY == 1 && stepY > 0) {
            y0 -= ((y0 + dh).coerceAtLeast(0) / stepY + 1) * stepY
            ny = (cv.h - y0) / stepY + 2
        } else if (tileY > 1) ny = tileY
        nx = nx.coerceAtMost(64)
        ny = ny.coerceAtMost(64)
        for (ty in 0 until ny) for (tx in 0 until nx) {
            val bx = x0 + tx * stepX
            val by = y0 + ty * stepY
            if (bx >= cv.w || by >= cv.h || bx + dw <= 0 || by + dh <= 0) continue
            for (dy in maxOf(0, -by) until minOf(dh, cv.h - by)) {
                var sy0 = (dy / sy).toInt().coerceIn(0, spr.height - 1)
                if (flipV) sy0 = spr.height - 1 - sy0
                for (dx in maxOf(0, -bx) until minOf(dw, cv.w - bx)) {
                    var sx0 = (dx / sx).toInt().coerceIn(0, spr.width - 1)
                    if (flipH) sx0 = spr.width - 1 - sx0
                    val c = spr.argb[sy0 * spr.width + sx0]
                    if ((c ushr 24) == 0) continue
                    cv.put(bx + dx, by + dy, c, m)
                }
            }
        }
    }

    /** Perspective floors: every sprite row gets its own width (xscale top→bottom) and height (yscalestart + yscaledelta). */
    private fun drawParallax(
        cv: Canvas, spr: Portrait, ox: Float, oy: Float, xTop: Float, xBot: Float, yStart: Float, yDelta: Float, m: Mode,
    ) {
        var y = oy - spr.axisY
        for (r in 0 until spr.height) {
            val rowH = (yStart + yDelta * r) / 100f
            if (rowH <= 0f) break
            val ys = y.roundToInt()
            val ye = (y + rowH).roundToInt().coerceAtLeast(ys + 1)
            y += rowH
            if (ys >= cv.h) break
            if (ye <= 0) continue
            val sx = xTop + (xBot - xTop) * (if (spr.height > 1) r.toFloat() / (spr.height - 1) else 0f)
            if (sx <= 0f) continue
            val dw = (spr.width * sx).roundToInt().coerceAtLeast(1)
            val left = (ox - spr.axisX * sx).roundToInt()
            for (dy in maxOf(ys, 0) until minOf(ye, cv.h)) {
                for (dx in 0 until cv.w) {
                    // the row repeats to both sides so that the floor always fills the screen
                    val rel = Math.floorMod(dx - left, dw)
                    val c = spr.argb[r * spr.width + (rel / sx).toInt().coerceIn(0, spr.width - 1)]
                    if ((c ushr 24) == 0) continue
                    cv.put(dx, dy, c, m)
                }
            }
        }
    }

    /** Null when the text is not a stage or nothing could be drawn. */
    fun compose(defText: String, sprites: SffReader.SffSprites, includeAnims: Boolean = true): Portrait? {
        val sections = Ini.parse(defText)
        if (sections.none { it.name.equals("BGdef", true) }) return null
        val coord = pair(sections.firstOrNull { it.name.equals("StageInfo", true) }?.get("localcoord"))
        val w = (coord.getOrNull(0)?.toInt() ?: 320).coerceIn(160, 1920)
        val h = (coord.getOrNull(1)?.toInt() ?: 240).coerceIn(120, 1440)
        val cv = Canvas(w, h)
        val actions = firstFrames(defText)
        val bgs = sections.filter { it.name.length > 2 && it.name.startsWith("BG", true) && it.name[2].isWhitespace() }.take(120)
        var drawn = 0
        for (layer in 0..1) {
            for (bg in bgs) {
                if ((bg.int("layerno") ?: 0) != layer) continue
                val type = (bg["type"] ?: "normal").trim().lowercase()
                val start = pair(bg["start"])
                val sc = pair(bg["scalestart"])
                val sx = sc.getOrNull(0)?.takeIf { it > 0 } ?: 1f
                val sy = sc.getOrNull(1)?.takeIf { it > 0 } ?: 1f
                val ox = w / 2f + (start.getOrNull(0) ?: 0f)
                val oy = start.getOrNull(1) ?: 0f
                val alpha = pair(bg["alpha"])
                when (type) {
                    "normal", "parallax" -> {
                        val no = bg["spriteno"]?.split(',')?.map { it.trim().toIntOrNull() } ?: continue
                        val spr = sprites.get(no.getOrNull(0) ?: continue, no.getOrNull(1) ?: 0) ?: continue
                        val m = mode(bg["trans"], alpha, "")
                        if (type == "parallax") {
                            val xs = pair(bg["xscale"])
                            val wd = pair(bg["width"])
                            val top = xs.getOrNull(0) ?: wd.getOrNull(0)?.let { it / spr.width } ?: 1f
                            val bot = xs.getOrNull(1) ?: wd.getOrNull(1)?.let { it / spr.width } ?: top
                            drawParallax(cv, spr, ox, oy, top, bot, bg["yscalestart"]?.trim()?.toFloatOrNull() ?: 100f, bg["yscaledelta"]?.trim()?.toFloatOrNull() ?: 0f, m)
                        } else {
                            val tile = pair(bg["tile"])
                            val space = pair(bg["tilespacing"])
                            drawNormal(
                                cv, spr, ox, oy, sx, sy, false, false,
                                tile.getOrNull(0)?.toInt() ?: 0, tile.getOrNull(1)?.toInt() ?: 0,
                                space.getOrNull(0)?.toInt() ?: 0, space.getOrNull(1)?.toInt() ?: 0, m,
                            )
                        }
                        drawn++
                    }
                    "anim" -> {
                        if (!includeAnims) continue
                        val f = actions[bg.int("actionno") ?: continue] ?: continue
                        val spr = sprites.get(f.group, f.image) ?: continue
                        val fl = f.flags.uppercase()
                        val tile = pair(bg["tile"])
                        drawNormal(
                            cv, spr, ox + f.x * sx, oy + f.y * sy, sx, sy, fl.contains('H'), fl.contains('V'),
                            tile.getOrNull(0)?.toInt() ?: 0, tile.getOrNull(1)?.toInt() ?: 0, 0, 0, mode(bg["trans"], alpha, f.flags),
                        )
                        drawn++
                    }
                }
            }
        }
        if (drawn == 0) return null
        return Portrait(w, h, cv.px, "stage preview")
    }
}
