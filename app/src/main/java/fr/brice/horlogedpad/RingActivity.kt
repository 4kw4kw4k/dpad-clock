package fr.brice.horlogedpad

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.Ringtone
import android.media.RingtoneManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.VibrationEffect
import android.os.Vibrator
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Écran de sonnerie plein écran, même verrouillé, tout au clavier. */
class RingActivity : Activity() {

    private var player: MediaPlayer? = null
    private var fallbackRingtone: Ringtone? = null
    private val fmtClock = SimpleDateFormat("HH:mm", Locale.FRENCH)
    private var wakeLock: PowerManager.WakeLock? = null
    private var alarmId = -1
    private var isTimer = false
    private var volume = 0.15f
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var clockText: TextView
    private var stopped = false

    private val tick = object : Runnable {
        override fun run() {
            val time = fmtClock.format(Date())
            if (clockText.text.toString() != time) clockText.text = time
            // Volume progressif jusqu'au maximum en environ 30 s.
            if (volume < 1f) {
                volume = minOf(1f, volume + 0.03f)
                try {
                    player?.setVolume(volume, volume)
                } catch (_: Exception) {
                }
                handler.postDelayed(this, 1000)
            } else {
                // Volume au maximum : ne se réveiller qu'au changement de
                // minute affichée, au lieu de chaque seconde.
                val delay = 60_000L - (System.currentTimeMillis() % 60_000L) + 50L
                handler.postDelayed(this, delay)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 27) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        }
        @Suppress("DEPRECATION")
        window.addFlags(
            WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON or
                WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON or
                WindowManager.LayoutParams.FLAG_DISMISS_KEYGUARD
        )
        alarmId = intent.getIntExtra(Scheduler.EXTRA_ID, -1)
        isTimer = intent.getBooleanExtra(Scheduler.EXTRA_TIMER, false)
        val alarm = Store.loadAlarms(this).firstOrNull { it.id == alarmId }

        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        wakeLock = pm.newWakeLock(
            PowerManager.PARTIAL_WAKE_LOCK, "horlogedpad:ring"
        ).apply { acquire(10 * 60 * 1000L) }

        buildUi(alarm)
        startSound(alarm)
        startVibration()
        notifyFullScreen(alarm)
        handler.post(tick)
        // Arrêt automatique après 10 minutes sans réponse.
        handler.postDelayed({ stopAndFinish(snooze = false) }, 10 * 60 * 1000L)
    }

