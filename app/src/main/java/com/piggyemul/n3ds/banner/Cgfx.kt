package com.piggyemul.n3ds.banner

import com.piggyemul.n3ds.L

import java.nio.ByteBuffer
import java.nio.ByteOrder

/** 3DS HOME 메뉴 배너의 모델 파일(CGFX, LZ11을 푼 뒤)을 읽는다. 자료형은 BannerModel.kt에 있다. */
object Cgfx {
    fun parse(b: ByteArray): BModel? = try { Reader(b).model() } catch (e: RuntimeException) { null }

    /** 지역별 CGFX에 모델 없이 텍스처만 든 경우(parse가 null)에 쓴다. 같은 이름의 공통 텍스처를 바꾼다. */
    fun textures(b: ByteArray): Map<String, BTexture> = try { Reader(b).textures() } catch (e: RuntimeException) { emptyMap() }

    private val UV_MOVE = Regex("""Materials\["(.+)"]\.TextureCoordinators\[(\d)]\.Translate""")

    private class Reader(val b: ByteArray) {
        val d: ByteBuffer = ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN)
        val head: Int

        init {
            require(d.getInt(0) == 0x58464743) { L.t("CGFX 아님") }
            head = d.getShort(6).toInt() and 0xffff
            require(d.getInt(head) == 0x41544144) { L.t("DATA 없음") }
        }

        fun i(o: Int) = d.getInt(o)
        fun f(o: Int) = d.getFloat(o)
        fun fs(o: Int, n: Int) = FloatArray(n) { f(o + 4 * it) }
        fun rel(o: Int): Int { val v = i(o); return if (v == 0) 0 else o + v }
        fun count(o: Int): Int { val n = i(o); require(n in 0..65536); return n }
        fun str(o: Int): String {
            if (o == 0) return ""
            var e = o
            while (b[e].toInt() != 0) e++
            return String(b, o, e - o, Charsets.US_ASCII)
        }
        fun list(o: Int): List<Int> { val t = rel(o + 4); return List(count(o)) { rel(t + 4 * it) } }
        fun dict(o: Int): List<Pair<String, Int>> {
            val t = rel(o + 4)
            if (t == 0) return emptyList()
            return List(count(o)) { val e = t + 0x1C + it * 16; str(rel(e + 8)) to rel(e + 12) }
        }
        fun section(n: Int) = dict(head + 8 + n * 8)

        fun textures(): Map<String, BTexture> {
            val out = LinkedHashMap<String, BTexture>()
            for ((name, o) in section(1)) {
                if (i(o) != 0x20000011) continue
                val img = rel(o + 0x38)
                PicaTexture.decode(b, rel(img + 0xC), i(o + 0x1C), i(o + 0x18), i(o + 0x34))?.let { out[name] = it }
            }
            return out
        }

        fun model(): BModel? {
            val m = section(0).firstOrNull()?.second ?: return null
            val bones = if (i(m) and 0x80 != 0) bones(rel(m + 0xE0)) else emptyList()
            val shapes = list(m + 0xC4)
            val materials = dict(m + 0xBC).map { material(it.first, it.second) }
            val meshes = ArrayList<BMesh>()
            for (o in list(m + 0xB4)) if (b[o + 0x24].toInt() != 0)
                shape(shapes[i(o + 0x18)], i(o + 0x1C), b[o + 0x25].toInt() and 255, bones, meshes)
            if (meshes.isEmpty()) return null
            val anim = section(9).firstOrNull()?.second?.let { anim(it) }
            val lo = FloatArray(3) { Float.MAX_VALUE }
            val hi = FloatArray(3) { -Float.MAX_VALUE }
            if (anim == null) bounds(meshes, bones, BannerMath.restPose(bones), lo, hi)
            else for (k in 0 until 16) bounds(meshes, bones, anim.pose(anim.frames * k / 16f, bones), lo, hi)
            return BModel(meshes, materials, textures(), bones, anim, lo, hi, matAnim(m))
        }

        fun bones(sk: Int): List<BBone> = dict(sk + 0x18).map { it.second }.sortedBy { i(it + 8) }.mapIndexed { n, o ->
            require(i(o + 8) == n && i(o + 0xC) < n) { L.t("뼈 순서") }
            val inv = FloatArray(16)
            for (r in 0 until 3) for (c in 0 until 4) inv[c * 4 + r] = f(o + 0xA4 + 4 * (r * 4 + c))
            inv[15] = 1f
            BBone(str(rel(o)), i(o + 0xC), fs(o + 0x20, 3), fs(o + 0x2C, 3), fs(o + 0x38, 3), inv, i(o + 0xD4))
        }

