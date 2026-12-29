package com.piggyemul.n3ds

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.provider.DocumentsContract
import io.github.pocketnative.Files
import java.io.File

/**
 * Piggy가 게임을 두는 곳과 게임별 설정.
 *
 * - 롬: SD카드 그대로(복사하지 않음). 사용자가 고른 롬 폴더(SAF 트리)를 기억한다.
 * - 게임 폴더(리컴파일 엔진): 내장 앱 저장소 games/<title id>/ (세이브, 엔진 설정, 셰이더 기록, 로그).
 *   game.3ds를 롬 fd로 잇는 심볼릭 링크가 필요해서 내장 저장소에 둔다(외부 저장소는 링크 불가).
 * - 일반 실행 엔진(Azahar 코어) 폴더: 내장 앱 저장소 az/ (config, sdmc, nand, sysdata, 셰이더).
 * - 리컴파일 결과: 내장 앱 저장소 code/<title id>.so (안드로이드가 코드를 읽는 유일한 곳).
 */
object Library {
    /** 게임(:az 프로세스) 메뉴에서도 설정을 바꾸므로 프로세스 간에 다시 읽는 모드로 연다. */
    @Suppress("DEPRECATION")
    fun prefs(context: Context): SharedPreferences = context.getSharedPreferences("piggy", Context.MODE_MULTI_PROCESS)

    fun gamesDir(context: Context): File = File(context.filesDir, "games")
    fun gameDir(context: Context, rom: Rom): File = File(gamesDir(context), rom.key)

    /** 리컴파일 엔진(0.7+)의 세이브·설정·로그 폴더: filesDir/saves/<id>. 예전(games/<id>/data)은 migrateData가 옮긴다. */
    fun dataDir(context: Context, rom: Rom): File = File(File(context.filesDir, "saves"), rom.key)

    /** 엔진 0.6 시절 games/<id>/data 를 saves/<id> 로 한 번 옮긴다. */
    fun migrateData(context: Context, rom: Rom) {
        val old = File(gameDir(context, rom), "data")
        val new = dataDir(context, rom)
        if (old.isDirectory && !new.exists()) {
            new.parentFile?.mkdirs()
            if (!old.renameTo(new)) android.util.Log.e("PiggyLib", "could not move ${old} to ${new}")
        }
    }
    fun codeFile(context: Context, rom: Rom): File = File(File(context.filesDir, "code"), rom.key + ".so")
    private fun codeOff(context: Context, rom: Rom): File = File(File(context.filesDir, "code"), rom.key + ".so.off")
    fun keysFile(context: Context): File = File(context.filesDir, "aes_keys.txt")

    // ── 게임별 설정 (전역 값 + 게임별 값, 게임별 값이 우선) ──
    fun global(context: Context, key: String, default: Boolean) = prefs(context).getBoolean("global.${key}", default)
    fun setGlobal(context: Context, key: String, value: Boolean) = prefs(context).edit().putBoolean("global.${key}", value).apply()
    fun forGame(context: Context, rom: Rom, key: String, default: Boolean): Boolean {
        val p = prefs(context)
        val own = "game.${rom.key}.${key}"
        return if (p.contains(own)) p.getBoolean(own, default) else global(context, key, default)
    }
    fun hasOwn(context: Context, rom: Rom, key: String) = prefs(context).contains("game.${rom.key}.${key}")
    fun setForGame(context: Context, rom: Rom, key: String, value: Boolean?) {
        val e = prefs(context).edit()
        if (value == null) e.remove("game.${rom.key}.${key}") else e.putBoolean("game.${rom.key}.${key}", value)
        e.apply()
    }
    fun globalStr(context: Context, key: String, default: String): String =
        prefs(context).getString("global.${key}", default) ?: default
    fun setGlobalStr(context: Context, key: String, value: String) = prefs(context).edit().putString("global.${key}", value).apply()
    /** 게임별 문자열 설정: key가 null(게임을 모를 때)이면 전역 값. */
    fun forGameStr(context: Context, gameKey: String?, key: String, default: String): String {
        val p = prefs(context)
        val own = "game.${gameKey}.${key}"
        return if (gameKey != null && p.contains(own)) p.getString(own, default) ?: default else globalStr(context, key, default)
    }
    fun forGameKey(context: Context, gameKey: String?, key: String, default: Boolean): Boolean {
        val p = prefs(context)
        val own = "game.${gameKey}.${key}"
        return if (gameKey != null && p.contains(own)) p.getBoolean(own, default) else global(context, key, default)
    }

