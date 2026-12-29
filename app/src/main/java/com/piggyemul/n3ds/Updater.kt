package com.piggyemul.n3ds

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import android.widget.ProgressBar
import android.widget.Toast
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import kotlin.concurrent.thread

/**
 * GitHub 릴리스(ccs21/piggy_emul)로 업데이트. Play 스토어는 쓰지 않는다.
 * 릴리스 규칙: 태그 vX.Y.Z, APK 자산 하나(.apk), 같은 이름 + ".sha256" 자산이 있으면 해시를 확인.
 * 받은 APK는 지금 앱과 같은 서명이어야 설치한다.
 */
object Updater {
    private const val LIST = "https://api.github.com/repos/ccs21/piggy_emul/releases?per_page=30"
    /** 이 앱의 APK 이름(다른 기종 앱의 릴리스와 구별). */
    private val APK = Regex("PiggyDDDS-(\\d+\\.\\d+\\.\\d+)\\.apk")
    private const val CHECK_EVERY_MS = 6 * 60 * 60 * 1000L

    data class Release(val version: String, val notes: String, val apkUrl: String, val apkName: String, val size: Long, val sha256Url: String?)

    /** 설치 허용 화면에서 돌아왔을 때: 허용했으면 업데이트 확인을 다시 띄운다. */
    fun afterAllow(activity: Activity, then: (() -> Unit)? = null) {
        val prefs = Library.prefs(activity)
        if (!prefs.getBoolean("updateAfterAllow", false)) return
        prefs.edit().remove("updateAfterAllow").apply()
        if (activity.packageManager.canRequestPackageInstalls()) check(activity, force = true, then = then) else then?.invoke()
    }

    /** 인터넷에 이어진 네트워크가 있는지. 알 수 없으면 있는 것으로 본다. */
    private fun online(context: android.content.Context): Boolean = try {
        val cm = context.getSystemService(android.net.ConnectivityManager::class.java)
        cm == null || cm.getNetworkCapabilities(cm.activeNetwork)
            ?.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
    } catch (_: SecurityException) {
        true
    }

    fun checkQuietly(activity: Activity) {
        // 앱을 열 때는 매번 확인(2초까지만, 기다리게 하지 않음). 6시간 간격은 게임을 켤 때만
        if (Library.global(activity, "autoUpdate", true)) check(activity, force = false, then = null, throttle = false)
    }

    /**
     * 새 버전이 있으면 물어보고 업데이트한다. then은 업데이트하지 않을 때(없음, 오프라인, "그냥 실행") 불린다.
     * force가 아니면 6시간에 한 번만, 응답은 2초까지만 기다린다.
     */
    fun check(activity: Activity, force: Boolean, throttle: Boolean = true, then: (() -> Unit)?) {
        val prefs = Library.prefs(activity)
        val now = System.currentTimeMillis()
        if (!force && throttle && now - prefs.getLong("updateChecked", 0) < CHECK_EVERY_MS) {
            then?.invoke(); return
        }
        // 자동 확인을 껐거나 오프라인이면 기다리지 않고 바로 진행
        if (!force && (!Library.global(activity, "autoUpdate", true) || !online(activity))) {
            then?.invoke(); return
        }
        val main = Handler(Looper.getMainLooper())
        var answered = false
        // 2초 안에 답이 없으면 그냥 진행
        if (!force) main.postDelayed({ if (!answered) { answered = true; then?.invoke() } }, 2000)
        thread {
            val release = try { fetch(if (force) 10000 else 2000) } catch (_: Exception) { null }
            main.post {
                if (answered) return@post
                answered = true
                prefs.edit().putLong("updateChecked", now).apply()
                val current = activity.packageManager.getPackageInfo(activity.packageName, 0).versionName ?: "0"
                if (release == null || !newer(release.version, current)) {
                    if (force) Toast.makeText(activity, if (release == null) L.t("업데이트를 확인할 수 없습니다") else L.f("최신 버전입니다 ({0})", current), Toast.LENGTH_SHORT).show()
                    then?.invoke()
                    return@post
                }
                AlertDialog.Builder(activity, Ui.DIALOG)
                    .setTitle(L.f("새 버전 {0}", release.version))
                    .setMessage(L.section(release.notes).take(1200) + L.f("\n\n받을 크기: {0} MB", release.size / 1048576) +
                        // 게임을 켜다가 뜬 창이면: 업데이트하면 게임은 다시 켜야 한다
                        (if (then != null) "\n\n" + L.t("업데이트 후엔 게임을 다시 실행해야 합니다.") else ""))
                    .setPositiveButton(L.t("업데이트")) { _, _ -> download(activity, release, then) }
                    .setNegativeButton(if (then != null) L.t("이번엔 그냥 실행") else L.t("나중에")) { _, _ -> then?.invoke() }
                    .setOnCancelListener { then?.invoke() }
                    .show()
            }
        }
    }

