package com.musicanimator.app

import android.app.Dialog
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Handler
import android.os.Looper
import android.util.LruCache
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.GridView
import android.widget.ImageView
import android.widget.TextView
import com.musicanimator.app.render.WinampPage
import java.util.concurrent.Executors

/**
 * Miniaturas de todos os efeitos de uma página do Winamp. São geradas por tools/make_thumbs.js:
 * a linha N de names.txt corresponde a N.webp.
 */
class PresetGallery(
    context: Context,
    page: WinampPage,
    current: String,
    onChoose: (String) -> Unit,
) : Dialog(context, R.style.AppTheme) {
    private val assets = context.assets
    private val folder = "${page.folder}/thumbs"
    private val names = assets.open("$folder/names.txt").bufferedReader().use { it.readLines() }
    private val executor = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private val cache = object : LruCache<Int, Bitmap>(CACHE_BYTES) {
        override fun sizeOf(key: Int, value: Bitmap) = value.byteCount
    }

    init {
        setContentView(R.layout.gallery)
        window?.let { drawBehindSystemBars(it, findViewById(R.id.gallery_root)) }
        findViewById<TextView>(R.id.gallery_title).text =
            context.getString(R.string.gallery_title, context.getString(page.label), names.size)
        findViewById<View>(R.id.close_gallery).setOnClickListener { dismiss() }

        val selected = names.indexOf(current)
        findViewById<GridView>(R.id.gallery_grid).apply {
            adapter = Thumbs(selected)
            setOnItemClickListener { _, _, position, _ ->
                onChoose(names[position])
                dismiss()
            }
            if (selected >= 0) setSelection(selected)
        }
    }

    override fun onStop() {
        executor.shutdownNow()
        super.onStop()
    }

    private inner class Thumbs(private val selected: Int) : BaseAdapter() {
        override fun getCount() = names.size
        override fun getItem(position: Int) = names[position]
        override fun getItemId(position: Int) = position.toLong()

        override fun getView(position: Int, recycled: View?, parent: ViewGroup): View {
            val view = recycled ?: LayoutInflater.from(context).inflate(R.layout.gallery_item, parent, false)
            view.findViewById<TextView>(R.id.thumb_name).text = names[position]
            view.findViewById<View>(R.id.thumb_frame).isSelected = position == selected
            val image = view.findViewById<ImageView>(R.id.thumb)
            image.tag = position
            val cached = cache.get(position)
            image.setImageBitmap(cached)
            if (cached == null) load(position, image)
            return view
        }
    }

    private fun load(position: Int, image: ImageView) {
        if (executor.isShutdown) return
        executor.execute {
            // A célula pode já ter sido reutilizada para outro efeito.
            if (image.tag != position) return@execute
            val bitmap = assets.open("$folder/$position.webp").use(BitmapFactory::decodeStream) ?: return@execute
            cache.put(position, bitmap)
            main.post { if (image.tag == position) image.setImageBitmap(bitmap) }
        }
    }

    private companion object {
        const val CACHE_BYTES = 16 * 1024 * 1024
    }
}
