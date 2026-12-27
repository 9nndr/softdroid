package id.web.azx.softdroid.core

import android.content.Context
import android.content.res.Resources
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** Bahasa tampilan. Teks asli di kode berbahasa Indonesia; terjemahan Inggris ada di Strings.kt. */
object Language {
    const val SYSTEM = 0
    const val INDONESIA = 1
    const val ENGLISH = 2

    var choice by mutableIntStateOf(SYSTEM)
        private set
    private var system by mutableStateOf("")

    /** Ikuti sistem: Indonesia bila sistem Indonesia, selain itu Inggris. */
    val english: Boolean get() = when (choice) {
        INDONESIA -> false
        ENGLISH -> true
        else -> system != "in" && system != "id" // Java lama memakai kode "in"
    }

    fun init(context: Context) {
        choice = Prefs(context).language
        refresh()
    }

    /** Baca ulang bahasa utama HP. */
    fun refresh() {
        system = Resources.getSystem().configuration.locales[0].language
    }

    fun set(context: Context, value: Int) {
        Prefs(context).language = value
        choice = value
    }
}

/** Terjemahkan [text]; {0}, {1}, … diganti dengan [args]. */
fun tr(text: String, vararg args: Any?): String =
    fill(if (Language.english) ENGLISH_TEXT[text] ?: text else text, args.map { it.toString() })

private val PLACEHOLDER = Regex("""\{(\d)\}""")

private fun fill(template: String, args: List<String>): String =
    if (args.isEmpty()) template else PLACEHOLDER.replace(template) { args[it.groupValues[1].toInt()] }

/** Nama kategori (kunci tetap bahasa Indonesia) untuk ditampilkan. */
fun categoryName(key: String): String = if (key == "Lainnya" && Language.english) "Other" else tr(key)

/** Pesan dari core Rust berbahasa Indonesia; terjemahkan berdasarkan polanya. */
fun coreMessage(message: String): String {
    if (!Language.english) return message
    val text = message.replace(HINT_ID, HINT_EN)
    for ((pattern, english) in CORE_PATTERNS) {
        val match = pattern.matchEntire(text) ?: continue
        return fill(english, match.groupValues.drop(1))
    }
    return text
}

private const val HINT_ID = "Alternatif tanpa mengubah partisi: modul Magisk/KernelSU/APatch berisi system.prop."
private const val HINT_EN = "Alternative without touching the partition: a Magisk/KernelSU/APatch module containing system.prop."

private val CORE_PATTERNS by lazy {
    CORE_TEXT.map { (id, en) ->
        Regex(id.split(PLACEHOLDER).joinToString("(.*?)") { Regex.escape(it) }, RegexOption.DOT_MATCHES_ALL) to en
    }
}