    fun orientation(context: Context): String = prefs(context).getString("orientation", "auto") ?: "auto"

    /** 실행 모드: 리컴파일 실행(처음 한 번 기기에서 리컴파일) 또는 일반 실행. 기본값은 설정의 전역 값(처음엔 일반). */
    fun recompile(context: Context, rom: Rom) = forGame(context, rom, "recompile", false)
    fun isBuilt(context: Context, rom: Rom) = codeFile(context, rom).isFile || codeOff(context, rom).isFile

    /** 리컴파일 모드를 끄면 코드를 잠시 치워 두고(엔진은 code/<id>.so가 있으면 쓴다), 켜면 되돌린다. */
    fun applyMode(context: Context, rom: Rom) {
        val on = codeFile(context, rom)
        val off = codeOff(context, rom)
        if (recompile(context, rom)) {
            if (!on.isFile && off.isFile) off.renameTo(on)
        } else {
            if (on.isFile) { off.delete(); on.renameTo(off) }
        }
    }

    /** 코드 옆에 엔진이 두는 파일들: 플레이 중 더 번역한 조각(<id>.so.1, .2, …)과 표시 파일(.whole, .code). */
    private fun codeExtras(context: Context, key: String): List<File> =
        File(context.filesDir, "code").listFiles { f ->
            f.name == "$key.whole" || f.name == "$key.code" ||
                (f.name.startsWith("$key.so.") && f.name.removePrefix("$key.so.").toIntOrNull() != null)
        }?.toList() ?: emptyList()

    fun deleteBuild(context: Context, rom: Rom) {
        codeExtras(context, rom.key).forEach { it.delete() }
        codeFile(context, rom).delete()
        codeOff(context, rom).delete()
        File(gameDir(context, rom), "built.txt").delete()
    }

    /** 리컴파일 결과가 차지하는 용량(바이트): 코드 + 게임 폴더(세이브·설정이 든 data/ 제외). */
    fun buildSize(context: Context, rom: Rom): Long {
        var total = codeFile(context, rom).length() + codeOff(context, rom).length() + codeExtras(context, rom.key).sumOf { it.length() }
        gameDir(context, rom).listFiles()?.filter { it.name != "data" }?.forEach { f ->
            total += f.walkTopDown().filter { java.nio.file.Files.isRegularFile(it.toPath(), java.nio.file.LinkOption.NOFOLLOW_LINKS) }.sumOf { it.length() }
        }
        return total
    }

    /** 리컴파일 결과를 지우고 이 게임을 일반 실행으로 돌린다. 세이브·설정(data/)은 남긴다. */
    fun removeBuild(context: Context, rom: Rom) {
        deleteBuild(context, rom)
        gameDir(context, rom).listFiles()?.filter { it.name != "data" }?.forEach { f ->
            // 심볼릭 링크는 링크만 지운다(가리키는 곳은 건드리지 않음)
            if (java.nio.file.Files.isSymbolicLink(f.toPath())) f.delete() else f.deleteRecursively()
        }
        setForGame(context, rom, "recompile", false)
    }

