package fr.brice.horlogedpad

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

class MainActivity : Activity() {

    private enum class Screen { CLOCK, ALARMS, EDIT, CITIES, TIMER }

    private var screen = Screen.CLOCK
    private lateinit var content: LinearLayout
    private lateinit var bottomBar: LinearLayout
    private lateinit var titleText: TextView
    private val handler = Handler(Looper.getMainLooper())

    // Horloge mondiale
    private var clockBig: TextView? = null
    private var clockDate: TextView? = null

    private class CityRow(
        val zone: TimeZone,
        val time: TextView,
        val sub: TextView,
        val offset: String
    )

    private var cityRows = mutableListOf<CityRow>()
    private var lastMinute = -1L
    private var resumed = false

    // Formateurs créés une fois (thread principal uniquement) : avant,
    // plusieurs SimpleDateFormat étaient reconstruits 4 fois par seconde.
    private val fmtClockSec = SimpleDateFormat("HH:mm:ss", Locale.FRENCH)
    private val fmtClockDate = SimpleDateFormat("EEEE d MMMM yyyy", Locale.FRENCH)
    private val fmtCityTime = SimpleDateFormat("HH:mm", Locale.FRENCH)
    private val fmtCityDate = SimpleDateFormat("EEE d MMM", Locale.FRENCH)
    private val fmtNextAlarm = SimpleDateFormat("EEE d MMM HH:mm", Locale.FRENCH)
    private val fmtSaveAlarm = SimpleDateFormat("EEE d MMM 'à' HH:mm", Locale.FRENCH)

    // Édition réveil
    private var editing: AlarmItem? = null
    private var isNewAlarm = false
    private var pendingRingtoneName = ""

    // Minuteur / chronomètre
    private var timerMinutes = 5
    private var timerEndAt = 0L
    private var timerRemaining = 0L
    private var timerRunning = false
    private var timerText: TextView? = null
    private var chronoStart = 0L
    private var chronoElapsed = 0L
    private var chronoRunning = false
    private var chronoText: TextView? = null

    // Avant : réveil toutes les 250 ms en permanence, même écran éteint ou
    // application en arrière-plan, avec réécriture de tous les textes.
    // Maintenant : seulement au premier plan, calé sur la seconde affichée,
    // et rien du tout sur les écrans sans contenu dynamique. La fin du
    // minuteur est portée par une alarme système (Scheduler.scheduleTimer).
    private val ticker = object : Runnable {
        override fun run() {
            updateDynamic()
            scheduleNextTick()
        }
    }

    private fun scheduleNextTick() {
        handler.removeCallbacks(ticker)
        if (!resumed) return
        val delay: Long = when {
            chronoRunning && chronoText != null -> 250L
            clockBig != null ->
                1000L - (System.currentTimeMillis() % 1000L) + 5L
            timerRunning && timerText != null -> {
                val remaining = timerEndAt - System.currentTimeMillis()
                if (remaining <= 0) 50L else (remaining % 1000L) + 5L
            }
            else -> return
        }
        handler.postDelayed(ticker, delay)
    }

    private fun setTextIfChanged(view: TextView, value: String) {
        if (view.text.toString() != value) view.text = value
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Scheduler.rescheduleAll(this)
        buildShell()
        show(Screen.CLOCK)
    }

    override fun onResume() {
        super.onResume()
        resumed = true
        updateDynamic()
        scheduleNextTick()
    }

