package ru.mtuci.drivenext.presentation.main

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import android.widget.ImageView
import kotlinx.coroutines.*
import ru.mtuci.drivenext.BuildConfig
import java.net.HttpURLConnection
import java.net.URL

/** Only car photos from our dedicated public bucket, never personal documents. */
internal object CarPhotoLoader {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val cache = object : LruCache<String, Bitmap>(12 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }
    private val pattern = Regex("[0-9a-fA-F-]{36}/[0-9a-fA-F-]{36}/[0-4]\\.jpg")
    fun show(view: ImageView, key: String) {
        if (view.tag == key) return
        view.tag = key
        view.setImageResource(CarAdapter.image(key))
        val path = key.removePrefix("photo:")
        if (!key.startsWith("photo:") || !pattern.matches(path)) return
        cache.get(path)?.let { view.setImageBitmap(it); return }
        scope.launch {
            val bitmap = withContext(Dispatchers.IO) {
                runCatching {
                    val conn = URL(BuildConfig.SUPABASE_URL.trimEnd('/') + "/storage/v1/object/public/drivenext-cars/$path").openConnection() as HttpURLConnection
                    try {
                        conn.connectTimeout = 10000; conn.readTimeout = 15000; conn.instanceFollowRedirects = false
                        if (conn.responseCode != 200) null else conn.inputStream.use { input ->
                            val out = java.io.ByteArrayOutputStream(); val buffer = ByteArray(8192)
                            while (out.size() <= 6 * 1024 * 1024) { val n = input.read(buffer); if (n < 0) break; out.write(buffer,0,n) }
                            val data = out.toByteArray()
                            if (data.size > 6 * 1024 * 1024) null else BitmapFactory.decodeByteArray(data,0,data.size)
                        }
                    } finally { conn.disconnect() }
                }.getOrNull()
            }
            if (bitmap != null) { cache.put(path, bitmap); if (view.tag == key) view.setImageBitmap(bitmap) }
            else if (view.tag == key) view.tag = null
        }
    }
}
