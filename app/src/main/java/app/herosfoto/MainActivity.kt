package app.herosfoto

import android.Manifest
import android.app.AlertDialog
import android.content.ActivityNotFoundException
import android.content.ContentUris
import android.content.ContentValues
import android.content.Intent
import android.net.Uri
import android.util.Size
import android.content.res.Configuration
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.provider.MediaStore
import android.text.StaticLayout
import android.text.TextPaint
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.*
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.*
import androidx.camera.view.LifecycleCameraController
import androidx.camera.view.PreviewView
import java.util.Date
import java.util.concurrent.Executors

class MainActivity : ComponentActivity() {
    val prefs by lazy { getSharedPreferences("s", MODE_PRIVATE) }
    private val worker = Executors.newSingleThreadExecutor()
    private lateinit var camera: LifecycleCameraController
    private lateinit var preview: PreviewView
    private lateinit var box: FrameLayout
    private val shots = mutableListOf<View>()
    private lateinit var thumb: ImageView
    private var last: Uri? = null
    fun pref(k: String, d: String = "") = prefs.getString(k, d)!!
    fun formats() = listOf("16:9", "4:3", "3:2", "9:16", "3:4", "2:3", "1:1")
    fun format() = pref("format").takeIf { it in formats() } ?: "4:3"
    private fun ratio(f: String) = f.split(":").let { it[0].toFloat() / it[1].toFloat() }
    fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()