        fun material(name: String, o: Int): BMaterial {
            val tex = arrayOfNulls<String>(3)
            val wrapU = IntArray(3); val wrapV = IntArray(3); val linear = BooleanArray(3) { true }
            val src = IntArray(3); val map = IntArray(3)
            val coords = i(o + 0x168)
            val xf = Array(3) { FloatArray(16).also { m -> m[0] = 1f; m[5] = 1f; m[10] = 1f; m[15] = 1f } }
            for (k in 0 until 3) {
                val p = rel(o + 0x274 + 4 * k)
                if (p != 0) {
                    tex[k] = str(rel(rel(p + 8) + 0x18))
                    val s = i(p + 0x24)
                    linear[k] = s and 2 != 0; wrapV[k] = s ushr 8 and 7; wrapU[k] = s ushr 12 and 7
                }
                if (k < coords) {
                    val c = o + 0x16C + 0x58 * k
                    src[k] = i(c); map[k] = i(c + 4)
                    for (r in 0 until 3) for (q in 0 until 4) xf[k][q * 4 + r] = f(c + 0x28 + 4 * (r * 4 + q))
                }
            }
            val fr = rel(o + 0x288)
            val buf = i(fr + 0xE4)
            val tev = IntArray(66)
            for (k in 0 until 6) {
                val e = fr + 0x2C + 0x1C * k
                val s = i(e + 4); val op = i(e + 0xC); val c = i(e + 0x10); val sc = i(e + 0x18)
                val v = intArrayOf(s and 0xfff, s ushr 16 and 0xfff, op and 0xfff, op ushr 12 and 0xfff,
                    c and 15, c ushr 16 and 15, sc and 3, sc ushr 16 and 3,
                    if (k < 4) buf ushr (8 + k) and 1 else 0, if (k < 4) buf ushr (12 + k) and 1 else 0, i(e))
                v.copyInto(tev, k * 11)
            }
            val at = i(fr + 0xD4)
            val depth = i(o + 0x118)
            val bl = i(o + 0x148)
            return BMaterial(name, tex, wrapU, wrapV, linear, xf, fs(o + 0x24, 44), tev, fs(fr, 4),
                intArrayOf(at and 1, at ushr 4 and 7, at ushr 8 and 255),
                intArrayOf(i(o + 0x12C), bl ushr 16 and 15, bl ushr 20 and 15, bl ushr 24 and 15, bl ushr 28 and 15, bl and 7, bl ushr 8 and 7),
                depth and 1 != 0, depth and 2 != 0, i(o + 0x108),
                src, map, fs(o + 0x130, 4), i(o + 0x11C) ushr 4 and 7, i(o + 0x20), i(o + 0x18) and 1 != 0)
        }

