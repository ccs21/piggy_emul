package com.piggyemul.n3ds

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import java.io.InputStream

/** 롬 파일 하나: 어디 있는지, 3DS 타이틀 ID, 암호화 여부. 헤더만 읽는다. */
data class Rom(val uri: Uri, val fileName: String, val titleId: String?, val encrypted: Boolean, val title: String? = null) {
    /** 게임 폴더 이름: 타이틀 ID(엔진이 code/<id>.so를 찾는 열쇠), 모르면 파일 이름에서 만든 값. */
    val key: String get() = titleId ?: ("x" + Integer.toHexString(fileName.lowercase().hashCode()).padStart(8, '0').uppercase())
    val displayName: String get() = title ?: fileName.substringBeforeLast('.').replace('_', ' ')

    companion object {
        val EXTENSIONS = setOf("3ds", "cci", "cxi", "cia", "app")

        fun isRom(name: String) = name.substringAfterLast('.', "").lowercase() in EXTENSIONS

        fun read(context: Context, uri: Uri, knownName: String? = null): Rom {
            val name = knownName ?: nameOf(context, uri)
            var id: String? = null
            var encrypted = false
            var title: String? = null
            try {
                context.contentResolver.openInputStream(uri)?.use { input ->
                    val header = Header(input)
                    header.parse()
                    id = header.titleId
                    encrypted = header.encrypted
                    title = header.title
                    header.icon?.let { Icons.save(context, id ?: return@let, it) }
                }
            } catch (e: Exception) {
                android.util.Log.w("Piggy", "헤더를 읽을 수 없음: ${name}", e)
            }
            return Rom(uri, name, id, encrypted, title)
        }

        /** 게임을 켤 때 쓰는 정보: 지역 잠금 비트(모르면 null), New 3DS 기능 여부(0 없음, 1 강화, 2 New 3DS 메모리 모드 필요). */
        fun details(context: Context, uri: Uri): Pair<Int?, Int> = try {
            context.contentResolver.openInputStream(uri)?.use { input ->
                val header = Header(input)
                header.parse()
                header.regions to when {
                    header.n3dsFlag2 and 0x0F != 0 -> 2
                    header.n3dsFlag1 and 0x03 != 0 -> 1
                    else -> 0
                }
            } ?: (null to 0)
        } catch (e: Exception) {
            null to 0
        }

        /** ExeFS의 "banner"(CBMD, 압축된 3D 배너) 원본. 암호화된 롬·CIA·없으면 null. */
        fun banner(context: Context, uri: Uri): ByteArray? = try {
            context.contentResolver.openInputStream(uri)?.use { input ->
                val header = Header(input)
                header.wantBanner = true
                header.parse()
                header.banner
            }
        } catch (e: Exception) {
            null
        }

        /** 확장 헤더의 확장 세이브(extdata) ID. 없거나 진짜 암호화된 롬이면 null. */
        fun extdataId(context: Context, rom: Rom): Long? = try {
            if (rom.encrypted) null else context.contentResolver.openInputStream(rom.uri)?.use { input ->
                fun read(size: Int): ByteArray? {
                    val b = ByteArray(size); var got = 0
                    while (got < size) { val r = input.read(b, got, size - got); if (r <= 0) return null; got += r }
                    return b
                }
                fun skip(n: Long): Boolean { var left = n; while (left > 0) { val s = input.skip(left); if (s <= 0) return false; left -= s }; return true }
                fun le32(b: ByteArray, o: Int) = (b[o].toLong() and 0xFF) or ((b[o + 1].toLong() and 0xFF) shl 8) or
                    ((b[o + 2].toLong() and 0xFF) shl 16) or ((b[o + 3].toLong() and 0xFF) shl 24)
                val first = read(0x200) ?: return@use null
                val ncch = when (String(first, 0x100, 4, Charsets.US_ASCII)) {
                    "NCSD" -> { if (!skip(le32(first, 0x120) * 0x200 - 0x200)) return@use null; read(0x200) ?: return@use null }
                    "NCCH" -> first
                    else -> return@use null
                }
                if (String(ncch, 0x100, 4, Charsets.US_ASCII) != "NCCH" || le32(ncch, 0x180) < 0x400) return@use null
                val ex = read(0x400) ?: return@use null
                // ARM11 로컬 능력의 저장소 정보: +0x230 확장 세이브 ID, +0x24F 비트1 = 다른 뜻으로 씀
                if (ex[0x24F].toInt() and 0x02 != 0) return@use null
                val id = le32(ex, 0x230) or (le32(ex, 0x234) shl 32)
                if (id == 0L) null else id
            }
        } catch (_: Exception) { null }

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
        var title: String? = null
        var icon: ByteArray? = null
        var wantBanner = false
        var banner: ByteArray? = null
        /** SMDH 지역 잠금 비트(일본 1, 미국 2, 유럽 4, 호주 8, 중국 0x10, 한국 0x20, 대만 0x40). */
        var regions: Int? = null
        /** 확장 헤더 ARM11 플래그: flag1(L2 캐시·804MHz), flag2(New 3DS 메모리 모드). */
        var n3dsFlag1 = 0
        var n3dsFlag2 = 0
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
            val ncchOffset = if (magic == "NCSD") le32(first, 0x120) * 0x200 else 0L
            // "암호화됨" 표시만 남은 이미 풀린 롬: 확장 헤더 jump_id(+0x1C8) 하위 32비트 = 프로그램 ID
            if (encrypted && le32(ncch, 0x180) > 0) {
                val ex = readAt(ncchOffset + 0x200, 0x200)
                if (ex != null && le32(ex, 0x1C8) == le32(ncch, 0x118)) encrypted = false
            }
            if (encrypted) return
            // ExeFS의 "icon"(SMDH): 게임 제목과 48x48 아이콘
            // 확장 헤더(NCCH 바로 뒤): ARM11 로컬 시스템 능력의 New 3DS 플래그
            if (le32(ncch, 0x180) >= 0x400) {
                readAt(ncchOffset + 0x200, 0x400)?.let { ex ->
                    n3dsFlag1 = ex[0x20C].toInt() and 0xFF
                    n3dsFlag2 = ex[0x20D].toInt() and 0xFF
                }
            }
            val exefs = ncchOffset + le32(ncch, 0x1A0) * 0x200
            if (exefs == ncchOffset) return
            val head = readAt(exefs, 0x200) ?: return
            if (wantBanner) {
                for (i in 0 until 10) {
                    if (String(head, i * 16, 8, Charsets.US_ASCII).trimEnd('\u0000') != "banner") continue
                    val off = le32(head, i * 16 + 8)
                    val size = le32(head, i * 16 + 12)
                    if (size <= 0 || size > 8L * 1024 * 1024) return
                    banner = readAt(exefs + 0x200 + off, size.toInt())
                    return
                }
                return
            }
            for (i in 0 until 10) {
                val fname = String(head, i * 16, 8, Charsets.US_ASCII).trimEnd('\u0000')
                if (fname == "icon") {
                    val off = le32(head, i * 16 + 8)
                    val smdh = readAt(exefs + 0x200 + off, 0x36C0) ?: return
                    if (String(smdh, 0, 4, Charsets.US_ASCII) != "SMDH") return
                    title = smdhTitle(smdh)
                    regions = le32(smdh, 0x2018).toInt()
                    icon = smdh.copyOfRange(0x24C0, 0x24C0 + 48 * 48 * 2)
                    return
                }
            }
        }

        /** 기기 언어에 맞는 긴 제목(없으면 영어, 일본어 순). 줄바꿈은 공백으로. */
        private fun smdhTitle(smdh: ByteArray): String? {
            val lang = java.util.Locale.getDefault().language
            val order = when (lang) { "ko" -> listOf(7, 1, 0); "ja" -> listOf(0, 1); "zh" -> listOf(6, 1, 0); else -> listOf(1, 0) }
            for (l in order) {
                val base = 0x8 + l * 0x200
                val long = String(smdh, base + 0x80, 0x100, Charsets.UTF_16LE).trimEnd('\u0000').trim()
                val short = String(smdh, base, 0x80, Charsets.UTF_16LE).trimEnd('\u0000').trim()
                val t = long.ifEmpty { short }
                if (t.isNotEmpty()) return t.replace('\n', ' ')
            }
            return null
        }
    }
}
