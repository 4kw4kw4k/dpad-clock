package fr.brice.horlogedpad

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar

data class AlarmItem(
    var id: Int,
    var hour: Int,
    var minute: Int,
    var daysMask: Int, // bit0=lundi ... bit6=dimanche, 0 = une fois
    var label: String,
    var enabled: Boolean,
    var ringtonePath: String, // fichier interne copié, "" = sonnerie par défaut
    var ringtoneName: String
)

object Store {
    private fun prefs(ctx: Context) =
        ctx.getSharedPreferences("horloge", Context.MODE_PRIVATE)

    fun loadAlarms(ctx: Context): MutableList<AlarmItem> {
        val raw = prefs(ctx).getString("alarms", "[]") ?: "[]"
        val out = mutableListOf<AlarmItem>()
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                out.add(
                    AlarmItem(
                        o.getInt("id"), o.getInt("h"), o.getInt("m"),
                        o.optInt("days", 0), o.optString("label", ""),
                        o.optBoolean("on", true), o.optString("ring", ""),
                        o.optString("ringName", "")
                    )
                )
            }
        } catch (_: Exception) {
        }
        return out
    }

    fun saveAlarms(ctx: Context, alarms: List<AlarmItem>) {
        val arr = JSONArray()
        for (a in alarms) {
            arr.put(
                JSONObject()
                    .put("id", a.id).put("h", a.hour).put("m", a.minute)
                    .put("days", a.daysMask).put("label", a.label)
                    .put("on", a.enabled).put("ring", a.ringtonePath)
                    .put("ringName", a.ringtoneName)
            )
        }
        prefs(ctx).edit().putString("alarms", arr.toString()).apply()
    }

    fun nextId(ctx: Context): Int {
        val p = prefs(ctx)
        val id = p.getInt("nextId", 1)
        p.edit().putInt("nextId", id + 1).apply()
        return id
    }

    fun loadCities(ctx: Context): MutableList<String> {
        val raw = prefs(ctx).getString("cities", null)
            ?: return mutableListOf("Europe/London", "America/New_York", "Asia/Tokyo")
        return try {
            val arr = JSONArray(raw)
            MutableList(arr.length()) { arr.getString(it) }
        } catch (_: Exception) {
            mutableListOf()
        }
    }

    fun saveCities(ctx: Context, cities: List<String>) {
        prefs(ctx).edit().putString("cities", JSONArray(cities).toString()).apply()
    }

    /** Prochain déclenchement strictement après [from], ou -1 si désactivé. */
    fun nextTrigger(a: AlarmItem, from: Long = System.currentTimeMillis()): Long {
        if (!a.enabled) return -1
        // Un seul Calendar réutilisé (avant : jusqu'à 9 allocations par appel,
        // dont une inutilisée). add(DAY_OF_YEAR) conserve l'heure murale,
        // y compris aux changements d'heure.
        val c = Calendar.getInstance()
        c.timeInMillis = from
        for (add in 0..7) {
            if (add > 0) c.add(Calendar.DAY_OF_YEAR, 1)
            c.set(Calendar.HOUR_OF_DAY, a.hour)
            c.set(Calendar.MINUTE, a.minute)
            c.set(Calendar.SECOND, 0)
            c.set(Calendar.MILLISECOND, 0)
            if (c.timeInMillis <= from) continue
            if (a.daysMask == 0) return c.timeInMillis
            // Calendar: dimanche=1 ... samedi=7 -> bit lundi=0
            val bit = (c.get(Calendar.DAY_OF_WEEK) + 5) % 7
            if (a.daysMask and (1 shl bit) != 0) return c.timeInMillis
        }
        return -1
    }
}
