package com.piggyemul.n3ds.amiibo

import android.content.Context
import android.net.Uri
import java.io.File

/**
 * amiibo 덤프(.bin): 리컴파일 엔진과 같은 files/amiibo/ 폴더. 두 실행 모드가 같은 목록을 쓰고,
 * 게임이 amiibo에 쓴 데이터도 이 파일에 저장된다.
 */
object Amiibo {
    /** 엔진 services/nfc.rs DUMP_SIZES와 같음 */
    private val SIZES = setOf(532L, 540L, 572L)

    fun dir(context: Context) = File(context.filesDir, "amiibo").apply { mkdirs() }

    fun list(context: Context): List<File> =
        dir(context).listFiles { f -> f.isFile && f.name.endsWith(".bin", true) && f.length() in SIZES }?.sortedBy { it.name.lowercase() } ?: emptyList()

    fun label(f: File) = f.nameWithoutExtension

    /** 고른 파일을 amiibo 폴더에 복사. 크기가 amiibo 덤프가 아니면 null. */
    fun import(context: Context, uri: Uri): File? {
        val bytes = try { context.contentResolver.openInputStream(uri)?.use { it.readBytes() } } catch (_: Exception) { null } ?: return null
        if (bytes.size.toLong() !in SIZES) return null
        var name = uri.lastPathSegment?.substringAfterLast('/')?.substringAfterLast(':')?.removeSuffix(".bin")?.removeSuffix(".BIN")
            ?.replace(Regex("[\\\\/:*?\"<>|]"), "_")?.takeIf { it.isNotBlank() } ?: "amiibo"
        context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0)?.substringBeforeLast('.')?.replace(Regex("[\\\\/:*?\"<>|]"), "_")?.takeIf { it.isNotBlank() }?.let { name = it }
        }
        var f = File(dir(context), "$name.bin")
        var n = 2
        while (f.exists() && !f.readBytes().contentEquals(bytes)) f = File(dir(context), "$name ($n).bin").also { n++ }
        f.writeBytes(bytes)
        return f
    }
}