    /**
     * Builder가 남긴 games/.built-<id>를 받아 들인다: 코드는 내장 저장소로, 세이브·설정은 그대로.
     * 롬이 암호화돼 있지 않으면 빌드가 만든 롬 사본은 버리고 SD카드의 롬을 그대로 쓴다.
     */
    /** 리컴파일이 돌고 있는지(빌드 시작 때 기록, 결과를 받아 들이면 지움). 12시간 지나면 멈춘 것으로 본다. */
    fun isBuilding(context: Context, rom: Rom): Boolean {
        val at = prefs(context).getLong("building.${rom.key}", 0L)
        return at != 0L && System.currentTimeMillis() - at < 12 * 60 * 60 * 1000L && !isBuilt(context, rom) && builderAlive(context)
    }
    /** 리컴파일 프로세스(:builder)가 실제로 살아 있는지. 강제 종료·크래시 뒤 남은 표시를 무시하려고. */
    private fun builderAlive(context: Context): Boolean {
        val am = context.getSystemService(android.app.ActivityManager::class.java) ?: return true
        val name = context.packageName + ":builder"
        return am.runningAppProcesses?.any { it.processName == name } ?: false
    }
    fun markBuilding(context: Context, rom: Rom, on: Boolean) {
        val e = prefs(context).edit()
        if (on) e.putLong("building.${rom.key}", System.currentTimeMillis()) else e.remove("building.${rom.key}")
        e.apply()
    }

    fun settle(context: Context, rom: Rom): Boolean {
        val built = gamesDir(context).listFiles { f -> f.name.startsWith(".built-") } ?: return false
        var any = false
        for (folder in built) {
            val id = folder.name.removePrefix(".built-")
            prefs(context).edit().remove("building.${id}").apply()
            val target = File(gamesDir(context), id)
            target.mkdirs()
            val code = File(File(context.filesDir, "code"), "${id}.so")
            code.parentFile?.mkdirs()
            val so = File(folder, "title.so")
            if (so.isFile) {
                val part = File(code.path + ".part")
                part.delete()
                so.inputStream().use { Files.copyFile(it, part) }
                part.setReadOnly()
                // 전 리컴파일에 딸린 조각·표시는 새 코드와 맞지 않으므로 먼저 치운다
                codeExtras(context, id).forEach { it.delete() }
                code.delete()
                part.renameTo(code)
                so.delete()
                for (mark in listOf("whole", "code")) {
                    val from = File(folder, "title.${mark}")
                    if (from.isFile) {
                        from.inputStream().use { Files.copyFile(it, File(code.parentFile, "${id}.${mark}")) }
                        from.delete()
                    }
                }
            }
            // 이번 빌드에 업데이트·DLC가 없으면 전 빌드의 것도 치운다
            for (extra in listOf("game.update.3ds", "dlc", "update.txt")) {
                if (!File(folder, extra).exists()) Files.deleteAll(File(target, extra))
            }
            val copy = File(folder, "game.3ds")
            // 암호화 표시만 남은 풀린 롬은 엔진이 내용(평문인지)을 보고 SD 원본을 그대로 읽는다(엔진 fs Title::open)
            if (copy.exists() && rom.key == id && !rom.encrypted) copy.delete()
            // 빌드 결과(시스템 데이터, 아이콘, 이름, 셰이더 목록 등)를 게임 폴더로. 세이브(data/)는 유지.
            folder.listFiles()?.forEach { f ->
                val to = File(target, f.name)
                if (f.name == "data" && to.exists()) {
                    f.listFiles()?.forEach { inner ->
                        val dest = File(to, inner.name)
                        if (!dest.exists()) inner.renameTo(dest)
                    }
                } else {
                    Files.deleteAll(to)
                    f.renameTo(to)
                }
            }
            Files.deleteAll(folder)
            any = true
        }
        return any
    }

    // ── 롬 폴더 ──
    fun romFolders(context: Context): List<Uri> =
        prefs(context).getStringSet("folders", emptySet())!!.map(Uri::parse)

