package id.web.azx.softdroid.core

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue

/**
 * Bahasa tampilan. Teks asli di kode berbahasa Indonesia; terjemahan Inggris dan Arab ada di Strings.kt.
 * Bawaannya Arab.
 */
object Language {
    const val ARABIC = 0
    const val ENGLISH = 1
    const val INDONESIA = 2

    var choice by mutableIntStateOf(ARABIC)
        private set

    val arabic: Boolean get() = choice == ARABIC
    val english: Boolean get() = choice == ENGLISH

    fun init(context: Context) {
        choice = Prefs(context).language
    }

    fun set(context: Context, value: Int) {
        Prefs(context).language = value
        choice = value
    }
}

/** Terjemahkan [text]; {0}, {1}, … diganti dengan [args]. */
fun tr(text: String, vararg args: Any?): String =
    fill(when {
        Language.arabic -> ARABIC_TEXT[text] ?: text
        Language.english -> ENGLISH_TEXT[text] ?: text
        else -> text
    }, args.map { it.toString() })

private val PLACEHOLDER = Regex("""\{(\d)\}""")

private fun fill(template: String, args: List<String>): String =
    if (args.isEmpty()) template else PLACEHOLDER.replace(template) { args[it.groupValues[1].toInt()] }

/** Nama kategori (kunci tetap bahasa Indonesia) untuk ditampilkan. */
fun categoryName(key: String): String = when {
    key == "Lainnya" && Language.english -> "Other"
    key == "Lainnya" && Language.arabic -> "أخرى"
    else -> tr(key)
}

/** Pesan dari core Rust berbahasa Indonesia; terjemahkan berdasarkan polanya. */
fun coreMessage(message: String): String {
    if (!Language.english && !Language.arabic) return message
    val text = if (Language.english) message.replace(HINT_ID, HINT_EN) else message.replace(HINT_ID, HINT_AR)
    val table = if (Language.arabic) ARABIC_PATTERNS else CORE_PATTERNS
    for ((pattern, target) in table) {
        val match = pattern.matchEntire(text) ?: continue
        return fill(target, match.groupValues.drop(1))
    }
    return text
}

private const val HINT_ID = "Alternatif tanpa mengubah partisi: modul Magisk/KernelSU/APatch berisi system.prop."
private const val HINT_EN = "Alternative without touching the partition: a Magisk/KernelSU/APatch module containing system.prop."
private const val HINT_AR = "بديل دون تعديل القسم: وحدة Magisk/KernelSU/APatch تحتوي على system.prop."

private fun regexOf(template: String) =
    Regex(template.split(PLACEHOLDER).joinToString("(.*?)") { Regex.escape(it) }, RegexOption.DOT_MATCHES_ALL)

private val CORE_PATTERNS by lazy { CORE_TEXT.map { (id, en) -> regexOf(id) to en } }

private val ARABIC_PATTERNS by lazy { CORE_TEXT.map { (id, _) -> regexOf(id) to (ARABIC_TEXT[id] ?: id) } }
