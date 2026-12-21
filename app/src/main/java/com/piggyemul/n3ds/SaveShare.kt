package com.piggyemul.n3ds

import android.content.Context
import android.system.Os
import android.util.Log
import com.piggyemul.n3ds.az.AzConfig
import java.io.File

/**
 * 게임 안 세이브를 일반 실행(Azahar)과 리컴파일 실행(포켓네이티브)이 같이 쓰게 한다.
 *
 * 두 엔진 모두 세이브를 "파일들이 든 폴더 + 16바이트 포맷 정보" 로 같은 모양으로 둔다. 위치만 다르다.
 * - Azahar: az/sdmc/Nintendo 3DS/<0x32>/<0x32>/title/<hi>/<lo>/data/00000001/ 와 00000001.metadata
 * - 포켓네이티브: games/<key>/data/user/savedata/<TID>/ 와 <TID>.format
 * 진짜 데이터는 Azahar 쪽에 두고, 포켓네이티브 쪽은 거기를 가리키는 심볼릭 링크로 만든다.
 * 양쪽에 따로 세이브가 이미 있으면 더 최근 것을 쓰고, 나머지는 지우지 않고 옆에 백업해 둔다.
 */
object SaveShare {
    private const val TAG = "PiggySave"
    private const val ZEROS = "00000000000000000000000000000000"

    private var logFile: File? = null

    /** 이 기기들은 앱의 I/W 로그를 버려서, 진단은 파일(Android/data/<앱>/files/save-share.log)과 E 로그로. */
    private fun note(text: String) {
        Log.e(TAG, text)
        try { logFile?.appendText("${java.util.Date()} $text\n") } catch (_: Exception) {}
    }

    fun link(context: Context, rom: Rom) {
        logFile = context.getExternalFilesDir(null)?.let { File(it, "save-share.log") }
        val tid = rom.titleId ?: return
        try {
            val id = tid.toULong(16)
            val hi = String.format("%08x", (id shr 32).toLong())
            val lo = String.format("%08x", (id and 0xFFFFFFFFu).toLong())
            val azData = File(AzConfig.userDir(context), "sdmc/Nintendo 3DS/$ZEROS/$ZEROS/title/$hi/$lo/data")
            val azDir = File(azData, "00000001")
            val azMeta = File(azData, "00000001.metadata")
            val zkBase = File(Library.gameDir(context, rom), "data/user/savedata")
            val zkDir = File(zkBase, tid.uppercase())
            val zkMeta = File(zkBase, tid.uppercase() + ".format")
            note("link $tid az=${azData.path} [${azData.list()?.joinToString() ?: "없음"}] zk=${zkBase.path} [${zkBase.list()?.joinToString() ?: "없음"}]")
            azData.mkdirs()
            zkBase.mkdirs()
            share(azDir, zkDir, directory = true)
            share(azMeta, zkMeta, directory = false)
        } catch (e: Exception) {
            // 세이브 공유가 안 돼도 게임은 켜져야 한다
            note("save share failed for $tid: $e")
        }
    }

    /** real(Azahar 쪽)을 진짜로 두고 link(포켓네이티브 쪽)를 real로의 심볼릭 링크로. */
    private fun share(real: File, link: File, directory: Boolean) {
        val linkPath = link.toPath()
        val isLink = java.nio.file.Files.isSymbolicLink(linkPath)
        note("share real=${real.path} (${describe(real)}) link=${link.path} (${if (isLink) "link->" + Os.readlink(link.path) else describe(link)})")
        // 앞 버전이 빈 폴더를 이기게 해서 진짜 세이브를 백업으로 치웠을 수 있다: 비어 있으면 가장 최근 백업을 되살린다
        if (!hasData(real)) restoreBackup(real)
        if (isLink) {
            if (Os.readlink(link.path) == real.path) return
            link.delete()
        } else if (link.exists()) {
            val stamp = System.currentTimeMillis()
            when {
                // 포켓네이티브 쪽이 비어 있으면 그냥 치운다(빈 쪽은 절대 이기지 않음)
                !hasData(link) -> if (link.isDirectory) link.deleteRecursively() else link.delete()
                !hasData(real) -> {
                    if (real.exists()) real.renameTo(File(real.path + ".empty-$stamp"))
                    if (!link.renameTo(real)) { note("could not move ${link.path}"); return }
                }
                // 둘 다 세이브가 있으면 최근 것, 다른 하나는 백업
                newest(link) > newest(real) -> {
                    real.renameTo(File(real.path + ".backup-$stamp"))
                    link.renameTo(real)
                }
                else -> link.renameTo(File(link.path + ".backup-$stamp"))
            }
        }
        if (directory) real.mkdirs()
        if (!directory && !real.exists()) return // 포맷 정보는 게임이 처음 저장할 때 생긴다
        if (!java.nio.file.Files.exists(linkPath, java.nio.file.LinkOption.NOFOLLOW_LINKS)) {
            Os.symlink(real.path, link.path)
            note("linked ${link.path} -> ${real.path}")
        }
    }

    private fun hasData(file: File): Boolean =
        if (file.isDirectory) file.walkTopDown().any { it.isFile && it.length() > 0 } else file.isFile && file.length() > 0

    private fun describe(file: File): String = when {
        !file.exists() -> "없음"
        file.isDirectory -> "폴더, 파일 ${file.walkTopDown().count { it.isFile }}개"
        else -> "파일 ${file.length()}B"
    }

    private fun restoreBackup(real: File) {
        val parent = real.parentFile ?: return
        val backup = parent.listFiles { f -> f.name.startsWith(real.name + ".backup-") && hasData(f) }
            ?.maxByOrNull { it.name.substringAfterLast('-').toLongOrNull() ?: 0L } ?: return
        if (real.exists()) real.renameTo(File(real.path + ".empty-" + System.currentTimeMillis()))
        if (backup.renameTo(real)) note("restored ${backup.path} -> ${real.path}")
    }

    private fun newest(file: File): Long {
        if (!file.isDirectory) return file.lastModified()
        return file.walkTopDown().maxOfOrNull { it.lastModified() } ?: 0L
    }
}