        fun shape(o: Int, material: Int, priority: Int, bones: List<BBone>, out: MutableList<BMesh>) {
            val v = arrayOfNulls<FloatArray>(9)
            val size = IntArray(9)
            var n = 0
            val fixed = ArrayList<Int>()
            for (a in list(o + 0x38)) when (i(a)) {
                0x40000002 -> {
                    val stride = i(a + 0x24)
                    n = i(a + 0x14) / stride
                    for (e in list(a + 0x28)) attribute(e, rel(a + 0x18) + i(e + 0x30), stride, n, v, size)
                }
                0x40000001 -> {
                    val w = i(a + 0x28) * width(i(a + 0x24))
                    val c = i(a + 0x14) / w
                    if (i(a + 4) == 0) n = c
                    attribute(a, rel(a + 0x18), w, c, v, size)
                }
                else -> fixed.add(a)
            }
            for (a in fixed) {
                val k = i(a + 4); val e = i(a + 0x10); val p = rel(a + 0x1C)
                if (k in 0..8 && p != 0) { size[k] = e; v[k] = FloatArray(n * e) { f(p + 4 * (it % e)) } }
            }
            val pos = widen(v[0] ?: return, size[0], n, 3, 0f)
            for (k in pos.indices) pos[k] += f(o + 0x20 + 4 * (k % 3))
            val normal = v[1]?.let { widen(it, size[1], n, 3, 0f) }
            val color = v[3]?.let { widen(it, size[3], n, 4, 1f) }
            val uv = Array(3) { k -> v[4 + k]?.let { widen(it, size[4 + k], n, 2, 0f) } }
            for (sub in list(o + 0x2C)) {
                val table = rel(sub + 4)
                val map = IntArray(count(sub)) { i(table + 4 * it) }
                var skin = i(sub + 8)
                if (bones.isEmpty() || v[7] == null || map.isEmpty()) skin = 0
                var idx: ByteArray? = null
                var wgt: FloatArray? = null
                if (skin != 0) {
                    val c = if (skin == 1) 1 else minOf(4, size[7], if (v[8] == null) 1 else size[8])
                    idx = ByteArray(n * 4); wgt = FloatArray(n * 4)
                    for (k in 0 until n) for (q in 0 until c) {
                        idx[k * 4 + q] = map[v[7]!![k * size[7] + q].toInt().coerceIn(0, map.size - 1)].toByte()
                        wgt[k * 4 + q] = if (skin == 1 || v[8] == null) 1f else v[8]!![k * size[8] + q]
                    }
                }
                val ix = ArrayList<Short>()
                for (g in list(sub + 0xC)) for (s in list(g)) {
                    val wide = i(s) == 0x1403
                    val p = rel(s + 0xC)
                    val c = i(s + 8) / (if (wide) 2 else 1)
                    for (k in 0 until c - c % 3) ix.add(if (wide) d.getShort(p + 2 * k) else (b[p + k].toInt() and 255).toShort())
                }
                out.add(BMesh(material, priority, pos, normal, color, uv, idx, wgt, skin, ix.toShortArray(),
                    if (bones.isEmpty()) -1 else map.firstOrNull() ?: 0))
            }
        }

        fun width(t: Int) = when (t) { 0x1400, 0x1401 -> 1; 0x1402, 0x1403 -> 2; else -> 4 }

        fun attribute(e: Int, start: Int, stride: Int, n: Int, v: Array<FloatArray?>, size: IntArray) {
            val k = i(e + 4)
            if (k !in 0..8) return
            val t = i(e + 0x24); val c = i(e + 0x28); val scale = f(e + 0x2C); val w = width(t)
            size[k] = c
            v[k] = FloatArray(n * c) {
                val p = start + it / c * stride + it % c * w
                scale * when (t) {
                    0x1400 -> b[p].toFloat()
                    0x1401 -> (b[p].toInt() and 255).toFloat()
                    0x1402 -> d.getShort(p).toFloat()
                    else -> f(p)
                }
            }
        }

        fun widen(a: FloatArray, from: Int, n: Int, to: Int, fill: Float): FloatArray =
            FloatArray(n * to) { if (it % to < from) a[it / to * from + it % to] else fill }

        fun bounds(ms: List<BMesh>, bones: List<BBone>, w: Array<FloatArray>, lo: FloatArray, hi: FloatArray) {
            val skin = Array(w.size) { BannerMath.mul(w[it], bones[it].invWorld) }
            for (m in ms) for (s in m.indices) {
                val k = s.toInt() and 0xffff
                for (r in 0 until 3) {
                    var x = 0f
                    fun add(a: FloatArray, g: Float) {
                        x += g * (a[r] * m.pos[k * 3] + a[4 + r] * m.pos[k * 3 + 1] + a[8 + r] * m.pos[k * 3 + 2] + a[12 + r])
                    }
                    when {
                        m.skinning == 2 -> for (q in 0 until 4) if (m.boneW!![k * 4 + q] != 0f)
                            add(skin[m.boneIdx!![k * 4 + q].toInt() and 255], m.boneW[k * 4 + q])
                        m.skinning == 1 -> add(w[m.boneIdx!![k * 4].toInt() and 255], 1f)
                        m.fixedBone >= 0 -> add(w[m.fixedBone], 1f)
                        else -> x = m.pos[k * 3 + r]
                    }
                    if (x < lo[r]) lo[r] = x
                    if (x > hi[r]) hi[r] = x
                }
            }
        }

        fun anim(a: Int): BannerAnim {
            val tracks = HashMap<String, Array<BCurve?>>()
            for ((name, o) in dict(a + 0x18)) {
                if (i(o + 0x10) != 5) continue
                val fl = i(o)
                val c = arrayOfNulls<BCurve>(9)
                for (k in 0 until 10) {
                    if (k == 6 || fl ushr (16 + k) and 1 != 0) continue
                    val p = o + 0x14 + 4 * k
                    c[if (k < 6) k else k - 1] = if (fl ushr (6 + k) and 1 != 0) constant(f(p)) else if (i(p) == 0) null else curve(rel(p))
                }
                tracks[name] = c
            }
            return BannerAnim(f(a + 0x14), i(a + 0x10) and 1 != 0, tracks)
        }

