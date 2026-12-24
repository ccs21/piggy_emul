package com.piggyemul.n3ds

import android.content.Context
import org.json.JSONObject
import java.util.Locale

/**
 * 앱 화면 언어(한국어·영어·일본어). 코드의 문구는 한국어 그대로 쓰고, 영어·일본어는
 * assets/i18n/<언어>.json(한국어 문구 → 번역)에서 찾는다. 없는 문구는 영어, 그래도 없으면 한국어.
 * 언어 설정: "auto"(기기 언어, 세 언어가 아니면 영어) 또는 ko/en/ja. 바꾸면 앱을 다시 켠다.
 */
object L {
    const val KEY = "ui_language"
    val CHOICES = listOf("auto", "ko", "en", "ja")

    @JvmStatic var lang = "ko"
        private set
    private var table: Map<String, String> = emptyMap()
    private var english: Map<String, String> = emptyMap()
    private var ready = false

    /** 기기 언어로 고른 앱 언어. */
    fun device(): String = when (Locale.getDefault().language) {
        "ko" -> "ko"
        "ja" -> "ja"
        else -> "en"
    }

    fun setting(context: Context): String = Library.prefs(context).getString(KEY, null) ?: "auto"

    @JvmStatic
    fun init(context: Context) {
        if (ready) return
        ready = true
        val chosen = setting(context)
        lang = if (chosen == "auto" || chosen !in CHOICES) device() else chosen
        if (lang != "ko") {
            english = load(context, "en")
            table = if (lang == "en") english else load(context, lang)
        }
    }

    private fun load(context: Context, name: String): Map<String, String> = try {
        val json = JSONObject(context.assets.open("i18n/$name.json").bufferedReader().readText())
        HashMap<String, String>(json.length() * 2).also { m -> json.keys().forEach { k -> m[k] = json.getString(k) } }
    } catch (_: Exception) {
        emptyMap()
    }

    /** 한국어 문구의 번역. */
    @JvmStatic
    fun t(ko: String): String = if (lang == "ko") ko else table[ko] ?: english[ko] ?: ko

    /** {0}, {1} … 자리에 값을 넣는 문구. */
    @JvmStatic
    fun f(ko: String, vararg args: Any?): String {
        var s = t(ko)
        args.forEachIndexed { i, a -> s = s.replace("{$i}", a.toString()) }
        return s
    }

    /** 언어 이름(그 언어로). */
    fun name(code: String): String = when (code) {
        "ko" -> "한국어"
        "en" -> "English"
        "ja" -> "日本語"
        else -> f("기기 언어 ({0})", name(device()))
    }

    /** 설정 줄에 보일 값. */
    fun label(context: Context) = name(setting(context))

    /** 언어 고르기 창: 바꾸면 앱을 처음부터 다시 켠다(모든 화면 문구를 새 언어로). */
    fun pick(activity: android.app.Activity) {
        val current = CHOICES.indexOf(setting(activity)).coerceAtLeast(0)
        android.app.AlertDialog.Builder(activity, Ui.DIALOG)
            .setTitle("앱 언어 · Language · 言語")
            .setSingleChoiceItems(CHOICES.map { name(it) }.toTypedArray(), current) { d, i ->
                d.dismiss()
                if (i == current) return@setSingleChoiceItems
                Library.prefs(activity).edit().putString(KEY, CHOICES[i]).commit()
                val start = activity.packageManager.getLaunchIntentForPackage(activity.packageName) ?: return@setSingleChoiceItems
                activity.startActivity(start.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_CLEAR_TASK))
                Runtime.getRuntime().exit(0)
            }
            .setNegativeButton(t("취소"), null)
            .show()
    }

    /** 3DS 본체 지역·언어의 기본값(앱 언어에 맞춤): 한국/한국어, 일본/일본어, 미국/영어. */
    fun consoleRegion() = when (lang) { "ja" -> "0"; "en" -> "1"; else -> "5" }
    fun consoleLanguage() = when (lang) { "ja" -> "0"; "en" -> "1"; else -> "7" }

    /**
     * 릴리스 노트에서 이 언어 부분만. 노트는 "[한국어]", "[English]", "[日本語]" 줄로 나눈다
     * (이 표시를 모르는 옛 버전에서도 세 언어가 그대로 읽히게). 표시가 없으면 전체.
     */
    fun section(notes: String): String {
        val heads = mapOf("[한국어]" to "ko", "[English]" to "en", "[日本語]" to "ja")
        val parts = HashMap<String, StringBuilder>()
        var current: StringBuilder? = null
        for (line in notes.lines()) {
            val code = heads[line.trim()]
            if (code != null) { current = StringBuilder().also { parts[code] = it }; continue }
            current?.appendLine(line)
        }
        if (parts.isEmpty()) return notes
        return (parts[lang] ?: parts["en"] ?: parts.values.first()).toString().trim()
    }
}
