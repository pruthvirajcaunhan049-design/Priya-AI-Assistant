package com.priya.ai.ai

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.priya.ai.service.EyeOverlay
import com.priya.ai.service.ScreenGrab
import kotlinx.coroutines.delay
import java.net.URLEncoder

object PriyaBrain {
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
                val u = Uri.parse("https://youtube.com" + URLEncoder.encode(q, "UTF-8"))
                ctx.startActivity(Intent(Intent.ACTION_VIEW, u).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                true
            } catch (e2: Exception) {
                false
            }
        }
    }

    /** null लौटे तो मतलब कमांड लोकल नहीं है, उसे Gemini को दे दो। */
    suspend fun preHandle(ctx: Context, text: String, onStatus: (String) -> Unit = {}): String? {
        val t = norm(text)

        if (EYE.any { t.contains(it) } && EYE_ACT.any { t.contains(it) }) {
            if (t.contains("बंद") || t.contains("off")) {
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