    override fun onPause() {
        resumed = false
        handler.removeCallbacks(ticker)
        super.onPause()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    private fun buildShell() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Ui.BG)
        }
        titleText = Ui.text(this, "Horloge D-pad", 20f, Ui.TEXT, bold = true).apply {
            setPadding(Ui.dp(this@MainActivity, 16), Ui.dp(this@MainActivity, 14),
                Ui.dp(this@MainActivity, 16), Ui.dp(this@MainActivity, 6))
            minimumHeight = Ui.dp(this@MainActivity, 48)
        }
        root.addView(titleText)
        val scroll = ScrollView(this).apply {
            isFillViewport = true
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
            )
        }
        content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(Ui.dp(this@MainActivity, 14), Ui.dp(this@MainActivity, 6),
                Ui.dp(this@MainActivity, 14), Ui.dp(this@MainActivity, 14))
        }
        scroll.addView(content)
        root.addView(scroll)
        bottomBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(Ui.dp(this@MainActivity, 10), Ui.dp(this@MainActivity, 8),
                Ui.dp(this@MainActivity, 10), Ui.dp(this@MainActivity, 12))
        }
        root.addView(bottomBar)
        setContentView(root)
    }

    private fun setBottomBar(buttons: List<Triple<String, Boolean, () -> Unit>>) {
        bottomBar.removeAllViews()
        for ((label, active, action) in buttons) {
            val button = Ui.bottomButton(this, label, active)
            button.setOnClickListener { action() }
            bottomBar.addView(button)
        }
    }

    private fun mainBottomBar(active: Screen) {
        setBottomBar(
            listOf(
                Triple("Horloge", active == Screen.CLOCK) { show(Screen.CLOCK) },
                Triple("Réveils", active == Screen.ALARMS) { show(Screen.ALARMS) },
                Triple("Minuteur", active == Screen.TIMER) { show(Screen.TIMER) }
            )
        )
    }

    private fun show(target: Screen) {
        screen = target
        lastMinute = -1L // forcer le remplissage des villes/date du nouvel écran
        content.removeAllViews()
        clockBig = null
        clockDate = null
        cityRows.clear()
        timerText = null
        chronoText = null
        when (target) {
            Screen.CLOCK -> buildClock()
            Screen.ALARMS -> buildAlarms()
            Screen.EDIT -> buildEdit()
            Screen.CITIES -> buildCities()
            Screen.TIMER -> buildTimer()
        }
        // Focus initial : premier élément focusable du contenu.
        content.post {
            val first = firstFocusable(content)
            first?.requestFocus()
        }
        scheduleNextTick()
    }

    private fun firstFocusable(parent: LinearLayout): View? {
        for (i in 0 until parent.childCount) {
            val child = parent.getChildAt(i)
            if (child.isFocusable && child.visibility == View.VISIBLE) return child
            if (child is LinearLayout) firstFocusable(child)?.let { return it }
        }
        return null
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode == KeyEvent.KEYCODE_BACK) {
            when (screen) {
                Screen.EDIT, Screen.CITIES -> {
                    show(if (screen == Screen.EDIT) Screen.ALARMS else Screen.CLOCK)
                    return true
                }
                Screen.ALARMS, Screen.TIMER -> {
                    show(Screen.CLOCK)
                    return true
                }
                Screen.CLOCK -> return super.onKeyDown(keyCode, event)
            }
        }
        return super.onKeyDown(keyCode, event)
    }

    // ---------- Horloge mondiale ----------

    private fun buildClock() {
        titleText.text = "Horloge"
        mainBottomBar(Screen.CLOCK)
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            background = Ui.panelBg(this@MainActivity)
            setPadding(Ui.dp(this@MainActivity, 16), Ui.dp(this@MainActivity, 18),
                Ui.dp(this@MainActivity, 16), Ui.dp(this@MainActivity, 18))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = Ui.dp(this@MainActivity, 12) }
        }
        clockBig = Ui.text(this, "--:--", 64f, Ui.TEXT, bold = true).apply {
            gravity = Gravity.CENTER
        }
        panel.addView(clockBig)
        clockDate = Ui.text(this, "", 16f, Ui.SECONDARY).apply {
            gravity = Gravity.CENTER
        }
        panel.addView(clockDate)
        val next = nextAlarmText()
        if (next != null) {
            panel.addView(Ui.text(this, next, 15f, Ui.ACCENT, bold = true).apply {
                gravity = Gravity.CENTER
                setPadding(0, Ui.dp(this@MainActivity, 8), 0, 0)
            })
        }
        content.addView(panel)

        content.addView(Ui.text(this, "Fuseaux horaires", 15f, Ui.SECONDARY, bold = true).apply {
            setPadding(Ui.dp(this@MainActivity, 4), 0, 0, Ui.dp(this@MainActivity, 8))
        })
        val cities = Store.loadCities(this)
        for (zoneId in cities) {
            val row = Ui.row(this)
            val left = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            left.addView(Ui.text(this, Cities.nameOf(zoneId), 18f, Ui.TEXT, bold = true))
            val sub = Ui.text(this, "", 13f, Ui.SECONDARY)
            left.addView(sub)
            row.addView(left)
            val time = Ui.text(this, "--:--", 24f, Ui.TEXT, bold = true)
            row.addView(time)
            // Fuseau et décalage calculés une fois : ils ne changent qu'au
            // changement d'heure, pas à chaque seconde.
            cityRows.add(CityRow(TimeZone.getTimeZone(zoneId), time, sub, offsetText(zoneId)))
            row.setOnClickListener {
                val list = Store.loadCities(this)
                list.remove(zoneId)
                Store.saveCities(this, list)
                Toast.makeText(
                    this, "${Cities.nameOf(zoneId)} retirée", Toast.LENGTH_SHORT
                ).show()
                show(Screen.CLOCK)
            }
            content.addView(row)
        }
        val addRow = Ui.row(this)
        addRow.addView(Ui.text(this, "+ Ajouter une ville", 17f, Ui.ACCENT, bold = true))
        addRow.setOnClickListener { show(Screen.CITIES) }
        content.addView(addRow)
        content.addView(Ui.text(
            this, "OK sur une ville la retire de la liste.", 13f, Ui.SECONDARY
        ).apply {
            setPadding(Ui.dp(this@MainActivity, 4), Ui.dp(this@MainActivity, 4), 0, 0)
        })
        updateDynamic()
    }

    private fun nextAlarmText(): String? {
        val alarms = Store.loadAlarms(this).filter { it.enabled }
        var best: Pair<AlarmItem, Long>? = null
        for (a in alarms) {
            val t = Store.nextTrigger(a)
            if (t > 0 && (best == null || t < best.second)) best = a to t
        }
        val (alarm, trigger) = best ?: return null
        val label = if (alarm.label.isNotEmpty()) " · ${alarm.label}" else ""
        return "Prochain réveil : ${fmtNextAlarm.format(Date(trigger))}$label"
    }

    private fun buildCities() {
        titleText.text = "Ajouter une ville"
        setBottomBar(
            listOf(
                Triple("Retour", false) { show(Screen.CLOCK) },
                Triple("Horloge", true) { show(Screen.CLOCK) },
                Triple("Réveils", false) { show(Screen.ALARMS) }
            )
        )
        val current = Store.loadCities(this)
        for ((name, zoneId) in Cities.ALL) {
            if (zoneId in current) continue
            val row = Ui.row(this)
            val left = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            left.addView(Ui.text(this, name, 17f, Ui.TEXT, bold = true))
            left.addView(Ui.text(this, offsetText(zoneId), 13f, Ui.SECONDARY))
            row.addView(left)
            row.addView(Ui.text(this, timeInZone(zoneId), 20f, Ui.TEXT, bold = true))
            row.setOnClickListener {
                val list = Store.loadCities(this)
                if (zoneId !in list) list.add(zoneId)
                Store.saveCities(this, list)
                show(Screen.CLOCK)
            }
            content.addView(row)
        }
    }

    private fun timeInZone(zoneId: String): String {
        fmtCityTime.timeZone = TimeZone.getTimeZone(zoneId)
        return fmtCityTime.format(Date())
    }

    private fun offsetText(zoneId: String): String {
        val now = System.currentTimeMillis()
        val diffMs = TimeZone.getTimeZone(zoneId).getOffset(now) -
            TimeZone.getDefault().getOffset(now)
        if (diffMs == 0) return "Même heure que le Keitai"
        val totalMin = diffMs / 60000
        val sign = if (totalMin > 0) "+" else "−"
        val abs = kotlin.math.abs(totalMin)
        val h = abs / 60
        val m = abs % 60
        val amount = if (m == 0) "${h} h" else "${h} h ${m} min"
        return "$sign$amount par rapport au Keitai"
    }

    private fun updateDynamic() {
        val nowMs = System.currentTimeMillis()
        val now = Date(nowMs)
        clockBig?.let { setTextIfChanged(it, fmtClockSec.format(now)) }
        // Date et villes : une fois par minute suffit (affichage HH:mm),
        // et seulement si le texte change, pour éviter redessins inutiles.
        val minute = nowMs / 60_000L
        if (minute != lastMinute) {
            lastMinute = minute
            clockDate?.let {
                setTextIfChanged(
                    it,
                    fmtClockDate.format(now).replaceFirstChar { c -> c.uppercase() }
                )
            }
            for (row in cityRows) {
                fmtCityTime.timeZone = row.zone
                setTextIfChanged(row.time, fmtCityTime.format(now))
                fmtCityDate.timeZone = row.zone
                setTextIfChanged(row.sub, "${fmtCityDate.format(now)} · ${row.offset}")
            }
        }
        if (timerRunning) {
            val remaining = timerEndAt - nowMs
            if (remaining <= 0) {
                timerRunning = false
                timerRemaining = 0
                Scheduler.cancelTimer(this)
                // Si l'alarme système a déjà sonné pendant que
                // l'application était en arrière-plan, ne pas relancer.
                val prefs = getSharedPreferences("horloge", MODE_PRIVATE)
                val alreadyRang = prefs.getLong("timer_fired_end", 0L) == timerEndAt
                if (alreadyRang) {
                    prefs.edit().remove("timer_fired_end").apply()
                } else {
                    startActivity(
                        Intent(this, RingActivity::class.java)
                            .putExtra(Scheduler.EXTRA_TIMER, true)
                            .putExtra(Scheduler.EXTRA_ID, -2)
                    )
                }
            } else {
                timerRemaining = remaining
            }
        }
        timerText?.let {
            setTextIfChanged(
                it,
                formatDuration(
                    if (timerRunning || timerRemaining > 0) timerRemaining
                    else timerMinutes * 60_000L
                )
            )
        }
        chronoText?.let {
            setTextIfChanged(
                it,
                formatChrono(
                    chronoElapsed + if (chronoRunning)
                        nowMs - chronoStart else 0
                )
            )
        }
    }

    private fun formatDuration(ms: Long): String {
        val totalSec = (ms + 999) / 1000
        val h = totalSec / 3600
        val m = (totalSec % 3600) / 60
        val s = totalSec % 60
        return if (h > 0) "%d:%02d:%02d".format(h, m, s)
        else "%02d:%02d".format(m, s)
    }

    private fun formatChrono(ms: Long): String {
        val totalSec = ms / 1000
        val m = totalSec / 60
        val s = totalSec % 60
        val cs = (ms % 1000) / 10
        return "%02d:%02d.%02d".format(m, s, cs)
    }

    // ---------- Réveils ----------

    private fun daysText(mask: Int): String {
        if (mask == 0) return "Une fois"
        if (mask == 0b1111111) return "Tous les jours"
        if (mask == 0b0011111) return "Lundi au vendredi"
        val names = listOf("lun", "mar", "mer", "jeu", "ven", "sam", "dim")
        return names.filterIndexed { i, _ -> mask and (1 shl i) != 0 }
            .joinToString(" ")
    }

    private fun buildAlarms() {
        titleText.text = "Réveils"
        mainBottomBar(Screen.ALARMS)
        val alarms = Store.loadAlarms(this)
            .sortedWith(compareBy({ it.hour }, { it.minute }))
        if (alarms.isEmpty()) {
            content.addView(Ui.text(
                this, "Aucun réveil pour le moment.", 16f, Ui.SECONDARY
            ).apply {
                setPadding(Ui.dp(this@MainActivity, 4), Ui.dp(this@MainActivity, 8),
                    0, Ui.dp(this@MainActivity, 12))
            })
        }
        for (alarm in alarms) {
            val row = Ui.row(this)
            val left = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            left.addView(Ui.text(
                this, "%02d:%02d".format(alarm.hour, alarm.minute),
                30f, if (alarm.enabled) Ui.TEXT else Ui.SECONDARY, bold = true
            ))
            val sub = buildString {
                append(daysText(alarm.daysMask))
                if (alarm.label.isNotEmpty()) append(" · ").append(alarm.label)
                if (alarm.ringtoneName.isNotEmpty()) {
                    append(" · ").append(alarm.ringtoneName)
                }
            }
            left.addView(Ui.text(this, sub, 13f, Ui.SECONDARY))
            row.addView(left)
            row.addView(Ui.text(
                this, if (alarm.enabled) "Activé" else "Coupé",
                14f, if (alarm.enabled) Ui.ACCENT else Ui.SECONDARY, bold = true
            ))
            row.setOnClickListener {
                editing = alarm.copy()
                isNewAlarm = false
                pendingRingtoneName = alarm.ringtoneName
                show(Screen.EDIT)
            }
            row.setOnKeyListener { _, keyCode, event ->
                if (event.action == KeyEvent.ACTION_DOWN &&
                    (keyCode == KeyEvent.KEYCODE_DPAD_LEFT ||
                        keyCode == KeyEvent.KEYCODE_DPAD_RIGHT)
                ) {
                    val list = Store.loadAlarms(this)
                    val target = list.firstOrNull { it.id == alarm.id }
                    if (target != null) {
                        target.enabled = !target.enabled
                        Store.saveAlarms(this, list)
                        Scheduler.schedule(this, target)
                        show(Screen.ALARMS)
                    }
                    true
                } else false
            }
            content.addView(row)
        }
        val addRow = Ui.row(this)
        addRow.addView(Ui.text(this, "+ Nouveau réveil", 17f, Ui.ACCENT, bold = true))
        addRow.setOnClickListener {
            val cal = Calendar.getInstance()
            editing = AlarmItem(
                Store.nextId(this), 7, 0, 0b0011111, "", true, "", ""
            )
            isNewAlarm = true
            pendingRingtoneName = ""
            show(Screen.EDIT)
        }
        content.addView(addRow)
        content.addView(Ui.text(
            this,
            "OK : modifier · ◀ ▶ sur un réveil : activer/couper.",
            13f, Ui.SECONDARY
        ).apply {
            setPadding(Ui.dp(this@MainActivity, 4), Ui.dp(this@MainActivity, 4), 0, 0)
        })
    }

    // ---------- Édition d'un réveil ----------

    private fun adjustRow(
        label: String,
        valueText: () -> String,
        onAdjust: (Int) -> Unit
    ): LinearLayout {
        val row = Ui.row(this)
        row.addView(Ui.text(this, label, 16f, Ui.SECONDARY).apply {
            layoutParams = LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })
        val value = Ui.text(this, valueText(), 22f, Ui.TEXT, bold = true)
        row.addView(value)
        row.addView(Ui.text(this, "  ◀ ▶", 15f, Ui.ACCENT, bold = true))
        row.setOnKeyListener { _, keyCode, event ->
            if (event.action != KeyEvent.ACTION_DOWN) return@setOnKeyListener false
            when (keyCode) {
                KeyEvent.KEYCODE_DPAD_LEFT -> {
                    onAdjust(-1); value.text = valueText(); true
                }
                KeyEvent.KEYCODE_DPAD_RIGHT -> {
                    onAdjust(1); value.text = valueText(); true
                }
                else -> false
            }
        }
        return row
    }

    private fun buildEdit() {
        val alarm = editing ?: run { show(Screen.ALARMS); return }
        titleText.text = if (isNewAlarm) "Nouveau réveil" else "Modifier le réveil"
        setBottomBar(
            listOf(
                Triple("Retour", false) { show(Screen.ALARMS) },
                Triple("Enregistrer", true) { saveEditing() },
                Triple("Supprimer", false) { deleteEditing() }
            )
        )

        content.addView(adjustRow("Heure", { "%02d".format(alarm.hour) }) {
            alarm.hour = (alarm.hour + it + 24) % 24
        })
        content.addView(adjustRow("Minutes", { "%02d".format(alarm.minute) }) {
            alarm.minute = (alarm.minute + it + 60) % 60
        })

        content.addView(Ui.text(this, "Jours de répétition", 15f, Ui.SECONDARY, bold = true).apply {
            setPadding(Ui.dp(this@MainActivity, 4), Ui.dp(this@MainActivity, 6),
                0, Ui.dp(this@MainActivity, 8))
        })
        val daysRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = Ui.dp(this@MainActivity, 10) }
        }
        val dayLetters = listOf("L", "M", "M", "J", "V", "S", "D")
        for (i in 0..6) {
            val selected = alarm.daysMask and (1 shl i) != 0
            val cell = Ui.bottomButton(this, dayLetters[i], selected)
            cell.minimumHeight = Ui.dp(this, 48)
            cell.setOnClickListener {
                alarm.daysMask = alarm.daysMask xor (1 shl i)
                show(Screen.EDIT)
            }
            daysRow.addView(cell)
        }
        content.addView(daysRow)
        content.addView(Ui.text(
            this,
            if (alarm.daysMask == 0) "Aucun jour : réveil une seule fois."
            else daysText(alarm.daysMask),
            13f, Ui.SECONDARY
        ).apply {
            setPadding(Ui.dp(this@MainActivity, 4), 0, 0, Ui.dp(this@MainActivity, 10))
        })

        content.addView(Ui.text(this, "Libellé", 15f, Ui.SECONDARY, bold = true).apply {
            setPadding(Ui.dp(this@MainActivity, 4), 0, 0, Ui.dp(this@MainActivity, 6))
        })
        val labelInput = EditText(this).apply {
            setText(alarm.label)
            hint = "Ex. Travail"
            setHintTextColor(Ui.SECONDARY)
            setTextColor(Ui.TEXT)
            textSize = 17f
            isFocusable = true
            background = Ui.focusBg(this@MainActivity)
            setPadding(Ui.dp(this@MainActivity, 16), Ui.dp(this@MainActivity, 12),
                Ui.dp(this@MainActivity, 16), Ui.dp(this@MainActivity, 12))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = Ui.dp(this@MainActivity, 10) }
            setOnFocusChangeListener { _, hasFocus ->
                if (!hasFocus) alarm.label = text.toString().trim()
            }
        }
        labelInput.tag = "labelInput"
        content.addView(labelInput)

        val ringRow = Ui.row(this)
        val ringLeft = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        ringLeft.addView(Ui.text(this, "Sonnerie", 16f, Ui.SECONDARY))
        ringLeft.addView(Ui.text(
            this,
            pendingRingtoneName.ifEmpty { "Sonnerie par défaut" },
            16f, Ui.TEXT, bold = true
        ))
        ringRow.addView(ringLeft)
        ringRow.addView(Ui.text(this, "Choisir MP3", 14f, Ui.ACCENT, bold = true))
        ringRow.setOnClickListener { pickRingtone() }
        ringRow.setOnKeyListener { _, keyCode, event ->
            if (event.action == KeyEvent.ACTION_DOWN &&
                (keyCode == KeyEvent.KEYCODE_DPAD_LEFT ||
                    keyCode == KeyEvent.KEYCODE_DPAD_RIGHT)
            ) {
                alarm.ringtonePath = ""
                pendingRingtoneName = ""
                show(Screen.EDIT)
                true
            } else false
        }
        content.addView(ringRow)
        content.addView(Ui.text(
            this,
            "OK : choisir un MP3 dans Datafolder · ◀ ▶ : sonnerie par défaut.",
            13f, Ui.SECONDARY
        ).apply {
            setPadding(Ui.dp(this@MainActivity, 4), 0, 0, Ui.dp(this@MainActivity, 10))
        })

        val enabledRow = Ui.row(this)
        enabledRow.addView(Ui.text(this, "Réveil activé", 16f, Ui.TEXT).apply {
            layoutParams = LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })
        enabledRow.addView(Ui.text(
            this, if (alarm.enabled) "Oui" else "Non",
            17f, if (alarm.enabled) Ui.ACCENT else Ui.SECONDARY, bold = true
        ))
        enabledRow.setOnClickListener {
            alarm.enabled = !alarm.enabled
            show(Screen.EDIT)
        }
        content.addView(enabledRow)
    }

    private fun currentLabelInput(): String? {
        fun search(parent: LinearLayout): String? {
            for (i in 0 until parent.childCount) {
                val child = parent.getChildAt(i)
                if (child.tag == "labelInput" && child is EditText) {
                    return child.text.toString().trim()
                }
                if (child is LinearLayout) search(child)?.let { return it }
            }
            return null
        }
        return search(content)
    }

    private fun saveEditing() {
        val alarm = editing ?: return
        currentLabelInput()?.let { alarm.label = it }
        alarm.ringtoneName = pendingRingtoneName
        val list = Store.loadAlarms(this)
        val index = list.indexOfFirst { it.id == alarm.id }
        if (index >= 0) list[index] = alarm else list.add(alarm)
        Store.saveAlarms(this, list)
        Scheduler.schedule(this, alarm)
        val trigger = Store.nextTrigger(alarm)
        val message = if (alarm.enabled && trigger > 0) {
            "Réveil ${fmtSaveAlarm.format(Date(trigger))}"
        } else "Réveil enregistré (coupé)"
        Toast.makeText(this, message, Toast.LENGTH_LONG).show()
        show(Screen.ALARMS)
    }

    private fun deleteEditing() {
        val alarm = editing ?: return
        Scheduler.cancel(this, alarm.id)
        val list = Store.loadAlarms(this)
        list.removeAll { it.id == alarm.id }
        Store.saveAlarms(this, list)
        Toast.makeText(this, "Réveil supprimé", Toast.LENGTH_SHORT).show()
        show(Screen.ALARMS)
    }

    private fun pickRingtone() {
        if (!AudioPicker.hasPermission(this)) {
            AudioPicker.requestPermission(this)
            return
        }
        if (!AudioPicker.launch(this, REQUEST_RINGTONE)) {
            Toast.makeText(
                this, "Aucun explorateur de fichiers trouvé", Toast.LENGTH_LONG
            ).show()
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == AudioPicker.PERMISSION_REQUEST) {
            // Même sans permission, Datafolder peut renvoyer un droit
            // de lecture avec le fichier : on tente quand même.
            if (!AudioPicker.launch(this, REQUEST_RINGTONE)) {
                Toast.makeText(
                    this, "Aucun explorateur de fichiers trouvé", Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    @Deprecated("startActivityForResult")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQUEST_RINGTONE) return
        val alarm = editing ?: return
        val uri = AudioPicker.extractUri(data)
        if (uri == null) {
            if (resultCode == RESULT_OK) {
                Toast.makeText(this, "Aucun fichier reçu", Toast.LENGTH_LONG).show()
            }
            return
        }
        val name = AudioPicker.displayName(this, uri)
        Toast.makeText(this, "Copie de $name…", Toast.LENGTH_SHORT).show()
        Thread {
            val (file, error) = AudioPicker.copyToInternal(this, uri, alarm.id)
            runOnUiThread {
                if (file != null) {
                    alarm.ringtonePath = file.absolutePath
                    pendingRingtoneName = name
                    Toast.makeText(this, "Sonnerie : $name", Toast.LENGTH_LONG).show()
                } else {
                    Toast.makeText(
                        this, "Lecture impossible : $error", Toast.LENGTH_LONG
                    ).show()
                }
                if (screen == Screen.EDIT) show(Screen.EDIT)
            }
        }.start()
    }

    // ---------- Minuteur et chronomètre ----------

    private fun buildTimer() {
        titleText.text = "Minuteur"
        mainBottomBar(Screen.TIMER)

        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            background = Ui.panelBg(this@MainActivity)
            setPadding(Ui.dp(this@MainActivity, 16), Ui.dp(this@MainActivity, 16),
                Ui.dp(this@MainActivity, 16), Ui.dp(this@MainActivity, 16))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = Ui.dp(this@MainActivity, 12) }
        }
        timerText = Ui.text(this, formatDuration(timerMinutes * 60_000L),
            56f, Ui.TEXT, bold = true).apply { gravity = Gravity.CENTER }
        panel.addView(timerText)
        content.addView(panel)

        content.addView(adjustRow("Durée (minutes)", { "$timerMinutes" }) {
            if (!timerRunning) {
                timerMinutes = (timerMinutes + it).coerceIn(1, 720)
                timerRemaining = 0
                timerText?.text = formatDuration(timerMinutes * 60_000L)
            }
        })
        val timerButtons = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = Ui.dp(this@MainActivity, 18) }
        }
        val startPause = Ui.bottomButton(
            this, if (timerRunning) "Pause" else "Démarrer", timerRunning
        )
        startPause.setOnClickListener {
            if (timerRunning) {
                timerRemaining = maxOf(0, timerEndAt - System.currentTimeMillis())
                timerRunning = false
                Scheduler.cancelTimer(this)
            } else {
                val duration = if (timerRemaining > 0) timerRemaining
                else timerMinutes * 60_000L
                timerEndAt = System.currentTimeMillis() + duration
                timerRunning = true
                getSharedPreferences("horloge", MODE_PRIVATE).edit()
                    .remove("timer_fired_end").apply()
                Scheduler.scheduleTimer(this, timerEndAt)
            }
            show(Screen.TIMER)
        }
        timerButtons.addView(startPause)
        val reset = Ui.bottomButton(this, "Remise à zéro", false)
        reset.setOnClickListener {
            timerRunning = false
            timerRemaining = 0
            Scheduler.cancelTimer(this)
            show(Screen.TIMER)
        }
        timerButtons.addView(reset)
        content.addView(timerButtons)

        content.addView(Ui.text(this, "Chronomètre", 15f, Ui.SECONDARY, bold = true).apply {
            setPadding(Ui.dp(this@MainActivity, 4), 0, 0, Ui.dp(this@MainActivity, 8))
        })
        val chronoPanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            background = Ui.panelBg(this@MainActivity)
            setPadding(Ui.dp(this@MainActivity, 16), Ui.dp(this@MainActivity, 14),
                Ui.dp(this@MainActivity, 16), Ui.dp(this@MainActivity, 14))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = Ui.dp(this@MainActivity, 12) }
        }
        chronoText = Ui.text(this, formatChrono(chronoElapsed),
            44f, Ui.TEXT, bold = true).apply { gravity = Gravity.CENTER }
        chronoPanel.addView(chronoText)
        content.addView(chronoPanel)
        val chronoButtons = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        val chronoButton = Ui.bottomButton(
            this, if (chronoRunning) "Pause" else "Démarrer", chronoRunning
        )
        chronoButton.setOnClickListener {
            if (chronoRunning) {
                chronoElapsed += System.currentTimeMillis() - chronoStart
                chronoRunning = false
            } else {
                chronoStart = System.currentTimeMillis()
                chronoRunning = true
            }
            show(Screen.TIMER)
        }
        chronoButtons.addView(chronoButton)
        val chronoReset = Ui.bottomButton(this, "Remise à zéro", false)
        chronoReset.setOnClickListener {
            chronoRunning = false
            chronoElapsed = 0
            show(Screen.TIMER)
        }
        chronoButtons.addView(chronoReset)
        content.addView(chronoButtons)
        updateDynamic()
    }

    companion object {
        private const val REQUEST_RINGTONE = 41
    }
}
