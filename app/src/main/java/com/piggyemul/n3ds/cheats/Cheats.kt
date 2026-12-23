package com.piggyemul.n3ds.cheats

import android.content.Context
import java.io.File

/**
 * 치트 파일: Citra/Azahar 형식 files/cheats/<TID>.txt.
 * 리컴파일 엔진(frontend/src/cheats.rs)과 일반 실행 코어가 같은 파일을 읽고 쓴다.
 *   [이름]
 *   *citra_enabled      ← 켜진 치트
 *   *메모
 *   XXXXXXXX YYYYYYYY
 */
object Cheats {
    const val ENABLED = "*citra_enabled"

    class Cheat(var name: String, var enabled: Boolean, val notes: MutableList<String> = ArrayList(), val codes: MutableList<String> = ArrayList())

    fun dir(context: Context) = File(context.filesDir, "cheats")

    /** 타이틀 ID가 없는 롬(키가 x로 시작)은 치트 파일이 없다. */
    fun file(context: Context, titleId: String?): File? =
        titleId?.takeIf { it.length == 16 && it.all { c -> c.isLetterOrDigit() } }?.let { File(dir(context), it.uppercase() + ".txt") }

    fun parse(text: String): List<Cheat> {
        val list = ArrayList<Cheat>()
        var name = ""
        var enabled = false
        var notes = ArrayList<String>()
        var codes = ArrayList<String>()
        fun flush() {
            if (codes.isNotEmpty()) list.add(Cheat(name, enabled, notes, codes))
            enabled = false; notes = ArrayList(); codes = ArrayList()
        }
        for (raw in text.trimStart('\uFEFF').lines()) {
            val line = raw.replace("\u0000", "").trim()
            when {
                line.length >= 2 && line.startsWith('[') -> { flush(); name = line.substring(1, line.length - 1) }
                line.startsWith('*') -> if (line == ENABLED) enabled = true else notes.add(line.substring(1))
                line.isNotEmpty() -> codes.add(line)
            }
        }
        flush()
        return list
    }

    fun load(f: File?): MutableList<Cheat> = if (f == null || !f.isFile) ArrayList() else try {
        val bytes = f.readBytes()
        val text = try {
            Charsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(bytes)).toString()
        } catch (_: Exception) { String(bytes, Charsets.ISO_8859_1) }
        parse(text).toMutableList()
    } catch (_: Exception) { ArrayList() }

    fun save(f: File, list: List<Cheat>) {
        val text = StringBuilder()
        for (c in list) {
            text.append('[').append(c.name).append("]\n")
            if (c.enabled) text.append(ENABLED).append('\n')
            for (n in c.notes) text.append('*').append(n).append('\n')
            for (code in c.codes) text.append(code).append('\n')
        }
        f.parentFile?.mkdirs()
        val tmp = File(f.path + ".tmp")
        tmp.writeText(text.toString())
        tmp.renameTo(f)
    }

    /** 코드 한 줄(8자리 16진수 두 개)이면 Citra처럼 대문자·한 칸 띄움으로. */
    fun code(line: String): String? {
        val w = line.trim().split(Regex("\\s+"))
        if (w.size != 2 || w.any { it.length != 8 || !it.all { c -> c.isDigit() || c.lowercaseChar() in 'a'..'f' } }) return null
        return w[0].uppercase() + " " + w[1].uppercase()
    }
}
