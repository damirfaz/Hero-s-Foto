package app.herosfoto

import android.app.AlertDialog
import android.graphics.drawable.GradientDrawable
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.widget.*
import java.util.Date

val PALETTE = listOf(0xFFE90F1CL, 0xFFFB6C06L, 0xFFFADC03L, 0xFF31A31DL, 0xFF5AC3FAL, 0xFF0228BCL, 0xFF7825B6L, 0xFF7C0423L, 0xFFFD7663L, 0xFFE2A706L, 0xFFAAEF30L, 0xFF0CCDCBL, 0xFF085E74L, 0xFFE50D87L, 0xFFFAA3C3L, 0xFFFCB591L, 0xFFFDF4AFL, 0xFF9FF0B9L, 0xFFACF5F7L, 0xFF859EF8L, 0xFFC5A0F7L, 0xFF111111L, 0xFF807F85L, 0xFFF2F1F5L, 0xFFDEC29FL, 0xFFB57031L, 0xFF592F1CL, 0xFF135125L).map { it.toInt() }

fun MainActivity.showSettings(done: () -> Unit) {
    val act = this
    fun column() = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL }
    val page = column().apply { setPadding(dp(16), 0, dp(16), 0) }
    fun title(t: String) = TextView(act).apply { text = t; textSize = 16f; setPadding(0, dp(16), 0, dp(4)); page.addView(this) }

    val order = order().toMutableList()
    val photo = FIELDS.associateWith { isOn("p", it) }.toMutableMap()
    val file = FIELDS.associateWith { isOn("f", it) }.toMutableMap()
    var color = prefs.getInt("color", 0xFF000000L.toInt())
    var update: () -> Unit = {}

    fun edit(key: String, name: String) = EditText(act).apply {
        hint = name; setText(pref(key)); setSingleLine(); page.addView(this)
        addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(s: Editable?) { update() }
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
        })
    }
    fun spinner(name: String, items: List<String>, selected: Int): Spinner {
        title(name)
        return Spinner(act).apply {
            adapter = ArrayAdapter(act, android.R.layout.simple_spinner_dropdown_item, items)
            setSelection(selected.coerceAtLeast(0))
            onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(p: AdapterView<*>?, v: View?, i: Int, id: Long) { update() }
                override fun onNothingSelected(p: AdapterView<*>?) {}
            }
            page.addView(this)
        }
    }
    fun slider(name: String, low: Int, high: Int, value: Int): SeekBar {
        title(name)
        return SeekBar(act).apply { min = low; max = high; progress = value; page.addView(this) }
    }

    title("Объект съёмки")
    val project = edit("проект", "Проект")
    val obj = edit("объект", "Объект")

    title("Конструктор: галочки и порядок (▲)")
    val rows = column().also { page.addView(it) }
    fun drawRows() {
        rows.removeAllViews()
        order.forEachIndexed { i, f ->
            val row = LinearLayout(act)
            row.addView(TextView(act).apply { text = f.replaceFirstChar { it.uppercase() } }, LinearLayout.LayoutParams(0, -2, 1f))
            fun check(label: String, map: MutableMap<String, Boolean>, locked: Boolean) {
                row.addView(CheckBox(act).apply {
                    text = label; isChecked = map[f]!!; isEnabled = !locked
                    setOnCheckedChangeListener { _, c -> map[f] = c; update() }
                })
            }
            check("фото", photo, false)
            check("файл", file, f == "дата" || f == "время")
            row.addView(TextView(act).apply {
                text = "▲"; textSize = 20f; setPadding(dp(12), 0, dp(4), 0)
                alpha = if (i == 0) 0.2f else 1f
                setOnClickListener { if (i > 0) { order[i] = order[i - 1]; order[i - 1] = f; drawRows(); update() } }
            })
            rows.addView(row)
        }
    }
    drawRows()
    val labels = CheckBox(act).apply { text = "Подписи «Проект:», «Объект:» на фото"; isChecked = pref("labels", "1") == "1"; page.addView(this) }
    val seps = listOf("_", "-", " ")
    val sep = spinner("Разделитель в имени файла", listOf("Подчёркивание _", "Дефис -", "Пробел"), seps.indexOf(pref("sep", "_")))
    val date = spinner("Дата", listOf("31.12.2026", "2026-12-31", "31.12.26", "20261231"), DATES.indexOf(pref("date", DATES[0])))
    val time = spinner("Время", listOf("23:59:59", "23:59", "235959"), TIMES.indexOf(pref("time", TIMES[0])))
    title("Пример")
    val sample = TextView(act).also { page.addView(it) }

    title("Цвет фона надписи")
    val grid = GridLayout(act).apply { columnCount = 7; page.addView(this) }
    fun drawColors() {
        grid.removeAllViews()
        PALETTE.forEach { c ->
            val swatch = View(act).apply {
                background = GradientDrawable().apply {
                    setColor(c); cornerRadius = dp(if (c == color) 18 else 4).toFloat()
                    setStroke(dp(if (c == color) 4 else 1), 0xFF888888L.toInt())
                }
                setOnClickListener { color = c; drawColors() }
            }
            grid.addView(swatch, GridLayout.LayoutParams().apply { width = dp(36); height = dp(36); setMargins(dp(2), dp(2), dp(2), dp(2)) })
        }
    }
    drawColors()
    val opacity = slider("Затемнение фона (влево — прозрачный)", 0, 100, prefs.getInt("alpha", 50))
    val size = slider("Размер шрифта", 1, 8, prefs.getInt("size", 3))
    val pos = spinner("Положение надписи", listOf("Снизу слева", "Снизу справа", "Сверху слева", "Сверху справа"), prefs.getInt("pos", 0))
    val formats = formats()
    val format = spinner("Формат фото", formats, formats.indexOf(format()))
    val custom = edit("custom", "Свой формат, например 5:4")

    update = {
        val v = mapOf("проект" to project.text.toString(), "объект" to obj.text.toString(), "примечание" to "текст") +
            stampValues(Date(), DATES[date.selectedItemPosition], TIMES[time.selectedItemPosition], prefs.getInt("number", 1))
        sample.text = "Файл: " + fileName(v, order, seps[sep.selectedItemPosition]) { file[it]!! } +
            ".jpg\n\n" + caption(v, order, labels.isChecked) { photo[it]!! }
    }
    labels.setOnCheckedChangeListener { _, _ -> update() }
    update()

    AlertDialog.Builder(act).setTitle("Настройки").setView(ScrollView(act).apply { addView(page) })
        .setPositiveButton("Сохранить") { _, _ ->
            prefs.edit().apply {
                putString("проект", project.text.toString().trim())
                putString("объект", obj.text.toString().trim())
                putString("order", order.joinToString(","))
                FIELDS.forEach { putBoolean("p_$it", photo[it]!!); putBoolean("f_$it", file[it]!!) }
                putString("labels", if (labels.isChecked) "1" else "0")
                putString("sep", seps[sep.selectedItemPosition])
                putString("date", DATES[date.selectedItemPosition])
                putString("time", TIMES[time.selectedItemPosition])
                putString("custom", custom.text.toString().trim())
                putString("format", formats[format.selectedItemPosition])
                putInt("color", color); putInt("alpha", opacity.progress)
                putInt("size", size.progress); putInt("pos", pos.selectedItemPosition)
            }.apply()
            done()
        }
        .setNegativeButton("Отмена", null).show()
}
