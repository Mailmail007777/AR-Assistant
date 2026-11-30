package com.arassistant.app

import android.app.Activity
import android.os.Bundle
import android.content.Intent
import android.speech.RecognizerIntent
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.widget.*
import android.view.Gravity
import android.graphics.Color
import android.text.InputType
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import kotlin.concurrent.thread

class MainActivity : Activity(), TextToSpeech.OnInitListener {
    private lateinit var chat: LinearLayout
    private lateinit var input: EditText
    private lateinit var tts: TextToSpeech
    private val prefs by lazy { getSharedPreferences("ar_memory", MODE_PRIVATE) }
    private val apiKey by lazy { prefs.getString("gemini_key", "") ?: "" }
    private val history = JSONArray()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        tts = TextToSpeech(this, this)
        buildUi()
        addMessage("AR Assistant", "Assalam-o-alaikum! Main AR Assistant hoon. Roman Urdu mein baat karein. Gemini API key Settings mein add kar ke online AI chala sakte hain.")
        loadMemory()
    }

    private fun buildUi() {
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(20, 24, 20, 16)
            setBackgroundColor(Color.rgb(12, 18, 32))
        }
        val title = TextView(this).apply {
            text = "AR ASSISTANT"
            textSize = 24f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setPadding(0, 10, 0, 18)
        }
        val settings = Button(this).apply {
            text = "Settings / Gemini API Key"
            setOnClickListener { showSettings() }
        }
        chat = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val scroll = ScrollView(this).apply {
            addView(chat)
            layoutParams = LinearLayout.LayoutParams(-1, 0, 1f)
        }
        input = EditText(this).apply {
            hint = "Apna message likhein..."
            setHintTextColor(Color.LTGRAY)
            setTextColor(Color.WHITE)
            setSingleLine(false)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            setBackgroundColor(Color.rgb(35, 45, 62))
            setPadding(14, 12, 14, 12)
        }
        val actions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val send = Button(this).apply {
            text = "Send"
            setOnClickListener { sendMessage() }
        }
        val voice = Button(this).apply {
            text = "🎙 Voice"
            setOnClickListener { startVoice() }
        }
        actions.addView(voice, LinearLayout.LayoutParams(0, -2, 1f))
        actions.addView(send, LinearLayout.LayoutParams(0, -2, 1f))
        page.addView(title)
        page.addView(settings)
        page.addView(scroll)
        page.addView(input)
        page.addView(actions)
        setContentView(page)
    }

    private fun addMessage(who: String, message: String) {
        runOnUiThread {
            val item = TextView(this).apply {
                text = "$who: $message"
                textSize = 16f
                setTextColor(if (who == "You") Color.rgb(170, 220, 255) else Color.WHITE)
                setPadding(12, 10, 12, 10)
                setBackgroundColor(Color.rgb(27, 38, 56))
            }
            val lp = LinearLayout.LayoutParams(-1, -2)
            lp.setMargins(0, 6, 0, 6)
            chat.addView(item, lp)
        }
    }

    private fun sendMessage() {
        val message = input.text.toString().trim()
        if (message.isEmpty()) return
        input.setText("")
        addMessage("You", message)
        saveMemory(message)
        if (apiKey.isBlank()) {
            addMessage("AR Assistant", "Online AI ke liye Settings mein Gemini API key add karein. API key ke baghair main abhi local memory aur voice interface provide karta hoon.")
            return
        }
        addMessage("AR Assistant", "Soch raha hoon...")
        thread {
            val answer = askGemini(message)
            runOnUiThread {
                if (chat.childCount > 0) chat.removeViewAt(chat.childCount - 1)
                addMessage("AR Assistant", answer)
                if (prefs.getBoolean("voice_reply", true)) speak(answer)
            }
        }
    }

    private fun askGemini(prompt: String): String {
        return try {
            val url = URL("https://generativelanguage.googleapis.com/v1beta/models/gemini-2.0-flash:generateContent?key=$apiKey")
            val conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 20000
                readTimeout = 30000
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
            }
            val body = JSONObject().put("contents", JSONArray().put(
                JSONObject().put("parts", JSONArray().put(
                    JSONObject().put("text", "You are AR Assistant. Reply naturally in Roman Urdu unless asked otherwise. User says: $prompt")
                ))
            )).toString()
            conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            val stream = if (conn.responseCode in 200..299) conn.inputStream else conn.errorStream
            val response = stream.bufferedReader().use { it.readText() }
            conn.disconnect()
            val obj = JSONObject(response)
            obj.optJSONArray("candidates")?.optJSONObject(0)
                ?.optJSONObject("content")?.optJSONArray("parts")?.optJSONObject(0)
                ?.optString("text") ?: "Jawab nahi mil saka: $response"
        } catch (e: Exception) {
            "Connection/API error: ${e.message}"
        }
    }

    private fun showSettings() {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(24, 8, 24, 8) }
        val keyField = EditText(this).apply {
            hint = "Gemini API key"
            setText(prefs.getString("gemini_key", ""))
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        }
        val voiceCheck = CheckBox(this).apply {
            text = "Jawab awaaz mein sunao"
            isChecked = prefs.getBoolean("voice_reply", true)
        }
        box.addView(keyField)
        box.addView(voiceCheck)
        AlertDialogBuilder(this).show(box) {
            prefs.edit().putString("gemini_key", keyField.text.toString().trim())
                .putBoolean("voice_reply", voiceCheck.isChecked).apply()
            Toast.makeText(this, "Settings save ho gayi", Toast.LENGTH_SHORT).show()
        }
    }

    private fun startVoice() {
        try {
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ur-PK")
                putExtra(RecognizerIntent.EXTRA_PROMPT, "Boliye...")
            }
            startActivityForResult(intent, 100)
        } catch (_: Exception) {
            Toast.makeText(this, "Voice recognition available nahi", Toast.LENGTH_SHORT).show()
        }
    }

    @Deprecated("Deprecated by Android, retained for broad device compatibility")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 100 && resultCode == RESULT_OK) {
            val spoken = data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
            if (!spoken.isNullOrBlank()) {
                input.setText(spoken)
                sendMessage()
            }
        }
    }

    private fun speak(text: String) {
        if (::tts.isInitialized) tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "ar_reply")
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) tts.language = Locale("ur", "PK")
    }

    private fun saveMemory(message: String) {
        val old = prefs.getString("recent_memory", "") ?: ""
        val updated = (old + "\n" + message).takeLast(4000)
        prefs.edit().putString("recent_memory", updated).apply()
    }

    private fun loadMemory() {
        val memory = prefs.getString("recent_memory", "") ?: ""
        if (memory.isNotBlank()) addMessage("Memory", "Pichli guftagu ka kuch local record mojood hai.")
    }

    override fun onDestroy() {
        if (::tts.isInitialized) { tts.stop(); tts.shutdown() }
        super.onDestroy()
    }
}

// Small helper to avoid extra UI dependencies.
private class AlertDialogBuilder(private val activity: Activity) {
    fun show(view: android.view.View, save: () -> Unit) {
        android.app.AlertDialog.Builder(activity)
            .setTitle("AR Assistant Settings")
            .setView(view)
            .setPositiveButton("Save") { _, _ -> save() }
            .setNegativeButton("Cancel", null)
            .show()
    }
}
