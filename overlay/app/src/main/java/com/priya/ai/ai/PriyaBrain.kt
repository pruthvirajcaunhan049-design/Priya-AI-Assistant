package com.priya.ai.ai

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.priya.ai.data.ChatMessage
import com.priya.ai.data.PriyaDb
import com.priya.ai.data.PriyaSettings
import com.priya.ai.service.EyeOverlay
import com.priya.ai.service.ScreenGrab
import kotlinx.coroutines.delay
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.URLEncoder

class PriyaBrain(
    private val ctx: Context,
    private val settings: PriyaSettings,
    private val db: PriyaDb
) {
    private val client = GeminiClient()
    private val tools = ToolExecutor(ctx.applicationContext, db)

    companion object {
        private val EYE = listOf("आँख", "आंख", "लाइव आई", "live eye")
        private val EYE_ACT = listOf("चालू", "बंद", "शुरू", "on", "off")
        private val LOOK = listOf(
            "स्क्रीन पर", "स्क्रीन में", "देख कर बता", "देखकर बता", "देख लो", "देखो और बता",
            "क्या लिखा", "क्या खेल रहा", "क्या चल रहा", "कौन सा गेम", "कौन-सा गेम", "screen"
        )
        private val PLAY = listOf("सुना दो", "चला दो", "सुनाओ", "चलाओ", "बजाओ", "लगाओ", "play")
        private val SONG = listOf("गाना", "गाने", "सॉन्ग", "सोंग", "song", "रैप", "भजन", "गीत")
        private val OPEN = listOf("खोल दो", "खोलो", "ओपन", "open")
        private val STOP = setOf("प्रिया", "जी", "को", "प्लीज", "please", "ऐप", "app", "मुझे", "मेरे", "लिए", "अभी", "एक", "कोई")
        private val ALIAS = mapOf(
            "व्हाट्सएप" to "whatsapp", "व्हाट्सऐप" to "whatsapp", "वॉट्सएप" to "whatsapp",
            "यूट्यूब" to "youtube", "इंस्टाग्राम" to "instagram", "फ्री फायर" to "free fire",
            "क्रोम" to "chrome", "कैमरा" to "camera", "गैलरी" to "gallery", "सेटिंग" to "settings",
            "जीमेल" to "gmail", "मैप" to "maps", "फेसबुक" to "facebook", "टेलीग्राम" to "telegram"
        )

        private fun norm(t: String): String =
            t.lowercase().replace(Regex("[,।.!?]"), " ").replace(Regex("\\s+"), " ").trim()

        private fun strip(t: String, drops: List<String>): String {
            var s = t
            for (d in drops.sortedByDescending { it.length }) s = s.replace(d, " ")
            return s.split(" ").filter { it.isNotBlank() && it !in STOP }.joinToString(" ")
        }

        private fun youtube(ctx: Context, q: String): Boolean {
            return try {
                val i = Intent(Intent.ACTION_SEARCH)
                    .setPackage("com.google.android.youtube")
                    .putExtra("query", q)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                ctx.startActivity(i)
                true
            } catch (e: Exception) {
                try {
                    val u = Uri.parse(
                        "https://www.youtube.com/results?search_query=" + URLEncoder.encode(q, "UTF-8")
                    )
                    ctx.startActivity(Intent(Intent.ACTION_VIEW, u).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    true
                } catch (e2: Exception) {
                    false
                }
            }
        }

        suspend fun preHandle(ctx: Context, text: String, onStatus: (String) -> Unit = {}): String? {
            val t = norm(text)
            val words = t.split(" ")

            if (EYE.any { t.contains(it) } &&
                EYE_ACT.any { a -> if (a.all { it.code < 128 }) a in words else t.contains(a) }
            ) {
                if (t.contains("बंद") || "off" in words) {
                    EyeOverlay.hide()
                    return "ठीक है, आँख बंद कर दी।"
                }
                if (EyeOverlay.show()) {
                    return "आँख चालू! 👁️ बटन दबाकर स्क्रीन दिखाइए। देर तक दबाने पर बंद हो जाएगा।"
                }
                return "पहले Settings > Accessibility में प्रिया को चालू कीजिए।"
            }

            if (LOOK.any { t.contains(it) }) {
                if (!ScreenGrab.ready()) {
                    return "स्क्रीन देखने के लिए Settings > Accessibility में प्रिया को बंद करके फिर चालू कीजिए। Android 11 या ऊपर चाहिए।"
                }
                onStatus("ठीक है, 4 सेकंड में स्क्रीन देखती हूँ। जो दिखाना है उस पर चले जाइए। 👁️")
                delay(4000)
                val bmp = ScreenGrab.capture() ?: return "स्क्रीन नहीं पकड़ पाई, फिर कोशिश कीजिए।"
                return VisionHelper.read(ctx, bmp, text + " (संक्षेप में बताओ)")
            }

            if (PLAY.any { t.contains(it) } && SONG.any { t.contains(it) }) {
                val q = strip(t, PLAY + listOf("यूट्यूब पर", "यूट्यूब", "youtube", "गाना", "गाने", "सॉन्ग", "सोंग", "song"))
                val query = (if (q.isBlank()) "best hindi" else q) + " song"
                return if (youtube(ctx, query)) "ठीक है, यूट्यूब पर \"$query\" खोल रही हूँ। 🎵"
                else "यूट्यूब नहीं खुल पाया।"
            }

            if (OPEN.any { t.contains(it) }) {
                val name = strip(t, OPEN)
                if (name.length >= 2) {
                    val en = ALIAS.entries.firstOrNull { name.contains(it.key) }?.value ?: name
                    val pm = ctx.packageManager
                    val li = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                    val hit = pm.queryIntentActivities(li, 0)
                        .firstOrNull { it.loadLabel(pm).toString().lowercase().contains(en) }
                    if (hit != null) {
                        val launch = pm.getLaunchIntentForPackage(hit.activityInfo.packageName)
                        if (launch != null) {
                            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            ctx.startActivity(launch)
                            return hit.loadLabel(pm).toString() + " खोल रही हूँ। 🚀"
                        }
                    }
                }
            }
            return null
        }
    }

    suspend fun ask(userText: String): String {
        db.chat().insert(ChatMessage(role = "user", text = userText))

        if (settings.apiKey.isNotBlank()) {
            VisionHelper.k = settings.apiKey
        }

        val quick = preHandle(ctx, userText)
        if (quick != null) {
            return save(quick)
        }

        if (settings.apiKey.isBlank()) {
            return save("पहले Settings में अपनी Gemini API Key डाल दीजिए, फिर मैं पूरी तरह आपसे बात कर पाऊँगी।")
        }

        val history = db.chat().last(24).reversed().dropWhile { it.role != "user" }
        val contents = JSONArray()
        for (m in history) contents.put(textContent(m.role, m.text))

        val system = Persona.build(settings, db.memory().all())
        val toolSpecs = ToolSpecs.build()

        val reply: String = try {
            var result = ""
            var step = 0
            while (step < 6) {
                step++
                val resp = client.generate(contents, system, toolSpecs, settings.model, settings.apiKey)
                val content = resp.optJSONArray("candidates")?.optJSONObject(0)?.optJSONObject("content")
                val parts = content?.optJSONArray("parts")
                if (content == null || parts == null || parts.length() == 0) {
                    result = fallback(resp)
                    break
                }

                val calls = mutableListOf<JSONObject>()
                val sb = StringBuilder()
                for (i in 0 until parts.length()) {
                    val part = parts.getJSONObject(i)
                    if (part.has("functionCall")) {
                        calls.add(part.getJSONObject("functionCall"))
                    } else if (part.has("text") && !part.optBoolean("thought", false)) {
                        sb.append(part.getString("text"))
                    }
                }

                if (calls.isEmpty()) {
                    result = sb.toString().trim()
                    break
                }

                contents.put(content)
                val responseParts = JSONArray()
                for (c in calls) {
                    val name = c.getString("name")
                    val out = tools.run(name, c.optJSONObject("args") ?: JSONObject())
                    responseParts.put(
                        JSONObject().put(
                            "functionResponse",
                            JSONObject().put("name", name)
                                .put("response", JSONObject().put("result", out))
                        )
                    )
                }
                contents.put(JSONObject().put("role", "user").put("parts", responseParts))
                if (sb.isNotBlank()) result = sb.toString().trim()
            }
            result.ifBlank { "जी, हो गया।" }
        } catch (e: GeminiException) {
            when (e.code) {
                400, 403 -> "API key या मॉडल में दिक्कत लग रही है: ${e.message}"
                429 -> "Gemini की लिमिट पूरी हो गई है, थोड़ी देर बाद फिर कोशिश कीजिए।"
                else -> "Gemini से जवाब नहीं मिला (${e.code}): ${e.message}"
            }
        } catch (e: IOException) {
            "इंटरनेट कनेक्शन नहीं है। कृपया जाँच लीजिए।"
        } catch (e: Exception) {
            "कुछ गड़बड़ हो गई: ${e.message}"
        }
        return save(reply)
    }

    suspend fun testKey(key: String, model: String): String = try {
        val c = JSONArray().put(textContent("user", "Say OK"))
        client.generate(c, "Reply with the single word OK.", null, model, key.trim())
        "API key सही है, $model चल रहा है।"
    } catch (e: GeminiException) {
        "त्रुटि: ${e.message}"
    } catch (e: IOException) {
        "इंटरनेट की दिक्कत।"
    } catch (e: Exception) {
        e.message ?: "त्रुटि"
    }

    private suspend fun save(text: String): String {
        db.chat().insert(ChatMessage(role = "model", text = text))
        return text
    }

    private fun textContent(role: String, text: String): JSONObject =
        JSONObject().put("role", role)
            .put("parts", JSONArray().put(JSONObject().put("text", text)))

    private fun fallback(resp: JSONObject): String {
        val block = resp.optJSONObject("promptFeedback")?.optString("blockReason").orEmpty()
        return if (block.isNotBlank()) "यह अनुरोध सुरक्षा कारणों से रोका गया ($block)।"
        else "माफ़ कीजिए, मुझे जवाब नहीं मिला। एक बार फिर कहिए?"
    }
}