    /**
     * 같은 저장소에 DS·GBA 앱 릴리스도 올라오므로 "latest" 하나만 보지 않고 최근 릴리스 목록에서
     * 이 앱의 APK(PiggyDDDS-X.Y.Z.apk)가 든 가장 새 릴리스를 고른다. 버전은 APK 이름에서 읽는다.
     */
    fun fetch(timeout: Int): Release? {
        var best: Release? = null
        // 다른 앱 릴리스가 많이 쌓여도 이 앱 것을 찾을 때까지 다음 쪽도 본다(최대 5쪽)
        for (page in 1..5) {
            val c = URL("$LIST&page=$page").openConnection() as HttpURLConnection
            c.connectTimeout = timeout
            c.readTimeout = timeout
            c.setRequestProperty("Accept", "application/vnd.github+json")
            val list = try {
                if (c.responseCode != 200) return best
                org.json.JSONArray(c.inputStream.bufferedReader().readText())
            } finally {
                c.disconnect()
            }
            for (r in 0 until list.length()) {
                val json = list.getJSONObject(r)
                if (json.optBoolean("draft") || json.optBoolean("prerelease")) continue
                val assets = json.getJSONArray("assets")
                for (i in 0 until assets.length()) {
                    val a = assets.getJSONObject(i)
                    val name = a.getString("name")
                    val version = APK.matchEntire(name)?.groupValues?.get(1) ?: continue
                    if (best != null && !newer(version, best.version)) continue
                    var sum: String? = null
                    for (j in 0 until assets.length()) {
                        val s = assets.getJSONObject(j)
                        if (s.getString("name") == "$name.sha256") sum = s.getString("browser_download_url")
                    }
                    best = Release(version, json.optString("body", ""), a.getString("browser_download_url"), name, a.optLong("size"), sum)
                }
            }
            if (best != null || list.length() < 30) break
        }
        return best
    }

    fun newer(a: String, b: String): Boolean {
        val x = a.split('.', '-').map { it.toIntOrNull() ?: 0 }
        val y = b.split('.', '-').map { it.toIntOrNull() ?: 0 }
        for (i in 0 until maxOf(x.size, y.size)) {
            val p = x.getOrElse(i) { 0 }; val q = y.getOrElse(i) { 0 }
            if (p != q) return p > q
        }
        return false
    }

    private fun download(activity: Activity, release: Release, then: (() -> Unit)?) {
        // 이 앱이 앱을 설치하도록 허용돼 있지 않으면 먼저 그 화면으로(돌아오면 다시 확인)
        if (!activity.packageManager.canRequestPackageInstalls()) {
            AlertDialog.Builder(activity, Ui.DIALOG)
                .setTitle(L.t("설치 허용이 필요해요"))
                .setMessage(L.t("업데이트를 설치하려면 다음 화면에서 '이 출처 허용'(기기에 따라 '이 소스에서 가져온 앱 설치 허용')을 켜고 돌아와 주세요."))
                .setPositiveButton(L.t("허용하러 가기")) { _, _ ->
                    Library.prefs(activity).edit().putBoolean("updateAfterAllow", true).apply()
                    try {
                        activity.startActivity(Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, android.net.Uri.parse("package:" + activity.packageName)))
                    } catch (_: Exception) {
                        activity.startActivity(Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES))
                    }
                }
                .setNegativeButton(if (then != null) L.t("이번엔 그냥 실행") else L.t("나중에")) { _, _ -> then?.invoke() }
                .setOnCancelListener { then?.invoke() }
                .show()
            return
        }
        val bar = ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal).apply { max = 100 }
        val dialog = AlertDialog.Builder(activity, Ui.DIALOG).setTitle(L.f("{0} 받는 중", release.version)).setView(bar).setCancelable(false).show()
        val main = Handler(Looper.getMainLooper())
        thread {
            val error = try {
                val apk = File(activity.cacheDir, "update.apk")
                get(release.apkUrl, apk) { p -> main.post { bar.progress = p } }
                release.sha256Url?.let { url ->
                    val expected = URL(url).readText().trim().split(Regex("\\s+"))[0].lowercase()
                    if (sha256(apk) != expected) throw Exception(L.t("받은 파일의 해시가 맞지 않습니다"))
                }
                if (!sameSigner(activity, apk)) throw Exception(L.t("서명이 지금 앱과 다릅니다"))
                install(activity, apk)
                null
            } catch (e: Exception) {
                e.message ?: e.toString()
            }
            main.post {
                dialog.dismiss()
                if (error != null) {
                    Toast.makeText(activity, L.f("업데이트 실패: {0}", error), Toast.LENGTH_LONG).show()
                    then?.invoke()
                }
            }
        }
    }

    private fun get(url: String, to: File, progress: (Int) -> Unit) {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 15000
        c.readTimeout = 30000
        c.instanceFollowRedirects = true
        try {
            val total = c.contentLengthLong
            c.inputStream.use { input ->
                to.outputStream().use { out ->
                    val buf = ByteArray(1 shl 16)
                    var done = 0L
                    var r: Int
                    while (input.read(buf).also { r = it } > 0) {
                        out.write(buf, 0, r)
                        done += r
                        if (total > 0) progress((done * 100 / total).toInt())
                    }
                }
            }
        } finally {
            c.disconnect()
        }
    }

    private fun sha256(file: File): String {
        val d = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buf = ByteArray(1 shl 16)
            var r: Int
            while (input.read(buf).also { r = it } > 0) d.update(buf, 0, r)
        }
        return d.digest().joinToString("") { "%02x".format(it) }
    }

    private fun sameSigner(activity: Activity, apk: File): Boolean {
        val pm = activity.packageManager
        val flags = PackageManager.GET_SIGNING_CERTIFICATES
        val theirs = pm.getPackageArchiveInfo(apk.path, flags)?.signingInfo?.apkContentsSigners ?: return false
        val ours = pm.getPackageInfo(activity.packageName, flags).signingInfo?.apkContentsSigners ?: return false
        return theirs.map { it.toCharsString() }.toSet() == ours.map { it.toCharsString() }.toSet()
    }

    /**
     * 기본 설치 관리자로 연다: 설치 확인 → 끝나면 "열기 / 완료" 화면이 나와 바로 다시 켤 수 있다.
     * (앱이 직접 설치 세션을 만들면 설치 뒤 아무 화면 없이 닫혀 버린다.)
     */
    private fun install(activity: Activity, apk: File) {
        val intent = Intent(Intent.ACTION_VIEW)
            .setDataAndType(ApkProvider.uri(activity), "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        Handler(Looper.getMainLooper()).post { activity.startActivity(intent) }
    }
}
