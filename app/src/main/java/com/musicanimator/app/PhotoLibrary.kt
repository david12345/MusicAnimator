package com.musicanimator.app

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.util.Log
import com.musicanimator.app.render.Photo
import com.musicanimator.app.render.PhotoProvider
import java.io.IOException
import java.util.concurrent.Executors
import kotlin.math.max

/** Guarda as fotos escolhidas e carrega-as em segundo plano, sempre uma à frente. */
class PhotoLibrary(context: Context) : PhotoProvider {
    private val resolver = context.contentResolver
    private val prefs = context.getSharedPreferences("photos", Context.MODE_PRIVATE)
    private val screen = context.resources.displayMetrics.let { max(it.widthPixels, it.heightPixels) }
    private val executor = Executors.newSingleThreadExecutor()

    // Protegidos por synchronized(this).
    private var uris: List<Uri> =
        prefs.getString(KEY, null)?.lines()?.filter { it.isNotEmpty() }?.map(Uri::parse) ?: emptyList()
    private var index = 0
    private var ready: Photo? = null
    private var loading = false
    private var broken = false

    val isEmpty: Boolean @Synchronized get() = uris.isEmpty()

    /** Há fotos escolhidas, mas nenhuma abre (por exemplo, foram apagadas). */
    val isBroken: Boolean @Synchronized get() = broken

    fun select(chosen: List<Uri>) {
        val old = synchronized(this) { uris }
        // Sem permissão persistente, as fotos deixariam de abrir ao reiniciar a app.
        for (uri in chosen) {
            try {
                resolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } catch (e: SecurityException) {
                Log.w(TAG, "Sem permissão persistente para $uri", e)
            }
        }
        for (uri in old - chosen.toSet()) {
            try {
                resolver.releasePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } catch (e: SecurityException) {
                Log.d(TAG, "Permissão já não existia para $uri", e)
            }
        }
        synchronized(this) {
            uris = chosen
            index = 0
            ready = null
            broken = false
        }
        prefs.edit().putString(KEY, chosen.joinToString("\n")).apply()
    }

    @Synchronized
    override fun poll(): Photo? {
        val photo = ready
        ready = null
        if (!loading && !broken && uris.isNotEmpty()) {
            loading = true
            val from = uris
            executor.execute { loadNext(from) }
        }
        return photo
    }

    fun close() = executor.shutdown()

    private fun loadNext(from: List<Uri>) {
        var photo: Photo? = null
        for (attempt in from.indices) {
            val uri = synchronized(this) {
                if (uris !== from) null else from[index % from.size].also { index = (index + 1) % from.size }
            } ?: break
            photo = decode(uri)
            if (photo != null) break
        }
        synchronized(this) {
            loading = false
            // Se a seleção mudou entretanto, este resultado já não interessa.
            if (uris === from) {
                ready = photo
                broken = photo == null
            }
        }
    }

    private fun decode(uri: Uri): Photo? = try {
        val image = ImageDecoder.decodeBitmap(ImageDecoder.createSource(resolver, uri)) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val longest = max(info.size.width, info.size.height)
            if (longest > screen) {
                val scale = screen / longest.toFloat()
                decoder.setTargetSize(
                    max(1, (info.size.width * scale).toInt()),
                    max(1, (info.size.height * scale).toInt()),
                )
            }
        }
        val small = 20f / max(image.width, image.height)
        val backdrop = Bitmap.createScaledBitmap(
            image, max(1, (image.width * small).toInt()), max(1, (image.height * small).toInt()), true
        )
        image.prepareToDraw()
        Photo(image, backdrop)
    } catch (e: IOException) {
        Log.w(TAG, "Não foi possível abrir $uri", e)
        null
    } catch (e: SecurityException) {
        Log.w(TAG, "Sem acesso a $uri", e)
        null
    }

    private companion object {
        const val TAG = "PhotoLibrary"
        const val KEY = "uris"
    }
}
