package ru.mtuci.drivenext.data.remote

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import ru.mtuci.drivenext.BuildConfig
import ru.mtuci.drivenext.domain.model.OwnerDraft
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL

class OwnerRemote(private val context: Context) {
    suspend fun save(d: OwnerDraft, token: String) {
        val json = JSONObject().put("p_request", d.requestId).put("p_address", d.address.trim())
            .put("p_year", d.year.toInt()).put("p_brand", d.brand.trim()).put("p_model", d.model.trim())
            .put("p_transmission", d.transmission).put("p_mileage", d.mileage.toInt())
            .put("p_description", d.description.trim()).put("p_price", d.dailyPrice.toInt()).put("p_fuel", d.fuel)
        rpc("drivenext_save_car_draft", json, token)
    }
    suspend fun publish(d: OwnerDraft, uid: String, token: String) {
        // Deterministic object names let a failed upload be safely retried.
        val paths = d.photos.mapIndexed { index, uri ->
            val path = "$uid/${d.requestId}/$index.jpg"
            val bytes = jpeg(uri)
            request("/storage/v1/object/drivenext-cars/$path", token, bytes, "image/jpeg", true)
            path
        }
        rpc("drivenext_publish_car", JSONObject().put("p_request", d.requestId).put("p_photos", JSONArray(paths)), token)
    }
    private suspend fun jpeg(uri: String): ByteArray = withContext(Dispatchers.IO) {
        val source = ImageDecoder.createSource(context.contentResolver, Uri.parse(uri))
        val bitmap = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            decoder.setTargetSampleSize(maxOf(1, (maxOf(info.size.width, info.size.height) + 1599) / 1600))
        }
        try { ByteArrayOutputStream().use { out ->
            check(bitmap.compress(Bitmap.CompressFormat.JPEG, 85, out))
            out.toByteArray().also { require(it.size <= 6 * 1024 * 1024) }
        } } finally { bitmap.recycle() }
    }
    private suspend fun rpc(name: String, body: JSONObject, token: String) =
        request("/rest/v1/rpc/$name", token, body.toString().toByteArray(Charsets.UTF_8), "application/json; charset=utf-8")
    private suspend fun request(path: String, token: String, bytes: ByteArray, type: String, upsert: Boolean = false): Unit = withContext(Dispatchers.IO) {
        val conn = URL(BuildConfig.SUPABASE_URL.trimEnd('/') + path).openConnection() as HttpURLConnection
        try {
            conn.requestMethod = "POST"; conn.connectTimeout = 15000; conn.readTimeout = 30000; conn.instanceFollowRedirects = false
            conn.setRequestProperty("apikey", BuildConfig.SUPABASE_KEY); conn.setRequestProperty("Authorization", "Bearer $token")
            conn.setRequestProperty("Content-Type", type)
            if (upsert) conn.setRequestProperty("x-upsert", "true")
            conn.doOutput = true; conn.setFixedLengthStreamingMode(bytes.size)
            conn.outputStream.use { it.write(bytes) }
            val code = conn.responseCode
            if (code !in 200..299) { conn.errorStream?.close(); throw IllegalStateException("Ошибка сервера ($code). Попробуйте снова.") }
            conn.inputStream.close()
        } finally { conn.disconnect() }
    }
}