    fun addRomFolder(context: Context, tree: Uri) {
        context.contentResolver.takePersistableUriPermission(tree, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        val set = prefs(context).getStringSet("folders", emptySet())!!.toMutableSet()
        set.add(tree.toString())
        prefs(context).edit().putStringSet("folders", set).apply()
    }

    fun removeRomFolder(context: Context, tree: Uri) {
        val set = prefs(context).getStringSet("folders", emptySet())!!.toMutableSet()
        set.remove(tree.toString())
        prefs(context).edit().putStringSet("folders", set).apply()
    }

    /** 롬 폴더를 훑어 롬을 찾는다(하위 폴더 2단계까지). 타이틀 ID는 캐시해 둔다. */
    fun scan(context: Context): List<Rom> {
        val found = ArrayList<Rom>()
        val cache = context.getSharedPreferences("romcache", Context.MODE_PRIVATE)
        val edit = cache.edit()
        for (tree in romFolders(context)) {
            try {
                walk(context, tree, DocumentsContract.getTreeDocumentId(tree), 0) { uri, name, size ->
                    val stamp = "${size}"
                    val cached = cache.getString(uri.toString(), null)?.split('|', limit = 5)
                    val rom = if (cached != null && cached.size == 5 && cached[0] == "v3" && cached[1] == stamp) {
                        Rom(uri, name, cached[2].ifEmpty { null }, cached[3] == "1", cached[4].ifEmpty { null })
                    } else {
                        Rom.read(context, uri, name).also {
                            edit.putString(uri.toString(), "v3|${stamp}|${it.titleId ?: ""}|${if (it.encrypted) 1 else 0}|${(it.title ?: "").replace('|', ' ')}")
                        }
                    }
                    found.add(rom)
                }
            } catch (e: Exception) {
                android.util.Log.w("Piggy", "롬 폴더를 읽을 수 없음: ${tree}", e)
            }
        }
        edit.apply()
        android.util.Log.i("Piggy", "롬 ${found.size}개 찾음")
        return found.sortedBy { it.displayName.lowercase() }
    }

    private fun walk(context: Context, tree: Uri, doc: String, depth: Int, each: (Uri, String, Long) -> Unit) {
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, doc)
        val cols = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE,
        )
        context.contentResolver.query(children, cols, null, null, null)?.use { c ->
            while (c.moveToNext()) {
                val id = c.getString(0)
                val name = c.getString(1) ?: continue
                if (c.getString(2) == DocumentsContract.Document.MIME_TYPE_DIR) {
                    if (depth < 2) walk(context, tree, id, depth + 1, each)
                } else if (Rom.isRom(name)) {
                    each(DocumentsContract.buildDocumentUriUsingTree(tree, id), name, c.getLong(3))
                }
            }
        }
    }

    fun lastPlayed(context: Context, rom: Rom): Long = prefs(context).getLong("played.${rom.key}", 0)
    fun markPlayed(context: Context, rom: Rom) = prefs(context).edit().putLong("played.${rom.key}", System.currentTimeMillis()).apply()
}

/** 앱에 든 게임 프로필(engine/titles)을 버전마다 한 번 내장 저장소 titles/로 푼다. 엔진과 리컴파일러가 읽는다. */
object Titles {
    fun ensure(context: Context) {
        val version = context.packageManager.getPackageInfo(context.packageName, 0).let { "${it.versionName}-${it.longVersionCode}" }
        val dir = File(context.filesDir, "titles")
        val p = Library.prefs(context)
        if (p.getString("titles", "") == version && dir.isDirectory) return
        Files.deleteAll(dir)
        try {
            copy(context, "titles", dir)
            p.edit().putString("titles", version).apply()
        } catch (_: Exception) {
        }
    }

    private fun copy(context: Context, path: String, to: File) {
        val names = context.assets.list(path) ?: return
        if (names.isEmpty()) {
            context.assets.open(path).use { Files.copyFile(it, to) }
            return
        }
        to.mkdirs()
        for (n in names) copy(context, "${path}/${n}", File(to, n))
    }
}
