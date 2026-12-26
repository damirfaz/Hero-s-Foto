package app.herosfoto

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

val FIELDS = listOf("проект", "объект", "примечание", "дата", "время", "номер")
val DATES = listOf("dd.MM.yyyy", "yyyy-MM-dd", "dd.MM.yy", "yyyyMMdd")
val TIMES = listOf("HH:mm:ss", "HH:mm", "HHmmss")

fun MainActivity.order() = pref("order").split(",").filter { it in FIELDS }.let { it + (FIELDS - it.toSet()) }
fun MainActivity.isOn(kind: String, f: String) =
    (kind == "f" && (f == "дата" || f == "время")) ||
        prefs.getBoolean("${kind}_$f", if (kind == "p") f != "номер" else f == "проект" || f == "объект")

fun stampValues(now: Date, date: String, time: String, number: Int) = mapOf(
    "дата" to SimpleDateFormat(date, Locale.getDefault()).format(now),
    "время" to SimpleDateFormat(time, Locale.getDefault()).format(now),
    "номер" to "%03d".format(number)
)

fun caption(v: Map<String, String>, order: List<String>, labels: Boolean, on: (String) -> Boolean): String {
    val items = order.filter { on(it) && !v[it].isNullOrEmpty() }
    // дата и время всегда в одной строке, на месте того поля, что стоит выше
    val dt = items.filter { it == "дата" || it == "время" }
    return items.filter { it !in dt.drop(1) }.joinToString("\n") {
        val label = when {
            it == "номер" -> "№ "
            !labels || it == "дата" || it == "время" -> ""
            else -> it.replaceFirstChar { c -> c.uppercase() } + ": "
        }
        label + if (it in dt) listOf("дата", "время").filter { k -> k in dt }.joinToString(" ") { k -> v[k]!! } else v[it]!!
    }
}

fun clean(s: String) = s.replace(Regex("[\\\\/:*?\"<>|\\n]"), "-").trim(' ', '.')

// длинные поля укорачиваются, чтобы дата и время не обрезались
fun fileName(v: Map<String, String>, order: List<String>, sep: String, on: (String) -> Boolean) =
    order.filter { on(it) && !v[it].isNullOrEmpty() }.joinToString(sep) { clean(v[it]!!).take(30) }

// в имени файла дата всегда «год месяц число», чтобы файлы сортировались по порядку
fun fileDate(now: Date): String = SimpleDateFormat("yyyyMMdd", Locale.US).format(now)
