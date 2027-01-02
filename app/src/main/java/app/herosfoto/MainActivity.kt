package app.herosfoto

import android.Manifest
import android.app.AlertDialog
import android.content.ContentValues
import android.content.Intent
import android.util.Size
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.provider.MediaStore
import android.text.StaticLayout
import android.text.TextPaint
import android.view.Gravity
import android.view.MotionEvent
import android.view.OrientationEventListener
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.*
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.*
import androidx.camera.view.CameraController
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
    private lateinit var mark: View
    private var turn = 0
    private lateinit var zoomButton: TextView
    private var turnables = listOf<View>()
    private lateinit var flash: TextView
    private var torch = false
    fun pref(k: String, d: String = "") = prefs.getString(k, d)!!
    fun formats() = listOf("16:9", "4:3", "3:2", "9:16", "3:4", "2:3", "1:1")
    fun format() = pref("format").takeIf { it in formats() } ?: "4:3"
    private fun ratio(f: String) = f.split(":").let { it[0].toFloat() / it[1].toFloat() }
    fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()

    private fun button(t: String, onClick: (TextView) -> Unit) = TextView(this).apply {
        text = t; textSize = 15f; gravity = Gravity.CENTER; setTextColor(Color.WHITE)
        background = GradientDrawable().apply { setColor(Color.DKGRAY); cornerRadius = dp(36).toFloat(); setStroke(dp(1), Color.WHITE) }
        alpha = 0.7f
        setOnClickListener { onClick(this) }
    }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        camera = LifecycleCameraController(this)
        // явно берём полный кадр 4:3, иначе камера может выбрать обрезанный поток
        camera.previewTargetSize = CameraController.OutputSize(AspectRatio.RATIO_4_3)
        camera.imageCaptureTargetSize = CameraController.OutputSize(AspectRatio.RATIO_4_3)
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

    private fun buildUi() {
        val busy = shots.any { !it.isEnabled }
        (preview.parent as? ViewGroup)?.removeView(preview)
        box = FrameLayout(this).apply {
            addView(preview)
            addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> post { fit() } }
        }
        // кольцо в точке касания; саму фокусировку по касанию выполняет CameraX
        val ring = View(this).apply {
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setStroke(dp(2), Color.YELLOW) }
            visibility = View.INVISIBLE
        }
        box.addView(ring, FrameLayout.LayoutParams(dp(64), dp(64)))
        val hide = Runnable { ring.visibility = View.INVISIBLE }
        camera.isTapToFocusEnabled = true
        preview.setOnTouchListener { _, e ->
            if (e.actionMasked == MotionEvent.ACTION_UP && e.eventTime - e.downTime < 300) {
                ring.x = preview.x + e.x - dp(32)
                ring.y = preview.y + e.y - dp(32)
                ring.visibility = View.VISIBLE
                ring.removeCallbacks(hide)
                ring.postDelayed(hide, 1200)
            }
            false
        }
        val root = FrameLayout(this).apply { setBackgroundColor(Color.BLACK); addView(box, -1, -1) }

        flash = button(lightLabel()) { lightMenu() }
        root.addView(flash, FrameLayout.LayoutParams(dp(72), dp(72), Gravity.TOP or Gravity.START).apply { setMargins(dp(16), dp(16), 0, 0) })

        flash.textSize = 22f
        zoomButton = button("х1") { zoomMenu() }
        root.addView(zoomButton, FrameLayout.LayoutParams(dp(72), dp(72), Gravity.TOP or Gravity.END).apply { setMargins(0, dp(16), dp(16), 0) })

        val bar = LinearLayout(this).apply { gravity = Gravity.CENTER }
        val photo = button("Фото") { shoot(false) }
        val withNote = button("Фото\n+ текст") { shoot(true) }
        shots.clear(); shots.add(photo); shots.add(withNote)
        shots.forEach { it.isEnabled = !busy }
        thumb = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            background = GradientDrawable().apply { setColor(Color.DKGRAY); cornerRadius = dp(33).toFloat() }
            clipToOutline = true
        }
        val frame = FrameLayout(this).apply {
            setPadding(dp(3), dp(3), dp(3), dp(3))
            background = GradientDrawable().apply { cornerRadius = dp(36).toFloat(); setStroke(dp(2), Color.WHITE) }
            alpha = 0.7f
            contentDescription = "Все фото"
            addView(thumb, -1, -1)
            setOnClickListener { startActivity(Intent(context, GalleryActivity::class.java)) }
        }
        val gear = button("⚙") { showSettings { fit() } }
        turnables = listOf(flash, frame, photo, withNote, gear) + zoomButton
        listOf(frame, photo, withNote, gear).forEach {
            bar.addView(it, LinearLayout.LayoutParams(dp(72), dp(72)).apply { setMargins(dp(4), dp(8), dp(4), dp(8)) })
        }
        root.addView(bar, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM))
        // водяной знак поверх кадра и кнопок, нажатия проходят сквозь него
        mark = object : View(this) {
            override fun onDraw(canvas: Canvas) {
                val side = turn % 180 != 0 && this@MainActivity.upright()
                val cw = if (side) height else width
                val ch = if (side) width else height
                canvas.save()
                canvas.translate(width / 2f, height / 2f)
                if (this@MainActivity.upright()) canvas.rotate(-turn.toFloat())
                canvas.translate(-cw / 2f, -ch / 2f)
                drawCaption(canvas, cw, ch, liveCaption())
                canvas.restore()
                postInvalidateDelayed(500)
            }
        }
        root.addView(mark, FrameLayout.LayoutParams(0, 0, Gravity.CENTER))
        setContentView(root)
        refreshLast()
    }

    override fun onResume() { super.onResume(); sensor.enable(); refreshLast() }

    // последний снимок приложения: миниатюра на кнопке и адрес для просмотра
    private fun refreshLast() {
        worker.execute {
            val picture = try {
                appPhotos().firstOrNull()?.let { contentResolver.loadThumbnail(it, Size(256, 256), null) }
            } catch (e: Exception) { null }
            runOnUiThread { thumb.setImageBitmap(picture) }
        }
    }

    private fun upright() = resources.configuration.orientation == Configuration.ORIENTATION_PORTRAIT

    // угол поворота телефона; кнопки остаются на месте и поворачивают подписи
    private val sensor by lazy {
        object : OrientationEventListener(this) {
            override fun onOrientationChanged(o: Int) {
                if (o == ORIENTATION_UNKNOWN) return
                val away = Math.abs((o - turn + 540) % 360 - 180)
                if (away < 60) return
                turn = (o + 45) / 90 * 90 % 360
                turnables.forEach { v -> v.animate().rotation(v.rotation + ((-turn - v.rotation + 900) % 360 - 180)) }
                fit()
                mark.invalidate()
            }
        }
    }

    override fun onPause() { sensor.disable(); super.onPause() }

    // экран не поворачиваем; только если телефон на боку, на время ввода текста
    // фон гасится в чёрный, а окно и клавиатура разворачиваются к пользователю
    fun AlertDialog.showUpright() {
        val screen = this@MainActivity.findViewById<View>(android.R.id.content)
        if (turn != 0) {
            screen.alpha = 0f
            this@MainActivity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_FULL_SENSOR
        }
        setOnDismissListener {
            this@MainActivity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            screen.postDelayed({ screen.alpha = 1f }, 500)
        }
        show()
    }

    private fun setZoom(n: Int) {
        val max = camera.zoomState.value?.maxZoomRatio ?: return
        camera.setZoomRatio(minOf(n.toFloat(), max))
        if (n > max) toast("Максимальный зум этой камеры: " + max)
        showZoom(n)
    }

    private fun showZoom(n: Int) { zoomButton.text = "х$n" }

    // выпадающий список под кнопкой; пункты повёрнуты к пользователю, фон не трогается
    private fun dropdown(side: Int, labels: List<String>, pick: (Int) -> Unit) {
        val shade = FrameLayout(this)
        fun close() { (shade.parent as? ViewGroup)?.removeView(shade) }
        val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        labels.forEachIndexed { i, label ->
            val item = button(label) { close(); pick(i) }
            item.textSize = 22f
            item.rotation = -turn.toFloat()
            list.addView(item, LinearLayout.LayoutParams(dp(72), dp(72)).apply { topMargin = dp(8) })
        }
        shade.addView(list, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or side).apply { setMargins(dp(16), dp(88), dp(16), 0) })
        shade.setOnClickListener { close() }
        addContentView(shade, ViewGroup.LayoutParams(-1, -1))
    }

    private fun zoomMenu() = dropdown(Gravity.END, listOf("х1", "х2", "х3")) { setZoom(it + 1) }

    private fun lightLabel() = when {
        torch -> "💡"
        camera.imageCaptureFlashMode == ImageCapture.FLASH_MODE_ON -> "⚡"
        else -> "⚡✕"
    }

    private fun light(flashOn: Boolean, torchOn: Boolean) {
        camera.imageCaptureFlashMode = if (flashOn) ImageCapture.FLASH_MODE_ON else ImageCapture.FLASH_MODE_OFF
        camera.enableTorch(torchOn)
        torch = torchOn
        flash.text = lightLabel()
    }

    private fun lightMenu() = dropdown(Gravity.START, listOf("⚡✕", "⚡", "💡")) { light(it == 1, it == 2) }

    // при сворачивании камера гасит свет сама, обновляем подпись
    override fun onStop() { super.onStop(); torch = false; flash.text = lightLabel(); camera.setZoomRatio(1f); showZoom(1) }

    private fun liveCaption(): String {
        val values = mapOf("проект" to pref("проект"), "объект" to pref("объект")) +
            stampValues(Date(), pref("date", DATES[0]), pref("time", TIMES[0]), prefs.getInt("number", 1))
        return caption(values, order(), pref("labels", "1") == "1") { isOn("p", it) }
    }

    private fun askProject() {
        val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), 0, dp(20), 0) }
        val edits = listOf("проект", "объект").map { k ->
            k to EditText(this).apply { hint = k.replaceFirstChar { it.uppercase() }; setText(pref(k)); setSingleLine(); list.addView(this) }
        }
        AlertDialog.Builder(this).setTitle("Что снимаем?").setView(list).setCancelable(false)
            .setPositiveButton("Начать") { _, _ ->
                prefs.edit().apply { edits.forEach { putString(it.first, it.second.text.toString().trim()) } }.apply()
            }.create().showUpright()
    }

    private fun fit() {
        if (box.width == 0 || box.height == 0) return
        var r = ratio(format())
        if (turn % 180 != 0 && upright()) r = 1 / r
        var w = box.width
        var h = (w / r).toInt()
        if (h > box.height) { h = box.height; w = (h * r).toInt() }
        if (mark.layoutParams.width != w || mark.layoutParams.height != h) mark.layoutParams = FrameLayout.LayoutParams(w, h, Gravity.CENTER)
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
        val dialog = AlertDialog.Builder(this).setTitle("Примечание").setView(input).setCancelable(false)
            .setPositiveButton("Сохранить") { _, _ -> finishShot(bmp, time, input.text.toString().trim()) }
            .setNegativeButton("Без примечания") { _, _ -> finishShot(bmp, time, "") }
            .create()
        dialog.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE)
        input.requestFocus()
        dialog.showUpright()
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
        drawCaption(Canvas(bmp), bmp.width, bmp.height, caption(values, order, pref("labels", "1") == "1") { isOn("p", it) })
        val name = fileName(values + ("дата" to fileDate(now)), order, pref("sep", "_")) { isOn("f", it) }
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

    private fun drawCaption(c: Canvas, w: Int, h: Int, text: String) {
        if (text.isEmpty()) return
        val size = minOf(w, h) * prefs.getInt("size", 3) / 100f
        val color = prefs.getInt("textColor", Color.WHITE)
        val alpha = prefs.getInt("alpha", 50)
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            textSize = size
            setShadowLayer(size / 10, 0f, 0f, if (Color.luminance(color) < 0.2f) Color.WHITE else Color.BLACK)
        }
        val pad = size / 2
        val inner = size / 4
        val width = minOf((w - 4 * pad).toInt(), text.lines().maxOf { paint.measureText(it) }.toInt() + 2)
        val layout = StaticLayout.Builder.obtain(text, 0, text.length, paint, width).build()
        val pos = prefs.getInt("pos", 0)
        val x = if (pos % 2 == 0) pad else w - width - 2 * inner - pad
        val y = if (pos < 2) h - layout.height - 2 * inner - pad else pad
        val back = Paint().apply { this.color = Color.BLACK; this.alpha = alpha * 255 / 100 }
        c.drawRect(x, y, x + width + 2 * inner, y + layout.height + 2 * inner, back)
        c.save()
        c.translate(x + inner, y + inner)
        layout.draw(c)
        c.restore()
    }
}
