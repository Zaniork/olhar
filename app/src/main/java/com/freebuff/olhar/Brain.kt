package com.freebuff.olhar

import android.graphics.Bitmap
import android.graphics.Rect
import android.util.Base64
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import kotlin.coroutines.resume

/** Picks the brain the user selected. */
object Brain {
    suspend fun plan(
        prefs: Prefs,
        objective: String,
        shot: Bitmap,
        ui: List<UiButton> = emptyList()
    ): Plan {
        // No key: use the local brain, so the app works without any API key.
        val noKey = prefs.apiKey.isBlank()
        if (prefs.local || noKey) {
            val local = LocalBrain.plan(objective, shot, ui)
            if (!prefs.local) {
                return Plan(
                    local.taps,
                    "Sem chave de API, usei o modo local. " + local.note,
                    local.source
                )
            }
            return local
        }
        return Ai.plan(prefs, objective, shot)
    }
}

/**
 * Local brain: the accessibility tree and on-device text recognition (ML Kit),
 * plus rules. No internet and no key.
 */
object LocalBrain {

    private val recognizer by lazy {
        TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    }

    private val skillWords = listOf(
        "soco", "golpe", "chute", "ataque", "lapso", "invers", "domin", "especial",
        "alvo", "defend", "esquiva", "blu", "rapid", "rápid", "corte", "rajada"
    )

    suspend fun plan(
        objective: String,
        shot: Bitmap,
        ui: List<UiButton> = emptyList()
    ): Plan = withContext(Dispatchers.Default) {
        // First try the accessibility tree: real button names and positions.
        val fromUi = ui.filter { b ->
            val low = b.label.lowercase()
            low.trim().matches(Regex("^[1-4]$")) || skillWords.any { low.contains(it) }
        }.map { TapPoint(it.x, it.y, 140) }
        if (fromUi.isNotEmpty()) {
            val seenUi = HashSet<String>()
            val uniqueUi = fromUi.filter {
                seenUi.add("${(it.x * 100).toInt()}:${(it.y * 100).toInt()}")
            }.take(5)
            return@withContext Plan(
                uniqueUi,
                "Modo local: toquei em ${uniqueUi.size} botões lidos da tela, sem internet.",
                "local"
            )
        }

        val blocks = readText(shot)
        if (blocks.isEmpty()) {
            return@withContext Plan(
                emptyList(),
                "Modo local: não achei botão na tela. Sem chave ele não vê imagens de jogos 3D.",
                "local"
            )
        }
        val w = shot.width.toFloat()
        val h = shot.height.toFloat()
        val taps = ArrayList<TapPoint>()

        // Numbered ability buttons, like 1 2 3 4 at the bottom.
        blocks.filter { it.first.trim().matches(Regex("^[1-4]$")) }
            .sortedBy { it.second.left }
            .forEach { taps.add(center(it.second, w, h)) }

        // Ability names written on screen.
        blocks.filter { b -> skillWords.any { b.first.lowercase().contains(it) } }
            .sortedBy { it.second.top }
            .forEach { taps.add(center(it.second, w, h)) }

        val seen = HashSet<String>()
        val unique = taps.filter { seen.add("${(it.x * 100).toInt()}:${(it.y * 100).toInt()}") }
            .take(5)

        val note = if (unique.isEmpty()) {
            "Modo local: li ${blocks.size} textos, mas não achei botão de habilidade."
        } else {
            "Modo local: tocando em ${unique.size} botões achados na tela."
        }
        Plan(unique, note, "local")
    }

    private fun center(r: Rect, w: Float, h: Float): TapPoint =
        TapPoint(
            ((r.left + r.right) / 2f) / w,
            ((r.top + r.bottom) / 2f) / h,
            140
        )

    private suspend fun readText(bmp: Bitmap): List<Pair<String, Rect>> =
        suspendCancellableCoroutine { cont ->
            val image = InputImage.fromBitmap(bmp, 0)
            recognizer.process(image)
                .addOnSuccessListener { text ->
                    val out = ArrayList<Pair<String, Rect>>()
                    for (block in text.textBlocks) {
                        val box = block.boundingBox
                        if (box != null && block.text.isNotBlank()) out.add(block.text to box)
                    }
                    if (cont.isActive) cont.resume(out)
                }
                .addOnFailureListener {
                    if (cont.isActive) cont.resume(emptyList())
                }
        }
}

/** Online brain: any OpenAI-compatible vision endpoint. Needs an API key. */
object Ai {

    suspend fun plan(prefs: Prefs, objective: String, shot: Bitmap): Plan =
        withContext(Dispatchers.IO) {
            val content = JSONArray().apply {
                put(JSONObject().put("type", "text").put("text", userPrompt(objective)))
                put(
                    JSONObject().put("type", "image_url")
                        .put("image_url", JSONObject().put("url", dataUrl(shot)))
                )
            }
            val messages = JSONArray().apply {
                put(JSONObject().put("role", "system").put("content", SYSTEM_PROMPT))
                put(JSONObject().put("role", "user").put("content", content))
            }
            val answer = post(prefs, messages, 400)
            parsePlan(answer)
        }

