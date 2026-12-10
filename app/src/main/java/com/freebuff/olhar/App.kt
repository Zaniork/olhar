package com.freebuff.olhar

import android.app.Application
import java.io.File

/**
 * Saves the last crash to a small file, so a closing app can be diagnosed
 * without a computer: the text is written to Android/data/com.freebuff.olhar/files/crash.txt
 */
class App : Application() {

    override fun onCreate() {
        super.onCreate()
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            try {
                val dir = getExternalFilesDir(null) ?: filesDir
                File(dir, "crash.txt").writeText(
                    error.stackTraceToString() + "\n---\n" +
                        error.cause?.stackTraceToString().orEmpty()
                )
            } catch (e: Exception) {
                // ignore: we must not hide the original crash
            }
            previous?.uncaughtException(thread, error)
        }
    }
}
