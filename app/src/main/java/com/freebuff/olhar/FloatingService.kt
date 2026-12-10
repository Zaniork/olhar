package com.freebuff.olhar

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * Foreground service that shows the very small round button, listens to the
 * voice command, reads the screen and taps. It keeps running over the game.
 */
class FloatingService : Service() {

    companion object {
        const val ACTION_STOP = "com.freebuff.olhar.STOP"
        @Volatile
        var alive = false
            private set
    }

    private lateinit var wm: WindowManager
    private lateinit var prefs: Prefs
    private lateinit var capture: ScreenCapture
    private var voice: Voice? = null

    private var button: View? = null
    private var hud: TextView? = null
    private var buttonParams: WindowManager.LayoutParams? = null
    private var inputBox: View? = null
    private var nextTapTypes = false

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var job: Job? = null

    @Volatile
    private var running = false

    @Volatile
    private var listening = false

    override fun onCreate() {
        super.onCreate()
        alive = true
        wm = getSystemService(WindowManager::class.java)
        prefs = Prefs(this)
        capture = ScreenCapture(this)
        voice = Voice(this)

        startForegroundNotification()
        showButton()
        showHud()

        val data = ProjectionHolder.data
        if (data != null) {
            val ok = capture.start(ProjectionHolder.resultCode, data)
            setHud(
                if (ok) "Pronto. Toque no pontinho azul e fale. Se a voz falhar, toque de novo e digite."
                else "Falha ao ver a tela. Autorize de novo no app."
            )
        } else {
            setHud("Sem permissão de tela. Abra o Olhar e autorize.")
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        alive = false
        running = false
        job?.cancel()
        scope.cancel()
        voice?.release()
        capture.stop()
        removeView(button)
        removeView(hud)
        closeTyped()
        button = null
        hud = null
        super.onDestroy()
    }

    private fun overlayType(): Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

    private fun showButton() {
        val size = (18 * resources.displayMetrics.density).toInt()
        val v = View(this).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#CC2563EB"))
                setStroke((1.5f * resources.displayMetrics.density).toInt(), Color.WHITE)
            }
            alpha = 0.85f
        }
        val params = WindowManager.LayoutParams(
            size,
            size,
            overlayType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 12
            y = (resources.displayMetrics.heightPixels * 0.55).toInt()
        }
        v.setOnTouchListener(dragListener(v, params))
        try {
            wm.addView(v, params)
            button = v
            buttonParams = params
        } catch (e: Exception) {
            setHud("Sem permissão para desenhar por cima. Autorize no app.")
        }
    }

    private fun dragListener(view: View, params: WindowManager.LayoutParams): View.OnTouchListener {
        var downX = 0f
        var downY = 0f
        var startX = 0
        var startY = 0
        var moved = false
        return View.OnTouchListener { _, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> {
                    downX = e.rawX
                    downY = e.rawY
                    startX = params.x
                    startY = params.y
                    moved = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (e.rawX - downX).toInt()
                    val dy = (e.rawY - downY).toInt()
                    if (abs(dx) > 12 || abs(dy) > 12) moved = true
                    params.x = startX + dx
                    params.y = startY + dy
                    try {
                        wm.updateViewLayout(view, params)
                    } catch (ex: Exception) {
                        // ignore
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!moved) onButtonTap()
                    true
                }
                else -> false
            }
        }
    }

    private fun showHud() {
        val tv = TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = 10f
            setBackgroundColor(Color.parseColor("#B3000000"))
            setPadding(14, 8, 14, 8)
            typeface = Typeface.DEFAULT
        }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 40
            y = 40
        }
        try {
            wm.addView(tv, params)
            hud = tv
        } catch (e: Exception) {
            // ignore
        }
    }

    private fun removeView(v: View?) {
        if (v == null) return
        try {
            wm.removeView(v)
        } catch (e: Exception) {
            // ignore
        }
    }

    private fun setHud(text: String) {
        android.os.Handler(mainLooper).post {
            hud?.text = text
        }
    }

    private fun onButtonTap() {
        if (running) {
            stopRun("Parado por você.")
            return
        }
        if (listening) return
        closeTyped()
        val mic = voice?.micGranted() == true
        val speech = voice?.available() == true
        if (nextTapTypes || !mic || !speech) {
            nextTapTypes = false
            if (!mic) {
                setHud("Microfone não permitido. Digite o objetivo ou autorize o passo 4 no app Olhar.")
            } else if (!speech) {
                setHud("Sem voz neste aparelho. Digite o objetivo.")
            }
            askTyped()
            return
        }
        listening = true
        setHud("Ouvindo... fale o objetivo.")
        voice?.listen(
            { text ->
                listening = false
                setHud("Você: \"$text\"")
                startRun(text)
            },
            { err ->
                listening = false
                nextTapTypes = true
                setHud("Voz: $err. Toque de novo para digitar o objetivo.")
            }
        )
    }

    /** Small box to type the objective when the voice fails. */
    private fun askTyped() {
        if (inputBox != null) return
        val d = resources.displayMetrics.density
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#F21F2937"))
            setPadding((14 * d).toInt(), (12 * d).toInt(), (14 * d).toInt(), (12 * d).toInt())
        }
        val label = TextView(this).apply {
            text = "Digite o objetivo"
            setTextColor(Color.WHITE)
            textSize = 13f
        }
        val edit = EditText(this).apply {
            hint = "ex.: quero ganhar essa partida"
            setTextColor(Color.WHITE)
            setHintTextColor(Color.parseColor("#9CA3AF"))
            inputType = android.text.InputType.TYPE_CLASS_TEXT
            imeOptions = EditorInfo.IME_ACTION_DONE
            maxLines = 1
        }
        val go = Button(this).apply { text = "Começar" }
        val cancel = Button(this).apply { text = "Cancelar" }
        box.addView(label)
        box.addView(edit)
        box.addView(go)
        box.addView(cancel)
        val params = WindowManager.LayoutParams(
            (290 * d).toInt(),
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayType(),
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.CENTER
            softInputMode = WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE or
                WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
        }
        go.setOnClickListener {
            val text = edit.text.toString().trim()
            closeTyped()
            if (text.isNotBlank()) {
                setHud("Você: \"$text\"")
                startRun(text)
            }
        }
        cancel.setOnClickListener { closeTyped() }
        try {
            wm.addView(box, params)
            inputBox = box
            edit.requestFocus()
        } catch (e: Exception) {
            setHud("Não consegui abrir a caixa de texto. Abra o app Olhar e permita o botão por cima.")
        }
    }

    private fun closeTyped() {
        removeView(inputBox)
        inputBox = null
    }

    private fun startRun(objective: String) {
        if (!capture.active) {
            setHud("Sem imagem da tela. Autorize a captura no app Olhar.")
            return
        }
        if (AutoTap.instance == null) {
            setHud("Toques desligados. Ative \"Olhar: toques automáticos\" em Acessibilidade.")
            return
        }
        nextTapTypes = false
        job?.cancel()
        running = true
        job = scope.launch {
            var step = 0
            while (isActive && running && step < 30) {
                step++
                val shot = capture.latest(720)
                if (shot == null) {
                    setHud("Sem imagem. Tentando de novo...")
                    delay(800)
                    continue
                }
                val ui = try {
                    UiButtons.read(AutoTap.instance, capture.screenW, capture.screenH)
                } catch (e: Exception) {
                    emptyList<UiButton>()
                }
                val plan = try {
                    Brain.plan(prefs, objective, shot, ui)
                } catch (e: Exception) {
                    Plan(emptyList(), "Erro: ${e.message}", "erro")
                }
                try {
                    shot.recycle()
                } catch (e: Exception) {
                    // ignore
                }
                val svc = AutoTap.instance
                if (svc == null) {
                    setHud("Toques desligados no meio do caminho.")
                    break
                }
                val pct = (step * 100 / 30).coerceAtMost(100)
                setHud("$pct% | ${plan.source} | ${plan.note.take(110)}")
                val w = capture.screenW.toFloat()
                val h = capture.screenH.toFloat()
                for (tap in plan.taps) {
                    if (!running) break
                    svc.tap(tap.x * w, tap.y * h)
                    delay(tap.waitMs)
                }
                if (plan.taps.isEmpty()) delay(700)
            }
            running = false
            setHud("Fim da rodada. Toque no pontinho para falar de novo.")
        }
    }

    private fun stopRun(message: String) {
        running = false
        job?.cancel()
        job = null
        setHud(message)
    }

    private fun startForegroundNotification() {
        val nm = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            nm.createNotificationChannel(
                NotificationChannel("olhar", getString(R.string.channel_name), NotificationManager.IMPORTANCE_LOW)
            )
        }
        val open = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val stop = PendingIntent.getService(
            this, 1,
            Intent(this, FloatingService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val notification: Notification = Notification.Builder(this, "olhar")
            .setContentTitle("Olhar ativo")
            .setContentText("O pontinho azul está na tela. Toque nele e fale.")
            .setSmallIcon(R.drawable.ic_launcher)
            .setContentIntent(open)
            .addAction(Notification.Action.Builder(null, "Desligar", stop).build())
            .setOngoing(true)
            .build()
        if (Build.VERSION.SDK_INT >= 29) {
            var type = android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
            if (voice?.micGranted() == true) {
                type = type or android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            }
            startForeground(1, notification, type)
        } else {
            startForeground(1, notification)
        }
    }
}
