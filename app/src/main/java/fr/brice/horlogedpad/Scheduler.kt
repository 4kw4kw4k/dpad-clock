package fr.brice.horlogedpad

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build

object Scheduler {
    const val EXTRA_ID = "alarmId"
    const val EXTRA_SNOOZE = "snooze"
    const val EXTRA_TIMER = "timer"
    const val EXTRA_TIMER_END = "timerEnd"

    private fun pending(ctx: Context, id: Int, snooze: Boolean): PendingIntent {
        val intent = Intent(ctx, AlarmReceiver::class.java)
            .putExtra(EXTRA_ID, id)
            .putExtra(EXTRA_SNOOZE, snooze)
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or
            if (Build.VERSION.SDK_INT >= 23) PendingIntent.FLAG_IMMUTABLE else 0
        return PendingIntent.getBroadcast(ctx, id * 2 + if (snooze) 1 else 0, intent, flags)
    }

    fun schedule(ctx: Context, a: AlarmItem) {
        val am = ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val trigger = Store.nextTrigger(a)
        if (trigger < 0) {
            am.cancel(pending(ctx, a.id, false))
            return
        }
        val show = PendingIntent.getActivity(
            ctx, 9000 + a.id,
            Intent(ctx, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or
                if (Build.VERSION.SDK_INT >= 23) PendingIntent.FLAG_IMMUTABLE else 0
        )
        // setAlarmClock : exact, exempté des restrictions Doze et des
        // permissions d'alarme exacte, icône réveil dans la barre d'état.
        am.setAlarmClock(
            AlarmManager.AlarmClockInfo(trigger, show),
            pending(ctx, a.id, false)
        )
    }

    fun cancel(ctx: Context, id: Int) {
        val am = ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        am.cancel(pending(ctx, id, false))
        am.cancel(pending(ctx, id, true))
    }

    fun snooze(ctx: Context, id: Int, minutes: Int = 5) {
        val am = ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val trigger = System.currentTimeMillis() + minutes * 60_000L
        val show = PendingIntent.getActivity(
            ctx, 9000 + id,
            Intent(ctx, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or
                if (Build.VERSION.SDK_INT >= 23) PendingIntent.FLAG_IMMUTABLE else 0
        )
        am.setAlarmClock(
            AlarmManager.AlarmClockInfo(trigger, show),
            pending(ctx, id, true)
        )
    }

    fun rescheduleAll(ctx: Context) {
        for (a in Store.loadAlarms(ctx)) schedule(ctx, a)
    }

    // Minuteur : alarme exacte système plutôt qu'un ticker qui tourne en
    // arrière-plan. Le minuteur sonne même si l'application est fermée ou
    // le processus tué, et le processeur peut dormir en attendant.
    private fun timerPending(ctx: Context, endAt: Long = 0L): PendingIntent {
        val intent = Intent(ctx, AlarmReceiver::class.java)
            .putExtra(EXTRA_ID, -2)
            .putExtra(EXTRA_TIMER, true)
            .putExtra(EXTRA_TIMER_END, endAt)
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or
            if (Build.VERSION.SDK_INT >= 23) PendingIntent.FLAG_IMMUTABLE else 0
        return PendingIntent.getBroadcast(ctx, 777001, intent, flags)
    }

    fun scheduleTimer(ctx: Context, endAt: Long) {
        try {
            val am = ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            val show = PendingIntent.getActivity(
                ctx, 777002,
                Intent(ctx, MainActivity::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or
                    if (Build.VERSION.SDK_INT >= 23) PendingIntent.FLAG_IMMUTABLE else 0
            )
            am.setAlarmClock(
                AlarmManager.AlarmClockInfo(endAt, show),
                timerPending(ctx, endAt)
            )
        } catch (_: Exception) {
            // Repli : le ticker au premier plan détectera la fin comme avant.
        }
    }

    fun cancelTimer(ctx: Context) {
        try {
            val am = ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            am.cancel(timerPending(ctx))
        } catch (_: Exception) {
        }
    }
}

class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        if (intent.getBooleanExtra(Scheduler.EXTRA_TIMER, false)) {
            // Trace pour que MainActivity, à la reprise, ne relance pas
            // une seconde sonnerie pour la même échéance.
            ctx.getSharedPreferences("horloge", Context.MODE_PRIVATE).edit()
                .putLong(
                    "timer_fired_end",
                    intent.getLongExtra(Scheduler.EXTRA_TIMER_END, 0L)
                ).apply()
            val ring = Intent(ctx, RingActivity::class.java)
                .putExtra(Scheduler.EXTRA_ID, -2)
                .putExtra(Scheduler.EXTRA_TIMER, true)
                .addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP
                )
            ctx.startActivity(ring)
            return
        }
        val id = intent.getIntExtra(Scheduler.EXTRA_ID, -1)
        val snooze = intent.getBooleanExtra(Scheduler.EXTRA_SNOOZE, false)
        val alarms = Store.loadAlarms(ctx)
        val alarm = alarms.firstOrNull { it.id == id } ?: return
        if (!snooze) {
            if (alarm.daysMask == 0) {
                alarm.enabled = false
                Store.saveAlarms(ctx, alarms)
            } else {
                Scheduler.schedule(ctx, alarm)
            }
        }
        val ring = Intent(ctx, RingActivity::class.java)
            .putExtra(Scheduler.EXTRA_ID, id)
            .addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP
            )
        ctx.startActivity(ring)
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        Scheduler.rescheduleAll(ctx)
    }
}
