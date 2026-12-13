package io.github.em07amed.drivefleet.trips

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * The trip history, as a small JSON file in the app's private storage (newest
 * last, the most recent 1000 kept).
 * trip statistics.
 */
object TripLog {
    private const val MAX = 1000

    private fun file(ctx: Context) = File(ctx.filesDir, "trips.json")

    @Synchronized
    fun add(ctx: Context, r: TripRecord) {
        val all = load(ctx).toMutableList()
        all += r
        save(ctx, all)
    }

    @Synchronized
    fun remove(ctx: Context, start: Long) {
        save(ctx, load(ctx).filter { it.start != start })
    }

    private fun save(ctx: Context, all: List<TripRecord>) {
        val keep = all.takeLast(MAX)
        val arr = JSONArray()
        for (t in keep) arr.put(
            JSONObject()
                .put("start", t.start).put("end", t.end).put("m", t.meters)
                .put("max", t.maxKmh).put("over", t.overCount).put("l", t.litres).put("cost", t.cost)
                .apply {
                    t.harshBrakes?.let { put("hb", it) }
                    t.harshAccels?.let { put("ha", it) }
                    t.overSecs?.let { put("os", it) }
                },
        )
        val f = file(ctx)
        val tmp = File(f.parentFile, f.name + ".tmp")
        tmp.writeText(arr.toString())
        tmp.renameTo(f)
    }

    @Synchronized
    fun load(ctx: Context): List<TripRecord> {
        val f = file(ctx)
        if (!f.exists()) return emptyList()
        return runCatching {
            val arr = JSONArray(f.readText())
            List(arr.length()) { i ->
                val o = arr.getJSONObject(i)
                TripRecord(
                    o.getLong("start"), o.getLong("end"), o.getDouble("m"), o.optInt("max"), o.optInt("over"),
                    o.optDouble("l", 0.0), o.optDouble("cost", 0.0),
                    if (o.has("hb")) o.getInt("hb") else null,
                    if (o.has("ha")) o.getInt("ha") else null,
                    if (o.has("os")) o.getInt("os") else null,
                )
            }
        }.getOrDefault(emptyList())
    }

    @Synchronized
    fun clear(ctx: Context) {
        file(ctx).delete()
    }
}
