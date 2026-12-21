package com.piggyemul.n3ds

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.File

/** SMDH의 48x48 아이콘(RGB565, 8x8 타일 + Z 순서)을 PNG로 캐시해 둔다. */
object Icons {
    fun file(context: Context, id: String) = File(File(context.cacheDir, "icons"), "$id.png")

    fun load(context: Context, id: String?): Bitmap? = id?.let { file(context, it) }?.takeIf { it.isFile }?.let { BitmapFactory.decodeFile(it.path) }

    fun save(context: Context, id: String, raw: ByteArray) {
        val out = file(context, id)
        if (out.isFile) return
        val pixels = IntArray(48 * 48)
        var i = 0
        for (ty in 0 until 6) for (tx in 0 until 6) for (p in 0 until 64) {
            val x = (p and 1) or ((p shr 1) and 2) or ((p shr 2) and 4)
            val y = ((p shr 1) and 1) or ((p shr 2) and 2) or ((p shr 3) and 4)
            val v = (raw[i].toInt() and 0xFF) or ((raw[i + 1].toInt() and 0xFF) shl 8)
            i += 2
            val r = (v shr 11 and 0x1F) * 255 / 31
            val g = (v shr 5 and 0x3F) * 255 / 63
            val b = (v and 0x1F) * 255 / 31
            pixels[(ty * 8 + y) * 48 + tx * 8 + x] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
        }
        out.parentFile?.mkdirs()
        val bmp = Bitmap.createBitmap(pixels, 48, 48, Bitmap.Config.ARGB_8888)
        File(out.path + ".part").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        File(out.path + ".part").renameTo(out)
    }
}
