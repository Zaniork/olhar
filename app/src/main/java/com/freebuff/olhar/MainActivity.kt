package com.freebuff.olhar

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Button
import android.widget.EditText
import android.widget.RadioButton
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class MainActivity : AppCompatActivity() {

    private lateinit var status: TextView
    private lateinit var log: TextView
    private lateinit var prefs: Prefs
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    private var startAfterCapture = false
    private var captureLauncher =
        registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode == Activity.RESULT_OK && result.data != null) {
                ProjectionHolder.resultCode = result.resultCode
                ProjectionHolder.data = result.data
                toast("Captura de tela autorizada.")
                if (startAfterCapture) startFloating()
            } else {
                toast("Captura de tela não autorizada.")
            }
            startAfterCapture = false
            refreshStatus()
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        prefs = Prefs(this)
        status = findViewById(R.id.status)
        log = findViewById(R.id.log)

        val baseUrl = findViewById<EditText>(R.id.baseUrl)
        val model = findViewById<EditText>(R.id.model)
        val apiKey = findViewById<EditText>(R.id.apiKey)
        baseUrl.setText(prefs.baseUrl)
        model.setText(prefs.model)
        apiKey.setText(prefs.apiKey)
        findViewById<RadioButton>(R.id.modeLocal).isChecked = prefs.local
        findViewById<RadioButton>(R.id.modeOnline).isChecked = !prefs.local

        findViewById<Button>(R.id.btnOverlay).setOnClickListener {
            if (Settings.canDrawOverlays(this)) {
                toast("Já está autorizado.")
            } else {
                startActivity(
                    Intent(
                        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:$packageName")
                    )
                )
            }
        }

        findViewById<Button>(R.id.btnAccess).setOnClickListener {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }

        findViewById<Button>(R.id.btnCapture).setOnClickListener { requestCapture(false) }

        findViewById<Button>(R.id.btnMic).setOnClickListener {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
            ) {
                toast("Microfone já liberado. Se a voz falhar, digite o objetivo no pontinho azul.")
            } else {
                ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.RECORD_AUDIO), 10)
            }
        }

        findViewById<Button>(R.id.btnStart).setOnClickListener {
            if (!Settings.canDrawOverlays(this)) {
                toast("Primeiro autorize o botão por cima (passo 1).")
                return@setOnClickListener
            }
            if (!ProjectionHolder.ready) {
                startAfterCapture = true
                requestCapture(true)
                return@setOnClickListener
            }
            startFloating()
        }

        findViewById<Button>(R.id.btnStop).setOnClickListener {
            stopService(Intent(this, FloatingService::class.java))
            toast("Botão flutuante desligado.")
            refreshStatus()
        }

        findViewById<Button>(R.id.btnSave).setOnClickListener {
            save(baseUrl, model, apiKey)
            prefs.local = findViewById<RadioButton>(R.id.modeLocal).isChecked
            toast("Salvo.")
        }

        findViewById<Button>(R.id.btnTest).setOnClickListener {
            save(baseUrl, model, apiKey)
            prefs.local = findViewById<RadioButton>(R.id.modeLocal).isChecked
            if (prefs.local) {
                log.text = "Modo local: sem internet. Ele lê o texto da tela e toca nos botões de habilidade."
                return@setOnClickListener
            }
            if (prefs.apiKey.isBlank()) {
                log.text = "Falta a chave da API. Crie uma grátis em openrouter.ai/keys, " +
                    "cole no campo Chave da API e toque em Salvar."
                return@setOnClickListener
            }
            log.text = "Testando a IA..."
            scope.launch {
                val answer = Ai.test(prefs)
                log.text = "Resposta: ${answer.take(400)}"
            }
        }

        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.POST_NOTIFICATIONS), 11)
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 10) {
            val ok = grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED
            toast(if (ok) "Microfone liberado." else "Microfone não liberado.")
            refreshStatus()
        }
    }

    override fun onResume() {
        super.onResume()
        refreshStatus()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun save(baseUrl: EditText, model: EditText, apiKey: EditText) {
        prefs.baseUrl = baseUrl.text.toString()
        prefs.model = model.text.toString()
        prefs.apiKey = apiKey.text.toString()
    }

    private fun requestCapture(thenStart: Boolean) {
        startAfterCapture = thenStart
        val mgr = getSystemService(MediaProjectionManager::class.java)
        captureLauncher.launch(mgr.createScreenCaptureIntent())
    }

    private fun startFloating() {
        val mic = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        if (!mic) {
            toast("Permita o microfone (passo 4) para falar o objetivo.")
        }
        val svc = Intent(this, FloatingService::class.java)
        ContextCompat.startForegroundService(this, svc)
        toast("Botão flutuante ligado. Saia do app e abra o jogo.")
        refreshStatus()
    }

    private fun refreshStatus() {
        val overlay = if (Settings.canDrawOverlays(this)) "ok" else "falta"
        val access = if (AutoTap.instance != null) "ok" else "falta"
        val screen = if (ProjectionHolder.ready) "ok" else "falta"
        val mic = if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        ) "ok" else "falta"
        val service = if (FloatingService.alive) "ligado" else "desligado"
        status.text = "Botão por cima: $overlay\nToques automáticos: $access\nVer a tela: $screen\n" +
            "Microfone: $mic\nBotão flutuante: $service"
    }

    private fun toast(msg: String) {
        android.widget.Toast.makeText(this, msg, android.widget.Toast.LENGTH_SHORT).show()
    }
}
