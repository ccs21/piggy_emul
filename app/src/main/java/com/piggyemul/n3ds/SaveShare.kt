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

    fun link(context: Context, rom: Rom) {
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
            azData.mkdirs()
            zkBase.mkdirs()
            share(azDir, zkDir, directory = true)
            share(azMeta, zkMeta, directory = false)
        } catch (e: Exception) {
            // 세이브 공유가 안 돼도 게임은 켜져야 한다
            Log.e(TAG, "save share failed for $tid", e)
        }
    }

    /** real(Azahar 쪽)을 진짜로 두고 link(포켓네이티브 쪽)를 real로의 심볼릭 링크로. */
    private fun share(real: File, link: File, directory: Boolean) {
        val linkPath = link.toPath()
        val isLink = java.nio.file.Files.isSymbolicLink(linkPath)
        if (isLink) {
            if (Os.readlink(link.path) == real.path) return
            link.delete()
        } else if (link.exists()) {
            // 포켓네이티브 쪽에 진짜 세이브가 있다
            if (!real.exists()) {
                if (!link.renameTo(real)) {
                    Log.e(TAG, "could not move ${link.path} to ${real.path}")
                    return
                }
            } else {
                // 양쪽 모두 있음: 최근 것을 남기고 다른 하나는 백업
                val stamp = System.currentTimeMillis()
                if (newest(link) > newest(real)) {
                    real.renameTo(File(real.path + ".backup-$stamp"))
                    link.renameTo(real)
                } else {
                    link.renameTo(File(link.path + ".backup-$stamp"))
                }
            }
        }
        if (directory) real.mkdirs()
        if (!directory && !real.exists()) return // 포맷 정보는 게임이 처음 저장할 때 생긴다
        if (!java.nio.file.Files.exists(linkPath, java.nio.file.LinkOption.NOFOLLOW_LINKS)) {
            Os.symlink(real.path, link.path)
        }
    }

    private fun newest(file: File): Long {
        if (!file.isDirectory) return file.lastModified()
        return file.walkTopDown().maxOfOrNull { it.lastModified() } ?: 0L
    }
}
