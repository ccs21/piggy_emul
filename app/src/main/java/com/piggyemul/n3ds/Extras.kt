package com.piggyemul.n3ds

import android.content.Context
import android.net.Uri
import java.io.File
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * 리컴파일 실행에 쓰는 업데이트·DLC 보관소: filesDir/extras/<게임 타이틀 ID>/
 * - update.cia: 그 게임의 가장 새 업데이트(CIA 그대로)
 * - dlc/<DLC 타이틀 ID>.cia: DLC
 * CIA 설치(일반 실행 엔진이 설치) 때 같이 넣어 둔다. 리컴파일할 때 업데이트를 합쳐 컴파일하고(게임 폴더의
 * game.update.3ds), DLC는 게임 폴더의 dlc/에 풀어서 리컴파일 엔진이 읽는다.
 */
object Extras {
    const val UPDATE_HIGH = 0x0004000EL
    const val DLC_HIGH = 0x0004008CL

    class Title(val id: Long, val version: Int) {
        val high get() = id ushr 32
        /** 이 업데이트·DLC의 게임 타이틀 ID(16자리 대문자, Rom.titleId와 같은 형식). */
        val game: String get() = String.format("%016X", (id and 0xFFFFFFFFL) or 0x0004000000000000L)
        val hex: String get() = String.format("%016X", id)
    }

    fun dir(context: Context, game: String) = File(File(context.filesDir, "extras"), game.uppercase())
    fun updateFile(context: Context, game: String) = File(dir(context, game), "update.cia")
    fun dlcFiles(context: Context, game: String): List<File> =
        File(dir(context, game), "dlc").listFiles { f -> f.name.endsWith(".cia") }?.sortedBy { it.name } ?: emptyList()

    /** 보관한 업데이트의 버전, 없으면 0. */
    fun updateVersion(context: Context, game: String?): Int {
        if (game == null) return 0
        val file = updateFile(context, game)
        return if (file.isFile) title(file)?.version ?: 0 else 0
    }

    /** 콘솔 타이틀 목록처럼 v1.2.0 형식. */
    fun versionText(version: Int) = "v${version shr 10}.${(version shr 4) and 0x3F}.${version and 0xF}"

    /** CIA의 타이틀 ID와 버전(TMD). CIA가 아니면 null. */
    fun title(file: File): Title? = try {
        FileInputStream(file).use { title(it.channel) }
    } catch (_: Exception) { null }

    private fun title(channel: java.nio.channels.FileChannel): Title? {
        fun read(at: Long, size: Int): ByteBuffer {
            val buffer = ByteBuffer.allocate(size)
            while (buffer.hasRemaining()) if (channel.read(buffer, at + buffer.position()) < 0) break
            buffer.flip()
            return buffer
        }
        val header = read(0, 0x20).order(ByteOrder.LITTLE_ENDIAN)
        if (header.remaining() < 0x20 || header.getInt(0) != 0x2020) return null
        fun align(at: Long) = (at + 63) and 63L.inv()
        val certificates = header.getInt(0x08).toLong() and 0xFFFFFFFFL
        val ticket = header.getInt(0x0C).toLong() and 0xFFFFFFFFL
        val ticketAt = align(align(0x2020) + certificates)
        val tmdAt = align(ticketAt + ticket)
        val tmd = read(tmdAt, 0x400).order(ByteOrder.BIG_ENDIAN)
        if (tmd.remaining() < 0x300) return null
        val signature = when (tmd.getInt(0)) {
            0x10000, 0x10003 -> 0x200 + 0x3C
            0x10001, 0x10004 -> 0x100 + 0x3C
            0x10002, 0x10005 -> 0x3C + 0x40
            else -> return null
        }
        val body = 4 + signature
        return Title(tmd.getLong(body + 0x40 + 0x0C), tmd.getShort(body + 0x40 + 0x5C).toInt() and 0xFFFF)
    }

    /**
     * 설치에 성공한 CIA를 리컴파일용으로 보관한다. 업데이트는 더 새 것만 남기고, DLC는 타이틀별로.
     * 게임 CIA 등 그 밖의 것은 보관하지 않는다. 보관했으면 true.
     */
    fun keep(context: Context, uri: Uri, progress: (Long, Long) -> Unit = { _, _ -> }): Boolean {
        val part = File(File(context.filesDir, "extras"), ".part")
        part.parentFile?.mkdirs()
        part.delete()
        try {
            val title = context.contentResolver.openFileDescriptor(uri, "r")?.use { fd ->
                FileInputStream(fd.fileDescriptor).use { title(it.channel) }
            } ?: return false
            val target = when (title.high) {
                UPDATE_HIGH -> updateFile(context, title.game).takeIf { !it.isFile || (title(it)?.version ?: -1) <= title.version }
                DLC_HIGH -> File(File(dir(context, title.game), "dlc"), title.hex + ".cia")
                else -> null
            } ?: return false
            context.contentResolver.openFileDescriptor(uri, "r")?.use { fd ->
                val total = fd.statSize
                FileInputStream(fd.fileDescriptor).use { input ->
                    part.outputStream().use { output ->
                        val buffer = ByteArray(4 shl 20)
                        var done = 0L
                        while (true) {
                            val n = input.read(buffer)
                            if (n <= 0) break
                            output.write(buffer, 0, n)
                            done += n
                            progress(done, total)
                        }
                    }
                }
            } ?: return false
            target.parentFile?.mkdirs()
            target.delete()
            return part.renameTo(target)
        } catch (_: Exception) {
            return false
        } finally {
            part.delete()
        }
    }

    /** 리컴파일 엔진에 넘길 업데이트 선택 줄(엔진 zakuro_fs::extras::lines 형식), 업데이트가 없으면 null. */
    fun picks(context: Context, game: String?): String? {
        if (game == null) return null
        val file = updateFile(context, game)
        val version = if (file.isFile) title(file)?.version else null
        version ?: return null
        return "${game.uppercase()}\tupdate ${version}\t${file.path}\t\t${versionText(version)}\n"
    }

    /** 게임 폴더의 dlc/를 보관한 DLC에 맞춰야 하면 true(새 DLC, 바뀐 DLC). */
    fun dlcStale(context: Context, game: String?, gameDir: File): Boolean {
        if (game == null) return false
        return dlcFiles(context, game).any { cia ->
            val tmd = File(File(File(gameDir, "dlc"), cia.nameWithoutExtension), "tmd")
            !tmd.isFile || tmd.lastModified() < cia.lastModified()
        }
    }
}
