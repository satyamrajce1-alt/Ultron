package com.rajbhar.ultron

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.provider.Settings
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.widget.*
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import java.util.Locale
import kotlin.concurrent.thread
import java.net.HttpURLConnection
import java.net.URL
import org.json.JSONObject

class MainActivity : AppCompatActivity(), TextToSpeech.OnInitListener {
    private lateinit var tts: TextToSpeech
    private lateinit var status: TextView
    private lateinit var input: EditText
    private lateinit var apiKey: EditText

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        tts = TextToSpeech(this, this)
        val prefs = getSharedPreferences("ultron", MODE_PRIVATE)

        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(40, 60, 40, 40)
        }
        val title = TextView(this).apply { text = "ULTRON"; textSize = 34f }
        status = TextView(this).apply { text = "Bolo ya likho, main jawab dunga."; textSize = 18f }
        input = EditText(this).apply { hint = "Yahan likho ya mic dabao" }
        apiKey = EditText(this).apply {
            hint = "AI API key yahan daalo (optional)"
            setText(prefs.getString("api_key", ""))
        }
        val saveKey = Button(this).apply {
            text = "API Key Save Karo"
            setOnClickListener {
                prefs.edit().putString("api_key", apiKey.text.toString().trim()).apply()
                Toast.makeText(this@MainActivity, "Key save ho gayi", Toast.LENGTH_SHORT).show()
            }
        }
        val mic = Button(this).apply { text = "🎤 Mic Se Bolo"; setOnClickListener { startListening() } }
        val send = Button(this).apply { text = "Jawab Do"; setOnClickListener { answer(input.text.toString()) } }
        val pilot = Button(this).apply {
            text = "Pilot Mode On Karo (Settings)"
            setOnClickListener { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        }
        val scroll = Button(this).apply { text = "Pilot: Scroll Down"; setOnClickListener { confirmRisky("Scroll karun?") { PilotAccessibilityService.instance?.scrollDown() } } }
        val click = Button(this).apply { text = "Pilot: Click Center"; setOnClickListener { confirmRisky("Beech mein click karun?") { PilotAccessibilityService.instance?.clickCenter() } } }
        val back = Button(this).apply { text = "Pilot: Back"; setOnClickListener { confirmRisky("Back jaun?") { PilotAccessibilityService.instance?.goBack() } } }
        val home = Button(this).apply { text = "Pilot: Home"; setOnClickListener { confirmRisky("Home jaun?") { PilotAccessibilityService.instance?.goHome() } } }

        listOf(title, status, input, mic, send, apiKey, saveKey, pilot, scroll, click, back, home)
            .forEach { layout.addView(it) }
        setContentView(ScrollView(this).apply { addView(layout) })
    }

    override fun onInit(statusCode: Int) {
        if (statusCode == TextToSpeech.SUCCESS) tts.language = Locale("hi", "IN")
    }

    private fun speak(text: String) {
        status.text = text
        tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "ultron")
    }

    private fun confirmRisky(message: String, action: () -> Unit) {
        if (PilotAccessibilityService.instance == null) {
            speak("Pehle Pilot Mode settings mein on karo.")
            return
        }
        AlertDialog.Builder(this)
            .setTitle("Permission")
            .setMessage(message)
            .setPositiveButton("Yes") { _, _ -> action() }
            .setNegativeButton("No", null)
            .show()
    }

    private fun startListening() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
            != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.RECORD_AUDIO), 1)
            return
        }
        val recognizer = SpeechRecognizer.createSpeechRecognizer(this)
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "hi-IN")
        }
        recognizer.setRecognitionListener(object : RecognitionListener {
            override fun onResults(results: Bundle?) {
                val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull() ?: ""
                input.setText(text)
                answer(text)
            }
            override fun onError(error: Int) { speak("Awaaz samajh nahi aayi, dobara bolo.") }
            override fun onReadyForSpeech(params: Bundle?) { status.text = "Sun raha hun..." }
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onPartialResults(partialResults: Bundle?) {}
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })
        recognizer.startListening(intent)
    }

    private fun answer(question: String) {
        val q = question.trim()
        if (q.isEmpty()) { speak("Kuch bolo ya likho."); return }
        val lower = q.lowercase()
        when {
            "scroll" in lower -> confirmRisky("Scroll karun?") { PilotAccessibilityService.instance?.scrollDown() }
            "back" in lower -> confirmRisky("Back jaun?") { PilotAccessibilityService.instance?.goBack() }
            "home" in lower -> confirmRisky("Home jaun?") { PilotAccessibilityService.instance?.goHome() }
            "click" in lower -> confirmRisky("Click karun?") { PilotAccessibilityService.instance?.clickCenter() }
            else -> {
                val key = getSharedPreferences("ultron", MODE_PRIVATE).getString("api_key", "") ?: ""
                if (key.isBlank()) speak(offlineAnswer(q)) else askAi(q, key)
            }
        }
    }

    private fun offlineAnswer(q: String): String {
        val lower = q.lowercase()
        return when {
            "hello" in lower || "hi" in lower || "namaste" in lower -> "Namaste bhai, main Ultron hun. Bolo kya kaam hai."
            "naam" in lower -> "Mera naam Ultron hai."
            "kaise ho" in lower -> "Main theek hun, tum bolo."
            else -> "Samajh gaya: $q. Zyada smart jawab ke liye settings mein AI API key daalo."
        }
    }

    // NOTE: Apna AI provider ka URL/model yahan badlo. Key code mein kabhi mat likho.
    private fun askAi(question: String, key: String) {
        status.text = "Soch raha hun..."
        thread {
            try {
                val url = URL("https://api.openai.com/v1/chat/completions")
                val conn = url.openConnection() as HttpURLConnection
                conn.requestMethod = "POST"
                conn.setRequestProperty("Content-Type", "application/json")
                conn.setRequestProperty("Authorization", "Bearer $key")
                conn.doOutput = true
                val body = JSONObject().apply {
                    put("model", "gpt-4o-mini")
                    put("messages", org.json.JSONArray().put(
                        JSONObject().put("role", "user").put("content", question)))
                }
                conn.outputStream.write(body.toString().toByteArray())
                val response = conn.inputStream.bufferedReader().readText()
                val reply = JSONObject(response).getJSONArray("choices")
                    .getJSONObject(0).getJSONObject("message").getString("content")
                runOnUiThread { speak(reply) }
            } catch (e: Exception) {
                runOnUiThread { speak("AI se jawab nahi aaya. Key ya internet check karo.") }
            }
        }
    }

    override fun onDestroy() { tts.shutdown(); super.onDestroy() }
}