    suspend fun test(prefs: Prefs): String = withContext(Dispatchers.IO) {
        val messages = JSONArray().apply {
            put(JSONObject().put("role", "user").put("content", "Responda só: ok"))
        }
        try {
            post(prefs, messages, 20)
        } catch (e: Exception) {
            "Falhou: ${e.message}"
        }
    }

    private const val SYSTEM_PROMPT =
        "Você controla um jogo de celular por toques. Você recebe uma foto da tela. " +
        "Responda SOMENTE com JSON, sem texto fora do JSON, neste formato: " +
        "{\"nota\":\"o que você vê em 1 linha\",\"toques\":[{\"x\":0.5,\"y\":0.8,\"espera\":120}]}. " +
        "x e y vão de 0 a 1: 0,0 é o canto de cima à esquerda e 1,1 é o canto de baixo à direita. " +
        "Toque no centro do botão. Use no máximo 4 toques. Espera é em milissegundos. " +
        "Ataque quando o botão estiver claro e disponível. Não toque em botão escuro, cinza ou com número de recarga. " +
        "Mire no oponente quando precisar mirar. Se a tela tiver menu ou loja, feche ou siga o objetivo."

    private fun userPrompt(objective: String): String =
        "Objetivo do jogador: \"$objective\". Veja a imagem e diga os toques para cumprir o objetivo agora."

    private fun dataUrl(shot: Bitmap): String {
        val out = ByteArrayOutputStream()
        shot.compress(Bitmap.CompressFormat.JPEG, 70, out)
        val b64 = Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
        return "data:image/jpeg;base64,$b64"
    }

    private fun post(prefs: Prefs, messages: JSONArray, maxTokens: Int): String {
        val body = JSONObject().apply {
            put("model", prefs.model)
            put("temperature", 0.2)
            put("max_tokens", maxTokens)
            put("messages", messages)
        }
        val url = URL(prefs.baseUrl.trim())
        val key = prefs.apiKey.trim()
        val localHost = url.host in listOf("localhost", "127.0.0.1", "10.0.2.2")
        if (key.isBlank() && !localHost) {
            throw RuntimeException(
                "Falta a chave da API. Abra o app Olhar, cole a chave no campo " +
                    "\"Chave da API\" e toque em Salvar. Crie uma grátis em openrouter.ai/keys"
            )
        }
        val conn = url.openConnection() as HttpURLConnection
        try {
            conn.requestMethod = "POST"
            conn.connectTimeout = 20000
            conn.readTimeout = 45000
            conn.doOutput = true
            conn.setRequestProperty("Content-Type", "application/json")
            if (key.isNotBlank()) {
                conn.setRequestProperty("Authorization", "Bearer $key")
            }
            if (url.host.contains("openrouter")) {
                conn.setRequestProperty("HTTP-Referer", "https://github.com/Zaniork/olhar")
                conn.setRequestProperty("X-Title", "Olhar")
            }
            conn.outputStream.use { it.write(body.toString().toByteArray()) }
            val code = conn.responseCode
            val stream: InputStream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (code == 401) {
                throw RuntimeException(
                    "Chave da API ausente ou errada (HTTP 401). Crie ou copie sua chave em " +
                        "openrouter.ai/keys e cole no campo Chave da API."
                )
            }
            if (code !in 200..299) {
                throw RuntimeException("HTTP $code: ${text.take(220)}")
            }
            val root = JSONObject(text)
            val content = root.getJSONArray("choices")
                .getJSONObject(0)
                .getJSONObject("message")
                .opt("content")
            return when (content) {
                is String -> content
                is JSONArray -> buildString {
                    for (i in 0 until content.length()) {
                        val part = content.optJSONObject(i)
                        if (part != null) append(part.optString("text"))
                    }
                }
                else -> text
            }
        } finally {
            conn.disconnect()
        }
    }

    private fun parsePlan(answer: String): Plan {
        val start = answer.indexOf('{')
        val end = answer.lastIndexOf('}')
        if (start < 0 || end <= start) {
            return Plan(emptyList(), "A IA não devolveu JSON: ${answer.take(120)}", "online")
        }
        return try {
            val obj = JSONObject(answer.substring(start, end + 1))
            val arr = obj.optJSONArray("toques") ?: JSONArray()
            val taps = ArrayList<TapPoint>()
            for (i in 0 until arr.length()) {
                val t = arr.optJSONObject(i) ?: continue
                val x = t.optDouble("x", -1.0).toFloat()
                val y = t.optDouble("y", -1.0).toFloat()
                if (x in 0f..1f && y in 0f..1f) {
                    val wait = t.optLong("espera", 120L).coerceIn(50L, 1500L)
                    taps.add(TapPoint(x, y, wait))
                }
            }
            Plan(taps, obj.optString("nota", ""), "online")
        } catch (e: Exception) {
            Plan(emptyList(), "JSON inválido: ${answer.take(120)}", "online")
        }
    }
}
