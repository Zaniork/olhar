package com.freebuff.olhar

import android.content.Context

class Prefs(ctx: Context) {

    private val sp = ctx.applicationContext.getSharedPreferences("olhar", Context.MODE_PRIVATE)

    var baseUrl: String
        get() = sp.getString("baseUrl", DEFAULT_URL) ?: DEFAULT_URL
        set(v) = sp.edit().putString("baseUrl", v.trim()).apply()

    var model: String
        get() = sp.getString("model", DEFAULT_MODEL) ?: DEFAULT_MODEL
        set(v) = sp.edit().putString("model", v.trim()).apply()

    var apiKey: String
        get() = sp.getString("apiKey", "") ?: ""
        set(v) = sp.edit().putString("apiKey", v.trim()).apply()

    var local: Boolean
        get() = sp.getBoolean("local", true)
        set(v) = sp.edit().putBoolean("local", v).apply()

    companion object {
        const val DEFAULT_URL = "https://openrouter.ai/api/v1/chat/completions"
        const val DEFAULT_MODEL = "nvidia/nemotron-3.5-super-vl:free"
    }
}

/** One tap, in normalized screen coordinates (0..1). */
data class TapPoint(val x: Float, val y: Float, val waitMs: Long = 120)

/** One button read from the accessibility tree, in normalized coordinates. */
data class UiButton(val label: String, val x: Float, val y: Float)

/** Result of one look at the screen. */
data class Plan(val taps: List<TapPoint>, val note: String, val source: String)

/** Holds the one-time screen capture permission until the service starts. */
object ProjectionHolder {
    var resultCode: Int = 0
    var data: android.content.Intent? = null
    val ready: Boolean get() = data != null
}
