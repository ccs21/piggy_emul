package com.piggyemul.n3ds

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import java.io.File

/**
 * 받은 업데이트 APK(cacheDir/update.apk) 하나만 읽기 전용으로 기본 설치 관리자에게 건넨다.
 * 내보내지 않고, 설치 인텐트에 준 읽기 권한으로만 열린다.
 */
class ApkProvider : ContentProvider() {
    companion object {
        fun uri(context: android.content.Context): Uri = Uri.parse("content://${context.packageName}.apk/update.apk")
    }

    private fun file() = File(context!!.cacheDir, "update.apk")

    override fun onCreate() = true

    override fun getType(uri: Uri) = "application/vnd.android.package-archive"

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        if (uri.lastPathSegment != "update.apk") throw java.io.FileNotFoundException(uri.toString())
        return ParcelFileDescriptor.open(file(), ParcelFileDescriptor.MODE_READ_ONLY)
    }

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor {
        val c = MatrixCursor(arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE))
        c.addRow(arrayOf<Any>("update.apk", file().length()))
        return c
    }

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?) = 0
}