    private fun button(t: String, onClick: (TextView) -> Unit) = TextView(this).apply {
        text = t; textSize = 16f; gravity = Gravity.CENTER; setTextColor(Color.WHITE)
        background = GradientDrawable().apply { setColor(Color.DKGRAY); cornerRadius = dp(32).toFloat(); setStroke(dp(1), Color.WHITE) }
        alpha = 0.7f
        setOnClickListener { onClick(this) }
    }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        camera = LifecycleCameraController(this)
        preview = PreviewView(this).apply {
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
            scaleType = PreviewView.ScaleType.FILL_CENTER
            controller = camera
        }
        buildUi()
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
            if (ok) camera.bindToLifecycle(this) else toast("Нет доступа к камере")
        }.launch(Manifest.permission.CAMERA)
        if (state == null) askProject()
    }

    // поворот не пересоздаёт экран, чтобы не потерять снимок, ждущий примечания
    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        buildUi()
    }

    private fun buildUi() {
        val land = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        val busy = shots.any { !it.isEnabled }
        (preview.parent as? ViewGroup)?.removeView(preview)
        box = FrameLayout(this).apply {
            addView(preview)
            addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> post { fit() } }
        }
        val root = FrameLayout(this).apply { setBackgroundColor(Color.BLACK); addView(box, -1, -1) }

        val flashOn = camera.imageCaptureFlashMode == ImageCapture.FLASH_MODE_ON
        val flash = button(if (flashOn) "⚡ вкл" else "⚡ выкл") { b ->
            val on = camera.imageCaptureFlashMode != ImageCapture.FLASH_MODE_ON
            camera.imageCaptureFlashMode = if (on) ImageCapture.FLASH_MODE_ON else ImageCapture.FLASH_MODE_OFF
            b.text = if (on) "⚡ вкл" else "⚡ выкл"
        }
        root.addView(flash, FrameLayout.LayoutParams(dp(80), dp(56), Gravity.TOP or Gravity.START).apply { setMargins(dp(16), dp(16), 0, 0) })

        val bar = LinearLayout(this).apply { orientation = if (land) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        val photo = button("Фото") { shoot(false) }
        val withNote = button("Фото\n+ текст") { shoot(true) }
        shots.clear(); shots.add(photo); shots.add(withNote)
        shots.forEach { it.isEnabled = !busy }
        thumb = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            setPadding(dp(3), dp(3), dp(3), dp(3))
            background = GradientDrawable().apply { setColor(Color.DKGRAY); cornerRadius = dp(8).toFloat(); setStroke(dp(2), Color.WHITE) }
            alpha = 0.7f
            contentDescription = "Просмотр фото"
            setOnClickListener { openLast() }
        }
        listOf(thumb, photo, withNote, button("⚙") { showSettings { fit() } }).forEach {
            bar.addView(it, LinearLayout.LayoutParams(dp(76), dp(64)).apply { setMargins(dp(4), dp(8), dp(4), dp(8)) })
        }
        root.addView(bar, if (land) FrameLayout.LayoutParams(-2, -1, Gravity.END) else FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM))
        setContentView(root)
        refreshLast()
    }

    override fun onResume() { super.onResume(); refreshLast() }

    // последний снимок приложения: миниатюра на кнопке и адрес для просмотра
    private fun refreshLast() {
        worker.execute {
            var uri: Uri? = null
            var picture: Bitmap? = null
            try {
                val base = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
                contentResolver.query(base, arrayOf(MediaStore.Images.Media._ID),
                    MediaStore.Images.Media.RELATIVE_PATH + " LIKE ?", arrayOf("Pictures/Hero's Foto%"),
                    MediaStore.Images.Media.DATE_ADDED + " DESC, " + MediaStore.Images.Media._ID + " DESC")?.use {
                    if (it.moveToFirst()) uri = ContentUris.withAppendedId(base, it.getLong(0))
                }
                uri?.let { picture = contentResolver.loadThumbnail(it, Size(256, 256), null) }
            } catch (e: Exception) { }
            runOnUiThread { last = uri; thumb.setImageBitmap(picture) }
        }
    }

    private fun openLast() {
        val uri = last ?: return toast("Пока нет снимков")
        try {
            startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, "image/jpeg").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
        } catch (e: ActivityNotFoundException) { toast("Нет приложения для просмотра фото") }
    }

    private fun askProject() {
        val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), 0, dp(20), 0) }
        val edits = listOf("проект", "объект").map { k ->
            k to EditText(this).apply { hint = k.replaceFirstChar { it.uppercase() }; setText(pref(k)); setSingleLine(); list.addView(this) }
        }
        AlertDialog.Builder(this).setTitle("Что снимаем?").setView(list).setCancelable(false)
            .setPositiveButton("Начать") { _, _ ->
                prefs.edit().apply { edits.forEach { putString(it.first, it.second.text.toString().trim()) } }.apply()
            }.show()
    }

    private fun fit() {
        if (box.width == 0 || box.height == 0) return
        val r = ratio(format())
        var w = box.width
        var h = (w / r).toInt()
        if (h > box.height) { h = box.height; w = (h * r).toInt() }
        val p = preview.layoutParams as FrameLayout.LayoutParams
        if (p.width != w || p.height != h) preview.layoutParams = FrameLayout.LayoutParams(w, h, Gravity.CENTER)
    }

    override fun onDestroy() { worker.shutdown(); super.onDestroy() }

    private fun enable(on: Boolean) = shots.forEach { it.isEnabled = on }

    private fun shoot(askNote: Boolean) {
        enable(false)
        val r = ratio(format())
        camera.takePicture(worker, object : ImageCapture.OnImageCapturedCallback() {
            override fun onCaptureSuccess(image: ImageProxy) {
                val time = Date()
                val bmp = try { crop(image, r) } catch (e: Throwable) { null } finally { image.close() }
                runOnUiThread {
                    when {
                        bmp == null -> { toast("Не удалось обработать снимок"); enable(true) }
                        askNote -> askNote(bmp, time)
                        else -> finishShot(bmp, time, "")
                    }
                }
            }
            override fun onError(e: ImageCaptureException) {
                runOnUiThread { toast("Ошибка камеры: ${e.message}"); enable(true) }
            }
        })
    }

    private fun askNote(bmp: Bitmap, time: Date) {
        val input = EditText(this)
        AlertDialog.Builder(this).setTitle("Примечание").setView(input).setCancelable(false)
            .setPositiveButton("Сохранить") { _, _ -> finishShot(bmp, time, input.text.toString().trim()) }
            .setNegativeButton("Без примечания") { _, _ -> finishShot(bmp, time, "") }
            .show()
    }

    private fun finishShot(bmp: Bitmap, time: Date, note: String) {
        val values = mapOf("проект" to pref("проект"), "объект" to pref("объект"), "примечание" to note)
        worker.execute {
            val msg = try { "Сохранено: " + save(bmp, time, values) } catch (e: Throwable) { "Ошибка: ${e.message}" }
            runOnUiThread { toast(msg); enable(true); refreshLast() }
        }
    }

    private fun crop(image: ImageProxy, r: Float): Bitmap {
        val src = image.toBitmap()
        val m = Matrix().apply { postRotate(image.imageInfo.rotationDegrees.toFloat()) }
        val full = Bitmap.createBitmap(src, 0, 0, src.width, src.height, m, true)
        var w = full.width
        var h = (w / r).toInt()
        if (h > full.height) { h = full.height; w = (h * r).toInt() }
        return Bitmap.createBitmap(full, (full.width - w) / 2, (full.height - h) / 2, w, h).copy(Bitmap.Config.ARGB_8888, true)
    }

    private fun save(bmp: Bitmap, now: Date, fields: Map<String, String>): String {
        val number = prefs.getInt("number", 1)
        val values = fields + stampValues(now, pref("date", DATES[0]), pref("time", TIMES[0]), number)
        val order = order()
        drawCaption(bmp, caption(values, order, pref("labels", "1") == "1") { isOn("p", it) })
        val name = fileName(values, order, pref("sep", "_")) { isOn("f", it) }
        val folder = clean(fields["проект"] ?: "")
        val cv = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "$name.jpg")
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/Hero's Foto" + if (folder.isEmpty()) "" else "/$folder")
        }
        val uri = contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, cv) ?: error("не удалось создать файл")
        contentResolver.openOutputStream(uri)!!.use { bmp.compress(Bitmap.CompressFormat.JPEG, 95, it) }
        prefs.edit().putInt("number", number + 1).apply()
        return "$name.jpg"
    }

    private fun drawCaption(bmp: Bitmap, text: String) {
        if (text.isEmpty()) return
        val w = bmp.width
        val h = bmp.height
        val c = Canvas(bmp)
        val size = minOf(w, h) * prefs.getInt("size", 3) / 100f
        val color = prefs.getInt("textColor", Color.WHITE)
        val alpha = prefs.getInt("alpha", 50)
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            textSize = size
            setShadowLayer(size / 10, 0f, 0f, if (Color.luminance(color) < 0.2f) Color.WHITE else Color.BLACK)
        }
        val pad = size / 2
        val width = minOf((w - 4 * pad).toInt(), text.lines().maxOf { paint.measureText(it) }.toInt() + 2)
        val layout = StaticLayout.Builder.obtain(text, 0, text.length, paint, width).build()
        val pos = prefs.getInt("pos", 0)
        val x = if (pos % 2 == 0) pad else w - width - 3 * pad
        val y = if (pos < 2) h - layout.height - 3 * pad else pad
        val back = Paint().apply { this.color = Color.BLACK; this.alpha = alpha * 255 / 100 }
        c.drawRect(x, y, x + width + 2 * pad, y + layout.height + 2 * pad, back)
        c.translate(x + pad, y + pad)
        layout.draw(c)
    }
}