    private fun buildUi(alarm: AlarmItem?) {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(Ui.BG)
            setPadding(Ui.dp(this@RingActivity, 24), Ui.dp(this@RingActivity, 24),
                Ui.dp(this@RingActivity, 24), Ui.dp(this@RingActivity, 24))
        }
        root.addView(TextView(this).apply {
            text = if (isTimer) "MINUTEUR" else "RÉVEIL"
            textSize = 18f
            setTextColor(Ui.ACCENT)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            letterSpacing = 0.2f
        })
        clockText = TextView(this).apply {
            text = fmtClock.format(Date())
            textSize = 72f
            setTextColor(Ui.TEXT)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            includeFontPadding = true
        }
        root.addView(clockText)
        val label = when {
            isTimer -> "Temps écoulé"
            !alarm?.label.isNullOrEmpty() -> alarm!!.label
            else -> "C'est l'heure"
        }
        root.addView(TextView(this).apply {
            text = label
            textSize = 22f
            setTextColor(Ui.TEXT)
            gravity = Gravity.CENTER
            setPadding(0, Ui.dp(this@RingActivity, 8), 0, Ui.dp(this@RingActivity, 32))
        })
        root.addView(actionBox("OK ou 2", "Arrêter"))
        if (!isTimer) {
            val spacer = View(this)
            spacer.layoutParams = LinearLayout.LayoutParams(1, Ui.dp(this, 14))
            root.addView(spacer)
            root.addView(actionBox("1", "Reporter 5 min"))
        }
        setContentView(root)
    }

    private fun actionBox(key: String, action: String): LinearLayout {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = GradientDrawable().apply {
                setColor(Ui.PANEL)
                cornerRadius = Ui.dp(this@RingActivity, 14).toFloat()
                setStroke(Ui.dp(this@RingActivity, 2), Ui.ACCENT)
            }
            setPadding(Ui.dp(this@RingActivity, 18), Ui.dp(this@RingActivity, 14),
                Ui.dp(this@RingActivity, 18), Ui.dp(this@RingActivity, 14))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }
        box.addView(TextView(this).apply {
            text = key
            textSize = 18f
            setTextColor(Color.BLACK)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                setColor(Ui.ACCENT)
                cornerRadius = Ui.dp(this@RingActivity, 8).toFloat()
            }
            setPadding(Ui.dp(this@RingActivity, 12), Ui.dp(this@RingActivity, 6),
                Ui.dp(this@RingActivity, 12), Ui.dp(this@RingActivity, 6))
        })
        box.addView(TextView(this).apply {
            text = action
            textSize = 18f
            setTextColor(Ui.TEXT)
            typeface = Typeface.DEFAULT_BOLD
            setPadding(Ui.dp(this@RingActivity, 16), 0, 0, 0)
        })
        return box
    }

    private fun startSound(alarm: AlarmItem?) {
        try {
            val mp = MediaPlayer()
            mp.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
            )
            val custom = alarm?.ringtonePath?.takeIf { it.isNotEmpty() }
                ?.let { File(it) }?.takeIf { it.isFile }
            if (custom != null) {
                mp.setDataSource(custom.absolutePath)
            } else {
                val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                    ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
                mp.setDataSource(this, uri)
            }
            mp.isLooping = true
            mp.setVolume(volume, volume)
            mp.prepare()
            mp.start()
            player = mp
        } catch (_: Exception) {
            // Repli : sonnerie par défaut via Ringtone.
            try {
                val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                val ring = RingtoneManager.getRingtone(this, uri)
                if (Build.VERSION.SDK_INT >= 28) ring.isLooping = true
                // Conservée pour pouvoir l'arrêter : avant, ce repli
                // continuait de sonner après l'arrêt de l'écran.
                fallbackRingtone = ring
                ring.play()
            } catch (_: Exception) {
            }
        }
    }

    private fun startVibration() {
        try {
            @Suppress("DEPRECATION")
            val vibrator = getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
            val pattern = longArrayOf(0, 500, 300, 500, 800)
            if (Build.VERSION.SDK_INT >= 26) {
                vibrator.vibrate(
                    VibrationEffect.createWaveform(pattern, 0)
                )
            } else {
                @Suppress("DEPRECATION")
                vibrator.vibrate(pattern, 0)
            }
        } catch (_: Exception) {
        }
    }

    private fun notifyFullScreen(alarm: AlarmItem?) {
        try {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE)
                as NotificationManager
            if (Build.VERSION.SDK_INT >= 26) {
                nm.createNotificationChannel(
                    NotificationChannel(
                        "reveil", "Réveil",
                        NotificationManager.IMPORTANCE_HIGH
                    )
                )
            }
            val full = PendingIntent.getActivity(
                this, 7000 + alarmId,
                Intent(this, RingActivity::class.java)
                    .putExtra(Scheduler.EXTRA_ID, alarmId)
                    .putExtra(Scheduler.EXTRA_TIMER, isTimer),
                PendingIntent.FLAG_UPDATE_CURRENT or
                    if (Build.VERSION.SDK_INT >= 23) PendingIntent.FLAG_IMMUTABLE else 0
            )
            val builder = if (Build.VERSION.SDK_INT >= 26) {
                Notification.Builder(this, "reveil")
            } else {
                @Suppress("DEPRECATION")
                Notification.Builder(this)
            }
            val notification = builder
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle(if (isTimer) "Minuteur" else "Réveil")
                .setContentText(
                    alarm?.label?.takeIf { it.isNotEmpty() } ?: "C'est l'heure"
                )
                .setCategory(Notification.CATEGORY_ALARM)
                .setFullScreenIntent(full, true)
                .setOngoing(true)
                .build()
            nm.notify(7000 + alarmId, notification)
        } catch (_: Exception) {
        }
    }

    private fun stopAndFinish(snooze: Boolean) {
        if (stopped) return
        stopped = true
        handler.removeCallbacksAndMessages(null)
        try {
            player?.stop()
            player?.release()
        } catch (_: Exception) {
        }
        player = null
        try {
            fallbackRingtone?.stop()
        } catch (_: Exception) {
        }
        fallbackRingtone = null
        try {
            @Suppress("DEPRECATION")
            (getSystemService(Context.VIBRATOR_SERVICE) as Vibrator).cancel()
        } catch (_: Exception) {
        }
        try {
            (getSystemService(Context.NOTIFICATION_SERVICE)
                as NotificationManager).cancel(7000 + alarmId)
        } catch (_: Exception) {
        }
        if (snooze && !isTimer && alarmId >= 0) {
            Scheduler.snooze(this, alarmId, 5)
        }
        try {
            if (wakeLock?.isHeld == true) wakeLock?.release()
        } catch (_: Exception) {
        }
        finish()
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        return when (keyCode) {
            // OK ou 2 : arrêter (réveil et fin de minuteur).
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER,
            KeyEvent.KEYCODE_NUMPAD_ENTER,
            KeyEvent.KEYCODE_2, KeyEvent.KEYCODE_NUMPAD_2 -> {
                stopAndFinish(snooze = false)
                true
            }
            // 1 : reporter le réveil de 5 minutes. Sans effet sur le
            // minuteur, qui ne se reporte pas.
            KeyEvent.KEYCODE_1, KeyEvent.KEYCODE_NUMPAD_1 -> {
                if (!isTimer) stopAndFinish(snooze = true)
                true
            }
            // Volume : rôle système conservé.
            KeyEvent.KEYCODE_VOLUME_UP, KeyEvent.KEYCODE_VOLUME_DOWN ->
                super.onKeyDown(keyCode, event)
            // Retour et toutes les autres touches physiques : aucun
            // effet, pour éviter tout arrêt ou report accidentel.
            else -> true
        }
    }

    override fun onDestroy() {
        if (!stopped) stopAndFinish(snooze = false)
        super.onDestroy()
    }
}
