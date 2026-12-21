package com.piggyemul.n3ds

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import java.io.InputStream

/** 롬 파일 하나: 어디 있는지, 3DS 타이틀 ID, 암호화 여부. 헤더만 읽는다. */
data class Rom(val uri: Uri, val fileName: String, val titleId: String?, val encrypted: Boolean) {
    /** 게임 폴더 이름: 타이틀 ID(엔진이 code/<id>.so를 찾는 열쇠), 모르면 파일 이름에서 만든 값. */
    val key: String get() = titleId ?: ("x" + Integer.toHexString(fileName.lowercase().hashCode()).padStart(8, '0').uppercase())
    val displayName: String get() = fileName.substringBeforeLast('.').replace('_', ' ')

    companion object {
        val EXTENSIONS = setOf("3ds", "cci", "cxi", "cia", "app")

        fun isRom(name: String) = name.substringAfterLast('.', "").lowercase() in EXTENSIONS

        fun read(context: Context, uri: Uri, knownName: String? = null): Rom {
            val name = knownName ?: nameOf(context, uri)
            var id: String? = null
            var encrypted = false
            try {
                context.contentResolver.openInputStream(uri)?.use { input ->
                    val header = Header(input)
                    header.parse()
                    id = header.titleId
                    encrypted = header.encrypted
                }
            } catch (_: Exception) {
            }
            return Rom(uri, name, id, encrypted)
        }

        fun nameOf(context: Context, uri: Uri): String {
            if (uri.scheme == "file") return uri.lastPathSegment ?: "game.3ds"
            try {
                context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                    if (it.moveToFirst()) return it.getString(0)
                }
            } catch (_: Exception) {
            }
            return uri.lastPathSegment?.substringAfterLast('/') ?: "game.3ds"
        }
    }

    /** NCSD(.3ds/.cci) 또는 NCCH(.cxi/.app) 헤더에서 프로그램 ID와 암호화 플래그를 읽는다. */
    private class Header(private val input: InputStream) {
        var titleId: String? = null
        var encrypted = false
        private var pos = 0L

        private fun readAt(offset: Long, size: Int): ByteArray? {
            if (offset < pos) return null
            var skip = offset - pos
            while (skip > 0) {
                val s = input.skip(skip)
                if (s <= 0) return null
                skip -= s; pos += s
            }
            val buf = ByteArray(size)
            var got = 0
            while (got < size) {
                val r = input.read(buf, got, size - got)
                if (r <= 0) return null
                got += r
            }
            pos += size
            return buf
        }

        private fun le32(b: ByteArray, o: Int) =
            (b[o].toLong() and 0xFF) or ((b[o + 1].toLong() and 0xFF) shl 8) or
                ((b[o + 2].toLong() and 0xFF) shl 16) or ((b[o + 3].toLong() and 0xFF) shl 24)

        fun parse() {
            val first = readAt(0, 0x200) ?: return
            val magic = String(first, 0x100, 4, Charsets.US_ASCII)
            val ncch: ByteArray = when (magic) {
                "NCSD" -> {
                    val offset = le32(first, 0x120) * 0x200
                    readAt(offset, 0x200) ?: return
                }
                "NCCH" -> first
                else -> return
            }
            if (String(ncch, 0x100, 4, Charsets.US_ASCII) != "NCCH") return
            // 프로그램 ID: +0x118, 8바이트 리틀 엔디언
            var id = 0L
            for (i in 7 downTo 0) id = (id shl 8) or (ncch[0x118 + i].toLong() and 0xFF)
            titleId = String.format("%016X", id)
            // 플래그 +0x188..: [7]의 0x04 = NoCrypto
            encrypted = (ncch[0x188 + 7].toInt() and 0x04) == 0
        }
    }
}
