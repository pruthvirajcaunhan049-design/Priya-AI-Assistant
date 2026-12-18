package com.priya.ai.ai

import android.content.Context
import android.graphics.Bitmap
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

object VisionHelper {
    @Volatile
    var k: String = ""

    private val MODELS = listOf("gemini-2.5-flash", "gemini-2.5-flash-lite")
    private const val BASE = "https://generativelanguage" + "." + "googleapis" + "." + "com/v1beta/models/"

    fun clean(t: String): String =
        t.replace("**", "").replace("*", "").replace("#", "").trim()

    private fun findKey(ctx: Context): String {
        try {
            val dir = File(ctx.applicationInfo.dataDir, "shared_prefs")
            val files = dir.listFiles() ?: return ""
            for (f in files) {
                if (!f.name.endsWith(".xml")) continue
                val sp = ctx.getSharedPreferences(f.name.removeSuffix(".xml"), Context.MODE_PRIVATE)
                for (v in sp.all.values) {
                    if (v is String && v.startsWith("AIza") && v.length > 30) return v
                }
            }
        } catch (e: Exception) {
        }
        return ""
    }

    private fun shrink(b: Bitmap, max: Int = 1280): Bitmap {
        val m = maxOf(b.width, b.height)
        if (m <= max) return b
        val f = max.toFloat() / m
        return Bitmap.createScaledBitmap(b, (b.width * f).toInt(), (b.height * f).toInt(), true)
    }

    private fun post(model: String, key: String, body: ByteArray): Pair<Int, String> {
        val c = (URL(BASE + model + ":generateContent").openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 15000
            readTimeout = 45000
            doOutput = true
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("x-goog-api-key", key)
        }
        c.outputStream.use { it.write(body) }
        val st = c.responseCode
        val tx = (if (st in 200..299) c.inputStream else c.errorStream)
            ?.bufferedReader()?.use { it.readText() } ?: ""
        return Pair(st, tx)
    }

    private fun parse(tx: String): String {
        val cand = JSONObject(tx).optJSONArray("candidates") ?: return ""
        if (cand.length() == 0) return ""
        val ps = cand.getJSONObject(0).optJSONObject("content")?.optJSONArray("parts") ?: return ""
        val sb = StringBuilder()
        for (i in 0 until ps.length()) sb.append(ps.getJSONObject(i).optString("text", ""))
        return sb.toString()
    }

    suspend fun read(
        ctx: Context,
        bmp: Bitmap,
        q: String = "इस फोटो को पढ़कर सरल हिंदी में समझाओ।"
    ): String = withContext(Dispatchers.IO) {
        try {
            val key = k.ifBlank { findKey(ctx) }.ifBlank { try { __KEY_EXPR__ } catch (e: Exception) { "" } }
            if (key.isBlank()) return@withContext "पहले Settings में API Key डालें।"

            val out = ByteArrayOutputStream()
            shrink(bmp).compress(Bitmap.CompressFormat.JPEG, 80, out)
            val b64 = Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)

            val prompt = "तस्वीर या स्क्रीन देखकर सवाल का जवाब सरल हिंदी में दो। " +
                "नमस्ते या अपना परिचय मत दो। * या # जैसे चिह्न मत लिखो। सवाल: " + q
            val parts = JSONArray()
                .put(JSONObject().put("text", prompt))
                .put(JSONObject().put("inline_data", JSONObject().put("mime_type", "image/jpeg").put("data", b64)))
            val body = JSONObject()
                .put("contents", JSONArray().put(JSONObject().put("parts", parts)))
                .toString().toByteArray()

            var last = 0
            for (model in MODELS) {
                for (attempt in 0..1) {
                    val (st, tx) = post(model, key, body)
                    last = st
                    if (st in 200..299) {
                        val a = clean(parse(tx))
                        return@withContext if (a.isBlank()) "कोई जवाब नहीं मिला।" else a
                    }
                    if (st == 400 || st == 401 || st == 403) {
                        return@withContext "Gemini त्रुटि ($st): API Key या अनुमति जाँचें।"
                    }
                    if (st == 404) break
                    delay(1500L * (attempt + 1))
                }
            }
            "Gemini अभी व्यस्त है ($last), थोड़ी देर बाद फिर कहें।"
        } catch (e: Exception) {
            "त्रुटि: " + (e.message ?: e.javaClass.simpleName)
        }
    }
}
