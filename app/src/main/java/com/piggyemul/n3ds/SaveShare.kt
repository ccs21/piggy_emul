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
 * - 포켓네이티브: saves/<key>/user/savedata/<TID>/ 와 <TID>.format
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
        try { logFile?.appendText("${java.util.Date()} ${text}\n") } catch (_: Exception) {}
    }

    /**
     * 시험용 세이브 백업: adb로 Android/data/<앱>/files/backup.txt 에 title/<hi>/<lo>/data 나 extdata/<hi>/<lo> 줄을 넣고
     * 앱을 켜면 그 폴더를 files/backup/ 아래로 복사한다. 읽기만 하고, 파일이 없으면 아무것도 안 한다.
     */
    fun backup(context: Context) {
        val outside = context.getExternalFilesDir(null) ?: return
        val asked = File(outside, "backup.txt")
        if (!asked.isFile) return
        logFile = File(outside, "save-share.log")
        val base = File(AzConfig.userDir(context), "sdmc/Nintendo 3DS/${ZEROS}/${ZEROS}")
        val shape = Regex("(title/[0-9a-f]{8}/[0-9a-f]{8}/data|extdata/[0-9a-fA-F]{8}/[0-9a-fA-F]{8})")
        try {
            for (line in asked.readLines().map { it.trim() }.filter { shape.matches(it) }) {
                val from = File(base, line)
                val to = File(outside, "backup/${line}")
                val done = from.isDirectory && !to.exists() && from.copyRecursively(to)
                note("backup ${line}: ${if (done) "${to.walk().filter { it.isFile }.count()} files, ${to.walk().filter { it.isFile }.sumOf { it.length() }} bytes of ${from.walk().filter { it.isFile }.sumOf { it.length() }}" else "not copied, there ${from.isDirectory}, copied before ${to.exists()}"}")
            }
            asked.renameTo(File(outside, "backup-done.txt"))
        } catch (e: Exception) {
            note("backup failed: ${e}")
        }
    }

    fun link(context: Context, rom: Rom) {
        logFile = context.getExternalFilesDir(null)?.let { File(it, "save-share.log") }
        val tid = rom.titleId ?: return
        try {
            val id = tid.toULong(16)
            val hi = String.format("%08x", (id shr 32).toLong())
            val lo = String.format("%08x", (id and 0xFFFFFFFFu).toLong())
            val azData = File(AzConfig.userDir(context), "sdmc/Nintendo 3DS/${ZEROS}/${ZEROS}/title/${hi}/${lo}/data")
            val azDir = File(azData, "00000001")
            val azMeta = File(azData, "00000001.metadata")
            val zkBase = File(Library.dataDir(context, rom), "user/savedata")
            val zkDir = File(zkBase, tid.uppercase())
            val zkMeta = File(zkBase, tid.uppercase() + ".format")
            note("link ${tid} az=${azData.path} [${azData.list()?.joinToString() ?: L.t("없음")}] zk=${zkBase.path} [${zkBase.list()?.joinToString() ?: L.t("없음")}]")
            azData.mkdirs()
            zkBase.mkdirs()
            share(azDir, zkDir, directory = true)
            share(azMeta, zkMeta, directory = false)
            shareExtdata(context, rom)
        } catch (e: Exception) {
            // 세이브 공유가 안 돼도 게임은 켜져야 한다
            note("save share failed for ${tid}: ${e}")
        }
    }

    /**
     * 확장 세이브(extdata). 몬헌처럼 본 세이브를 여기 두는 게임이 있다.
     * - Azahar: az/sdmc/Nintendo 3DS/<0x32>/<0x32>/extdata/<HI8>/<LO8>/user/ 와 .../metadata
     * - 포켓네이티브: saves/<key>/user/extdata/<HI8LO8>/ 와 <HI8LO8>.format
     * 게임마다 extdata ID를 알 수 없어서, 양쪽에 있는 것을 모두 맞춘다.
     */
    private fun shareExtdata(context: Context, rom: Rom) {
        val az = File(AzConfig.userDir(context), "sdmc/Nintendo 3DS/${ZEROS}/${ZEROS}/extdata")
        val zk = File(Library.dataDir(context, rom), "user/extdata")
        zk.mkdirs()
        note("extdata az=[${az.listFiles()?.flatMap { h -> h.list()?.map { h.name + "/" + it } ?: emptyList() }?.joinToString() ?: L.t("없음")}] zk=[${zk.list()?.joinToString() ?: L.t("없음")}]")
        // 포켓네이티브에만 있는 확장 세이브는 Azahar 자리로 옮긴다
        zk.listFiles()?.forEach { f ->
            val id = f.name
            if (id.length != 16 || !f.isDirectory || java.nio.file.Files.isSymbolicLink(f.toPath())) return@forEach
            val home = File(az, id.substring(0, 8) + "/" + id.substring(8))
            val user = File(home, "user")
            if (!hasData(user) && hasData(f)) {
                home.mkdirs()
                if (user.exists()) user.deleteRecursively()
                if (f.renameTo(user)) note("moved extdata ${f.path} -> ${user.path}")
                val format = File(zk, "${id}.format")
                val meta = File(home, "metadata")
                if (format.isFile && !java.nio.file.Files.isSymbolicLink(format.toPath()) && !meta.exists()) format.renameTo(meta)
            }
        }
        // Azahar 쪽 확장 세이브마다 포켓네이티브 자리에 링크
        az.listFiles()?.forEach { hi ->
            hi.listFiles()?.forEach { lo ->
                val user = File(lo, "user")
                if (!user.isDirectory) return@forEach
                val id = (hi.name + lo.name).uppercase()
                share(user, File(zk, id), directory = true)
                share(File(lo, "metadata"), File(zk, "${id}.format"), directory = false)
            }
        }
    }

    /** real(Azahar 쪽)을 진짜로 두고 link(포켓네이티브 쪽)를 real로의 심볼릭 링크로. */
    private fun share(real: File, link: File, directory: Boolean) {
        val linkPath = link.toPath()
        val isLink = java.nio.file.Files.isSymbolicLink(linkPath)
        note("share real=${real.path} (${describe(real)}) link=${link.path} (${if (isLink) "link->" + Os.readlink(link.path) else describe(link)})")
        // 앞 버전(0.3.4~0.3.8)은 "최근 것"을 이기게 해서 일반 실행 세이브를 .backup-으로 치웠을 수 있다.
        // 그런 백업이 있으면 한 번 되살린다(지금 것은 .zk-backup-으로).
        restoreBackup(real)
        if (isLink) {
            if (Os.readlink(link.path) == real.path) return
            link.delete()
        } else if (link.exists()) {
            val stamp = System.currentTimeMillis()
            when {
                // 포켓네이티브 쪽이 비어 있으면 그냥 치운다(빈 쪽은 절대 이기지 않음)
                !hasData(link) -> if (link.isDirectory) link.deleteRecursively() else link.delete()
                !hasData(real) -> {
                    if (real.exists()) real.renameTo(File(real.path + ".empty-${stamp}"))
                    if (!link.renameTo(real)) { note("could not move ${link.path}"); return }
                }
                // 둘 다 있으면 일반 실행(Azahar) 쪽이 이긴다. 리컴파일 모드는 게임을 켜기만 해도
                // 새 확장 세이브를 만들어서 "최근 것"이 진짜 진행이 아니다. 다른 쪽은 지우지 않고 백업.
                else -> {
                    link.renameTo(File(link.path + ".zk-backup-${stamp}"))
                    note("both had data: kept ${real.path}, moved ${link.path} aside")
                }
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
        !file.exists() -> L.t("없음")
        file.isDirectory -> L.f("폴더, 파일 {0}개", file.walkTopDown().count { it.isFile })
        else -> L.f("파일 {0}B", file.length())
    }

    private fun restoreBackup(real: File) {
        val parent = real.parentFile ?: return
        val backup = parent.listFiles { f -> f.name.startsWith(real.name + ".backup-") && hasData(f) }
            ?.maxByOrNull { it.name.substringAfterLast('-').toLongOrNull() ?: 0L } ?: return
        if (real.exists()) real.renameTo(File(real.path + ".zk-backup-" + System.currentTimeMillis()))
        if (backup.renameTo(real)) note("restored ${backup.path} -> ${real.path}")
    }

    private fun titleParts(tid: String): Pair<String, String> {
        val id = tid.toULong(16)
        return String.format("%08x", (id shr 32).toLong()) to String.format("%08x", (id and 0xFFFFFFFFu).toLong())
    }

    /**
     * 이 게임의 세이브만: 일반 실행 세이브, 롬 확장 헤더에 적힌 확장 세이브, 리컴파일 실행 쪽의 같은 ID 링크·백업.
     * 용량 표시와 지우기가 이 목록 하나만 쓴다.
     *
     * 리컴파일 실행 쪽 user/extdata 의 이름을 이 게임 것으로 여기면 안 된다: shareExtdata가 기기에 있는 모든 게임의
     * 확장 세이브를 거기에 링크해 둔다(1.2.1·1.2.2에서 다른 게임의 세이브가 지워졌다).
     * 헤더에서 ID를 못 읽으면 확장 세이브는 건드리지 않는다.
     */
    private fun saveTargets(context: Context, rom: Rom): List<File> {
        val tid = rom.titleId ?: return emptyList()
        val (hi, lo) = titleParts(tid)
        val sdmc = File(AzConfig.userDir(context), "sdmc/Nintendo 3DS/${ZEROS}/${ZEROS}")
        val user = File(Library.dataDir(context, rom), "user")
        fun own(folder: String, id: String) =
            File(user, folder).listFiles { f -> f.name == id || f.name.startsWith("${id}.") }?.toList() ?: emptyList()
        val targets = mutableListOf(File(sdmc, "title/${hi}/${lo}/data"))
        targets += own("savedata", tid.uppercase())
        Rom.extdataId(context, rom)?.let {
            val id = String.format("%016x", it)
            targets += File(sdmc, "extdata/${id.substring(0, 8)}/${id.substring(8)}")
            targets += own("extdata", id.uppercase())
        }
        return targets.filter { java.nio.file.Files.exists(it.toPath(), java.nio.file.LinkOption.NOFOLLOW_LINKS) }
    }

    /** 게임 세이브가 차지하는 용량(바이트). 없으면 0. 링크는 세지 않는다. */
    fun saveSize(context: Context, rom: Rom): Long = saveTargets(context, rom)
        .filter { !java.nio.file.Files.isSymbolicLink(it.toPath()) }
        .sumOf { t -> t.walkTopDown().filter { java.nio.file.Files.isRegularFile(it.toPath(), java.nio.file.LinkOption.NOFOLLOW_LINKS) }.sumOf { it.length() } }

    /** 지우기 전에 무엇을 지울지 기록만 한다(save-share.log). */
    fun logTargets(context: Context, rom: Rom) {
        logFile = context.getExternalFilesDir(null)?.let { File(it, "save-share.log") }
        note("save targets of ${rom.titleId}: ${saveTargets(context, rom).joinToString { it.path }}")
    }

    /**
     * 게임 세이브를 지운다. 백업(.backup-, .zk-backup-)도 지워야 다음 실행 때 되살아나지 않는다. 상태 저장은 남긴다.
     */
    fun delete(context: Context, rom: Rom) {
        logTargets(context, rom)
        for (target in saveTargets(context, rom)) {
            // 링크는 링크만 지운다(가리키는 곳은 목록에 따로 있을 때만 지워진다)
            if (java.nio.file.Files.isSymbolicLink(target.toPath())) target.delete() else target.deleteRecursively()
        }
        note("deleted saves of ${rom.titleId}")
    }

    private fun newest(file: File): Long {
        if (!file.isDirectory) return file.lastModified()
        return file.walkTopDown().maxOfOrNull { it.lastModified() } ?: 0L
    }
}