        fun matAnim(m: Int): BMatAnim? {
            val a = section(10).firstOrNull()?.second ?: return null
            val mats = dict(m + 0xBC)
            val out = ArrayList<BUvTrack>()
            for ((name, o) in dict(a + 0x18)) {
                val hit = UV_MOVE.matchEntire(name) ?: continue
                val n = mats.indexOfFirst { it.first == hit.groupValues[1] }
                val unit = hit.groupValues[2].toInt()
                if (n < 0 || unit > 2 || i(o + 0x10) != 3) continue
                val fl = i(o)
                val c = Array(2) { k ->
                    val p = o + 0x14 + 4 * k
                    if (fl ushr (2 + k) and 1 != 0) null else if (fl ushr k and 1 != 0) constant(f(p)) else if (i(p) == 0) null else curve(rel(p))
                }
                val tc = mats[n].second + 0x16C + 0x58 * unit
                out.add(BUvTrack(n, unit, f(tc + 0x10), f(tc + 0x14), f(tc + 0x1C), f(tc + 0x20), c[0], c[1]))
            }
            return if (out.isEmpty()) null else BMatAnim(f(a + 0x14), i(a + 0x10) and 1 != 0, out)
        }

        fun constant(v: Float) = BCurve(0, floatArrayOf(0f), floatArrayOf(v), FloatArray(1), FloatArray(1))

        fun curve(o: Int): BCurve? {
            if (i(o + 12) and 1 != 0) return constant(f(o + 16))
            val t = ArrayList<Float>(); val v = ArrayList<Float>(); val si = ArrayList<Float>(); val so = ArrayList<Float>()
            var mode = 2
            for (n in 0 until count(o + 16)) {
                val s = rel(o + 20 + 4 * n)
                val fl = i(s + 8)
                val quant = fl ushr 5 and 7
                mode = fl ushr 2 and 7
                var p = s + 20
                var scale = 1f; var off = 0f; var fscale = 1f
                if (quant != 0 && quant != 3 && quant != 6) { scale = f(p); off = f(p + 4); fscale = f(p + 8); p += 12 }
                for (k in 0 until count(s + 12)) {
                    var tm: Float; var x: Float; var a = 0f; var z = 0f
                    when (quant) {
                        0 -> { tm = f(p); x = f(p + 4); a = f(p + 8); z = f(p + 12); p += 16 }
                        1 -> { val q = i(p); tm = (q and 0xfff).toFloat(); x = (q ushr 12).toFloat(); a = d.getShort(p + 4) / 256f; z = d.getShort(p + 6) / 256f; p += 8 }
                        2 -> { tm = (b[p].toInt() and 255).toFloat(); x = (d.getShort(p + 1).toInt() and 0xffff).toFloat()
                            val q = (b[p + 3].toInt() and 255) or (b[p + 4].toInt() and 255 shl 8) or (b[p + 5].toInt() and 255 shl 16)
                            a = (q shl 20 shr 20) / 32f; z = (q shl 8 shr 20) / 32f; p += 6 }
                        3 -> { tm = f(p); x = f(p + 4); a = f(p + 8); z = a; p += 12 }
                        4 -> { tm = d.getShort(p) / 32f; x = (d.getShort(p + 2).toInt() and 0xffff).toFloat(); a = d.getShort(p + 4) / 256f; z = a; p += 6 }
                        5 -> { val q = i(p); tm = (q and 255).toFloat(); x = (q ushr 8 and 0xfff).toFloat(); a = (q shr 20) / 32f; z = a; p += 4 }
                        6 -> { tm = f(p); x = f(p + 4); p += 8 }
                        else -> { val q = i(p); tm = (q and 0xfff).toFloat(); x = (q ushr 12).toFloat(); p += 4 }
                    }
                    t.add(tm * fscale); v.add(x * scale + off); si.add(a); so.add(z)
                }
            }
            if (t.isEmpty()) return null
            return BCurve(mode, t.toFloatArray(), v.toFloatArray(), si.toFloatArray(), so.toFloatArray())
        }
    }
}
