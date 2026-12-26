package app.herosfoto

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import android.util.Size
import android.view.View
import android.view.ViewGroup
import android.widget.*
import java.util.concurrent.Executors

// все снимки приложения из всех папок проектов, новые сверху
fun Context.appPhotos(): List<Uri> {
    val base = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
    val result = mutableListOf<Uri>()
    contentResolver.query(base, arrayOf(MediaStore.Images.Media._ID),
        MediaStore.Images.Media.RELATIVE_PATH + " LIKE ?", arrayOf("Pictures/Hero's Foto%"),
        MediaStore.Images.Media.DATE_ADDED + " DESC, " + MediaStore.Images.Media._ID + " DESC")?.use {
        while (it.moveToNext()) result.add(ContentUris.withAppendedId(base, it.getLong(0)))
    }
    return result
}

class GalleryActivity : Activity() {
    private val worker = Executors.newFixedThreadPool(3)
    private lateinit var grid: GridView

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        val side = (120 * resources.displayMetrics.density).toInt()
        grid = GridView(this).apply {
            numColumns = GridView.AUTO_FIT
            columnWidth = side
            horizontalSpacing = 4
            verticalSpacing = 4
        }
        setContentView(grid)
    }

    override fun onResume() {
        super.onResume()
        val photos = appPhotos()
        if (photos.isEmpty()) Toast.makeText(this, "Пока нет снимков", Toast.LENGTH_SHORT).show()
        grid.adapter = object : BaseAdapter() {
            override fun getCount() = photos.size
            override fun getItem(i: Int) = photos[i]
            override fun getItemId(i: Int) = i.toLong()
            override fun getView(i: Int, old: View?, parent: ViewGroup): View {
                val view = old as? ImageView ?: ImageView(this@GalleryActivity).apply {
                    scaleType = ImageView.ScaleType.CENTER_CROP
                    layoutParams = AbsListView.LayoutParams(-1, grid.columnWidth)
                }
                val uri = photos[i]
                view.tag = uri
                view.setImageDrawable(null)
                worker.execute {
                    val picture = try { contentResolver.loadThumbnail(uri, Size(320, 320), null) } catch (e: Exception) { null }
                    view.post { if (view.tag == uri) view.setImageBitmap(picture) }
                }
                return view
            }
        }
        grid.setOnItemClickListener { _, _, i, _ ->
            try {
                startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(photos[i], "image/jpeg").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
            } catch (e: ActivityNotFoundException) {
                Toast.makeText(this, "Нет приложения для просмотра фото", Toast.LENGTH_SHORT).show()
            }
        }
    }

    override fun onDestroy() { worker.shutdown(); super.onDestroy() }
}
