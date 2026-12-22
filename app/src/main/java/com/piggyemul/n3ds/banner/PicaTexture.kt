package com.piggyemul.n3ds.banner

/** 3DS 텍스처(ETC1·RGB565 등, 8x8 타일)를 RGBA8로 푼다. 결과의 첫 줄은 그림의 맨 윗줄이다. */
object PicaTexture {
    private val MOD = arrayOf(
        intArrayOf(2, 8), intArrayOf(5, 17), intArrayOf(9, 29), intArrayOf(13, 42),
        intArrayOf(18, 60), intArrayOf(24, 80), intArrayOf(33, 106), intArrayOf(47, 183)
    )
    private val BITS = intArrayOf(32, 24, 16, 16, 16, 16, 16, 8, 8, 8, 4, 4, 4, 8)

    /** 형식: 0 RGBA8, 1 RGB8, 2 RGBA5551, 3 RGB565, 4 RGBA4, 5 LA8, 6 HILO8, 7 L8, 8 A8, 9 LA4, 10 L4, 11 A4, 12 ETC1, 13 ETC1A4 */
    fun decode(b: ByteArray, start: Int, w: Int, h: Int, format: Int): BTexture? {
        if (format !in BITS.indices || w !in 8..1024 || h !in 8..1024 || w % 8 != 0 || h % 8 != 0) return null
        if (start < 0 || start.toLong() + w.toLong() * h * BITS[format] / 8 > b.size) return null
        val out = ByteArray(w * h * 4)
        if (format >= 12) etc(b, start, w, h, format == 13, out) else plain(b, start, w, h, format, out)
        return BTexture(w, h, out)
    }

    private fun put(out: ByteArray, w: Int, x: Int, y: Int, r: Int, g: Int, bl: Int, a: Int) {
        val o = (y * w + x) * 4
        out[o] = r.toByte(); out[o + 1] = g.toByte(); out[o + 2] = bl.toByte(); out[o + 3] = a.toByte()
    }

    private fun plain(b: ByteArray, start: Int, w: Int, h: Int, f: Int, out: ByteArray) {
        val bits = BITS[f]
        var n = 0
        for (ty in 0 until h step 8) for (tx in 0 until w step 8) for (i in 0 until 64) {
            val x = tx + ((i and 1) or (i shr 1 and 2) or (i shr 2 and 4))
            val y = ty + ((i shr 1 and 1) or (i shr 2 and 2) or (i shr 3 and 4))
            var v = 0
            if (bits == 4) {
                v = (b[start + (n shr 1)].toInt() and 255) shr ((n and 1) * 4) and 15
            } else {
                val p = start + n * (bits / 8)
                for (k in 0 until bits / 8) v = v or ((b[p + k].toInt() and 255) shl (8 * k))
            }
            n++
            fun e(s: Int, c: Int): Int { val m = (1 shl c) - 1; return (v ushr s and m) * 255 / m }
            when (f) {
                0 -> put(out, w, x, y, e(24, 8), e(16, 8), e(8, 8), e(0, 8))
                1 -> put(out, w, x, y, e(16, 8), e(8, 8), e(0, 8), 255)
                2 -> put(out, w, x, y, e(11, 5), e(6, 5), e(1, 5), e(0, 1))
                3 -> put(out, w, x, y, e(11, 5), e(5, 6), e(0, 5), 255)
                4 -> put(out, w, x, y, e(12, 4), e(8, 4), e(4, 4), e(0, 4))
                5 -> { val l = e(8, 8); put(out, w, x, y, l, l, l, e(0, 8)) }
                6 -> put(out, w, x, y, e(8, 8), e(0, 8), 0, 255)
                7 -> put(out, w, x, y, v, v, v, 255)
                8 -> put(out, w, x, y, 0, 0, 0, v)
                9 -> { val l = e(4, 4); put(out, w, x, y, l, l, l, e(0, 4)) }
                10 -> { val l = v * 17; put(out, w, x, y, l, l, l, 255) }
                11 -> put(out, w, x, y, 0, 0, 0, v * 17)
            }
        }
    }

    private fun etc(b: ByteArray, start: Int, w: Int, h: Int, alpha: Boolean, out: ByteArray) {
        var p = start
        val c = IntArray(6)
        for (ty in 0 until h step 8) for (tx in 0 until w step 8) for (q in 0 until 4) {
            val bx = tx + (q and 1) * 4
            val by = ty + (q shr 1) * 4
            var al = -1L
            if (alpha) { al = long(b, p); p += 8 }
            val lo = int(b, p); val hi = int(b, p + 4); p += 8
            val flip = hi and 1 != 0
            if (hi and 2 != 0) {
                for (k in 0 until 3) {
                    val base = hi ushr (27 - 8 * k) and 31
                    val d = hi ushr (24 - 8 * k) and 7
                    val two = (base + if (d > 3) d - 8 else d) and 31
                    c[k] = (base shl 3) or (base shr 2)
                    c[3 + k] = (two shl 3) or (two shr 2)
                }
            } else for (k in 0 until 3) {
                c[k] = (hi ushr (28 - 8 * k) and 15) * 17
                c[3 + k] = (hi ushr (24 - 8 * k) and 15) * 17
            }
            val t1 = MOD[hi ushr 5 and 7]; val t2 = MOD[hi ushr 2 and 7]
            for (x in 0 until 4) for (y in 0 until 4) {
                val i = x * 4 + y
                val second = if (flip) y >= 2 else x >= 2
                val o = if (second) 3 else 0
                var m = (if (second) t2 else t1)[lo ushr i and 1]
                if (lo ushr (i + 16) and 1 != 0) m = -m
                put(out, w, bx + x, by + y, (c[o] + m).coerceIn(0, 255), (c[o + 1] + m).coerceIn(0, 255),
                    (c[o + 2] + m).coerceIn(0, 255), (al ushr (4 * i) and 15).toInt() * 17)
            }
        }
    }

    private fun int(b: ByteArray, p: Int) = (b[p].toInt() and 255) or (b[p + 1].toInt() and 255 shl 8) or
        (b[p + 2].toInt() and 255 shl 16) or (b[p + 3].toInt() shl 24)

    private fun long(b: ByteArray, p: Int) = (int(b, p).toLong() and 0xffffffffL) or (int(b, p + 4).toLong() shl 32)
}
