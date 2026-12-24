package com.piggyemul.n3ds.banner

import android.content.Context
import com.piggyemul.n3ds.Rom
import java.io.File

/** 롬의 3D 배너: ExeFS "banner"(CBMD) → 압축 풀린 CGFX를 캐시에 두고 읽는다. */
object Banner {
    private fun dir(context: Context) = File(context.cacheDir, "banners")

    /** 롬에서 CBMD 원본을 꺼낸다(캐시 우선). 없거나 못 읽으면 null. 느리니 백그라운드에서 부를 것. */
    fun cbmd(context: Context, rom: Rom): ByteArray? {
        val id = rom.titleId ?: return null
        val file = File(dir(context), "${id}.cbmd")
        val none = File(dir(context), "${id}.none")
        if (file.isFile) return try { file.readBytes() } catch (_: Exception) { null }
        if (none.isFile) return null
        val out = Rom.banner(context, rom.uri)?.takeIf { it.size >= 0x88 && String(it, 0, 4, Charsets.US_ASCII) == "CBMD" }
        try {
            dir(context).mkdirs()
            if (out == null) none.createNewFile()
            else {
                val part = File(file.path + ".part")
                part.writeBytes(out)
                part.renameTo(file)
            }
        } catch (_: Exception) {
        }
        return out
    }

    /**
     * 롬에서 배너를 읽어 모델 목록으로: 공통 모델 + (있으면) 지역 모델.
     * 지역 CGFX에 텍스처만 있으면 같은 이름의 공통 텍스처를 바꾼다. 실패하면 빈 목록.
     */
    fun load(context: Context, rom: Rom): List<BModel> = try {
        val b = cbmd(context, rom)
        if (b == null) emptyList() else models(b)
    } catch (e: Throwable) {
        BannerLog.write(context, "parse ${rom.titleId}: ${e}")
        emptyList()
    }

    /** CBMD 지역 번호(오프셋 0x08+4*n): 0 공통, 1~8 유럽(영·프·독·이·스·네·포·러), 9 일본, 10~13 미국(영·프·스·포). */
    private val REGION_ORDER = listOf(9, 10, 1) + (2..8) + (11..13)

    fun models(b: ByteArray): List<BModel> {
        val common = section(b, 0)?.let { Cgfx.parse(it) } ?: return emptyList()
        for (r in REGION_ORDER) {
            val data = section(b, r) ?: continue
            val model = Cgfx.parse(data)
            if (model != null) return listOf(common, model)
            val tex = Cgfx.textures(data)
            if (tex.isEmpty()) continue
            val merged = LinkedHashMap(common.textures)
            for ((k, v) in tex) if (k in merged) merged[k] = v
            return listOf(BModel(common.meshes, common.materials, merged, common.bones, common.anim, common.bboxMin, common.bboxMax, common.matAnim))
        }
        return listOf(common)
    }

    private fun section(b: ByteArray, n: Int): ByteArray? {
        if (b.size < 0x88 || String(b, 0, 4, Charsets.US_ASCII) != "CBMD") return null
        val off = le32(b, 0x08 + 4 * n)
        if (off <= 0 || off >= b.size) return null
        val data = lz11(b, off) ?: return null
        if (data.size < 4 || String(data, 0, 4, Charsets.US_ASCII) != "CGFX") return null
        return data
    }

    private fun le32(b: ByteArray, o: Int) =
        (b[o].toInt() and 0xFF) or ((b[o + 1].toInt() and 0xFF) shl 8) or
            ((b[o + 2].toInt() and 0xFF) shl 16) or ((b[o + 3].toInt() and 0xFF) shl 24)

    /** Nintendo LZ11 풀기. */
    fun lz11(b: ByteArray, start: Int): ByteArray? {
        if ((b[start].toInt() and 0xFF) != 0x11) return null
        var p = start + 4
        var size = (le32(b, start) ushr 8)
        if (size == 0) { size = le32(b, p); p += 4 }
        if (size <= 0 || size > 32 * 1024 * 1024) return null
        val out = ByteArray(size)
        var o = 0
        fun u(i: Int) = b[i].toInt() and 0xFF
        while (o < size) {
            if (p >= b.size) return null
            val flags = u(p++)
            for (bit in 7 downTo 0) {
                if (o >= size) break
                if (flags shr bit and 1 == 0) {
                    if (p >= b.size) return null
                    out[o++] = b[p++]
                    continue
                }
                if (p + 1 >= b.size) return null
                val b1 = u(p++)
                val len: Int
                val disp: Int
                when (b1 shr 4) {
                    0 -> {
                        val b2 = u(p++); val b3 = u(p++)
                        len = (((b1 and 0xF) shl 4) or (b2 shr 4)) + 0x11
                        disp = (((b2 and 0xF) shl 8) or b3) + 1
                    }
                    1 -> {
                        if (p + 2 >= b.size) return null
                        val b2 = u(p++); val b3 = u(p++); val b4 = u(p++)
                        len = (((b1 and 0xF) shl 12) or (b2 shl 4) or (b3 shr 4)) + 0x111
                        disp = (((b3 and 0xF) shl 8) or b4) + 1
                    }
                    else -> {
                        val b2 = u(p++)
                        len = (b1 shr 4) + 1
                        disp = (((b1 and 0xF) shl 8) or b2) + 1
                    }
                }
                if (disp > o) return null
                for (k in 0 until len) {
                    if (o >= size) break
                    out[o] = out[o - disp]; o++
                }
            }
        }
        return out
    }
}

/** 배너 문제를 기기에서 확인할 수 있게 Android/data/<앱>/files/banner.log에 남긴다(작게 유지). */
object BannerLog {
    fun write(context: Context, line: String) {
        try {
            val f = File(context.getExternalFilesDir(null) ?: return, "banner.log")
            if (f.length() > 64 * 1024) f.delete()
            f.appendText("${java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.US).format(java.util.Date())} ${line}\n")
        } catch (_: Exception) {
        }
    }
}
