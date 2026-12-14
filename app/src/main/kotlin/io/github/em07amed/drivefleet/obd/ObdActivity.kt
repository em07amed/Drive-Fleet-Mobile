package io.github.em07amed.drivefleet.obd

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.em07amed.drivefleet.R
import io.github.em07amed.drivefleet.ui.FleetTheme
import io.github.em07amed.drivefleet.ui.Dash
import kotlinx.coroutines.delay
import java.util.Locale

/**
 * Every reading the OBD adapter gets from the car, live. While it is open, [ObdLink] reads all
 * the PIDs the car supports, not only the strip's. The adapter is connected while the driver has
 * started OBD on the phone ([ObdService]).
 */
class ObdActivity : ComponentActivity() {
    override fun attachBaseContext(newBase: android.content.Context) = super.attachBaseContext(io.github.em07amed.drivefleet.Lang.wrap(newBase))

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            FleetTheme {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    androidx.compose.foundation.layout.Column(Modifier.fillMaxSize()) {
                        androidx.compose.foundation.layout.Box(Modifier.weight(1f)) { Readings() }
                        io.github.em07amed.drivefleet.ui.DriveNav(io.github.em07amed.drivefleet.ui.NavTab.OBD)
                    }
                }
            }
        }
    }

    override fun onResume() { super.onResume(); ObdLink.detailed = true }
    override fun onPause() { ObdLink.detailed = false; super.onPause() }
}

/** One line the live chart can draw: how to get its value from a reading, and how to show it. */
/** [span]: the least height the chart shows, so small wobbles stay small instead of filling it. */
private enum class Series(val label: Int, val unit: String, val digits: Int, val span: Double, val pick: (ObdReading) -> Double?) {
    COOLANT(R.string.obd_l_coolant, "°", 0, 40.0, { it.coolantC }),
    RPM(R.string.obd_l_rpm, "", 0, 2000.0, { it.rpm }),
    SPEED(R.string.obd_l_speed, " km/h", 0, 60.0, { it.values[Elm327.SPEED] }),
    FLOW(R.string.obd_l_flow, " L/h", 2, 4.0, { it.lph }),
    BATTERY(R.string.obd_l_battery, " V", 1, 3.0, { it.volts }),
    LOAD(R.string.obd_l_load, "%", 0, 60.0, { it.values[Elm327.LOAD] }),
    THROTTLE(R.string.obd_l_throttle, "%", 0, 60.0, { it.values[Elm327.THROTTLE] }),
    INTAKE(R.string.obd_l_intake, "°", 0, 30.0, { it.values[Elm327.IAT] }),
}

/**
 * The trend, not every jitter: the readings averaged into [buckets] equal slices of time, then
 * each slice softened with its neighbours. Ten minutes become about 20 gentle points.
 */
private fun smooth(points: List<Pair<Long, Double>>, buckets: Int = 20): List<Pair<Long, Double>> {
    if (points.size < 3) return points
    val t0 = points.first().first
    val span = (points.last().first - t0).coerceAtLeast(1L)
    val avg = points.groupBy { ((it.first - t0) * buckets / (span + 1)).toInt() }.toSortedMap()
        .map { (_, ps) -> ps.sumOf { it.first } / ps.size to ps.sumOf { it.second } / ps.size }
    return avg.indices.map { i ->
        val from = maxOf(0, i - 1); val to = minOf(avg.lastIndex, i + 1)
        avg[i].first to (from..to).sumOf { avg[it].second } / (to - from + 1)
    }
}

/** The chosen reading over the last ten minutes: a line with its latest, lowest and highest value. */
@Composable
private fun LiveChart(history: List<ObdReading>, latest: ObdReading) {
    val available = Series.values().filter { s -> s.pick(latest) != null || history.any { s.pick(it) != null } }
    if (available.isEmpty()) return
    var chosen by remember { mutableStateOf(Series.COOLANT) }
    val series = if (chosen in available) chosen else available.first()
    val points = history.mapNotNull { r -> series.pick(r)?.let { r.at to it } }
    Column(
        Modifier
            .clip(RoundedCornerShape(16.dp))
            .background(Dash.Tile)
            .border(1.dp, Dash.TileBorder, RoundedCornerShape(16.dp))
            .padding(14.dp),
    ) {
        // Plain text tabs: the chosen one green and bold, the rest muted.
        androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
            items(available.size) { i ->
                val s = available[i]
                val on = s == series
                Text(
                    stringResource(s.label),
                    color = if (on) Dash.Teal else Dash.Muted,
                    fontSize = 13.sp,
                    fontWeight = if (on) FontWeight.Bold else FontWeight.Normal,
                    modifier = Modifier.clickable { chosen = s }.padding(vertical = 4.dp),
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        val now = points.lastOrNull()?.second
        val lo = points.minOfOrNull { it.second }
        val hi = points.maxOfOrNull { it.second }
        androidx.compose.foundation.layout.Row(verticalAlignment = androidx.compose.ui.Alignment.Bottom) {
            Text(now?.let { f(it, series.digits) + series.unit } ?: "—", color = Dash.Teal, fontSize = 28.sp, fontWeight = FontWeight.ExtraBold)
            Spacer(Modifier.weight(1f))
            if (lo != null && hi != null) Text(
                stringResource(R.string.obd_chart_range, f(lo, series.digits), f(hi, series.digits)),
                color = Dash.Muted, fontSize = 12.sp,
            )
        }
        Spacer(Modifier.height(8.dp))
        // A calm line: smoothed, a sensible height per reading, one soft curve and no grid.
        val calm = smooth(points)
        androidx.compose.foundation.Canvas(Modifier.fillMaxWidth().height(140.dp)) {
            drawLine(Dash.TileBorder, androidx.compose.ui.geometry.Offset(0f, size.height), androidx.compose.ui.geometry.Offset(size.width, size.height), 1f)
            if (calm.size < 2) return@Canvas
            val t0 = calm.first().first
            val tspan = (calm.last().first - t0).coerceAtLeast(1L).toFloat()
            val cLo = calm.minOf { it.second }; val cHi = calm.maxOf { it.second }
            val range = maxOf(cHi - cLo, series.span)
            val min = (cLo + cHi) / 2 - range / 2
            fun at(p: Pair<Long, Double>) = androidx.compose.ui.geometry.Offset(
                (p.first - t0) / tspan * size.width,
                size.height - ((p.second - min) / range).toFloat() * size.height * 0.8f - size.height * 0.1f,
            )
            val pts = calm.map { at(it) }
            val line = androidx.compose.ui.graphics.Path().apply {
                moveTo(pts[0].x, pts[0].y)
                for (i in 1 until pts.size) {
                    val p = pts[i - 1]; val q = pts[i]; val mx = (p.x + q.x) / 2
                    cubicTo(mx, p.y, mx, q.y, q.x, q.y)
                }
            }
            val fill = androidx.compose.ui.graphics.Path().apply {
                addPath(line); lineTo(pts.last().x, size.height); lineTo(pts[0].x, size.height); close()
            }
            drawPath(fill, androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Dash.Teal.copy(alpha = 0.18f), Color.Transparent)))
            drawPath(
                line, Dash.Teal,
                style = androidx.compose.ui.graphics.drawscope.Stroke(
                    width = 2.dp.toPx(),
                    cap = androidx.compose.ui.graphics.StrokeCap.Round,
                    join = androidx.compose.ui.graphics.StrokeJoin.Round,
                ),
            )
            drawCircle(Dash.Teal.copy(alpha = 0.25f), 7.dp.toPx(), pts.last())
            drawCircle(Dash.Teal, 3.5f.dp.toPx(), pts.last())
        }
        val minutes = points.takeIf { it.size >= 2 }?.let { ((it.last().first - it.first().first) / 60_000).toInt() } ?: 0
        Text(stringResource(R.string.obd_chart_window, maxOf(minutes, 1)), color = Dash.Muted, fontSize = 11.sp)
    }
}

private data class Tile(val label: Int, val value: String, val color: Color = Dash.Text)

private fun f(v: Double, digits: Int = 0) = String.format(Locale.US, "%.${digits}f", v)

private fun tiles(r: ObdReading): List<Tile> {
    val v = r.values
    val out = ArrayList<Tile>()
    fun add(label: Int, pid: Int, fmt: (Double) -> String, warn: (Double) -> Boolean = { false }) {
        v[pid]?.let { out += Tile(label, fmt(it), if (warn(it)) Dash.Red else Dash.Text) }
    }
    r.coolantC?.let { out += Tile(R.string.obd_l_coolant, f(it) + "°", if (it >= 105) Dash.Red else if (it < 65) Dash.Amber else Dash.Teal) }
    r.volts?.let { out += Tile(R.string.obd_l_battery, f(it, 1) + " V", if (it < 12.0) Dash.Red else Dash.Text) }
    r.rpm?.let { out += Tile(R.string.obd_l_rpm, f(it)) }
    add(R.string.obd_l_speed, Elm327.SPEED, { f(it) + " km/h" })
    r.lph?.let { lph ->
        val kmh = v[Elm327.SPEED]
        out += if (kmh != null && kmh > 5) Tile(R.string.obd_l_consumption, f(lph * 100 / kmh, 1) + " L/100")
        else Tile(R.string.obd_l_flow, f(lph, 2) + " L/h")
    }
    r.fuelPct?.let { out += Tile(R.string.obd_l_fuel, f(it) + "%", if (it <= 15) Dash.Red else Dash.Text) }
    add(R.string.obd_l_load, Elm327.LOAD, { f(it) + "%" })
    add(R.string.obd_l_throttle, Elm327.THROTTLE, { f(it) + "%" })
    add(R.string.obd_l_intake, Elm327.IAT, { f(it) + "°" })
    add(R.string.obd_l_oil, Elm327.OIL_TEMP, { f(it) + "°" }, { it >= 130 })
    add(R.string.obd_l_ambient, Elm327.AMBIENT, { f(it) + "°" })
    add(R.string.obd_l_map, Elm327.MAP, { f(it) + " kPa" })
    add(R.string.obd_l_baro, Elm327.BARO, { f(it) + " kPa" })
    add(R.string.obd_l_maf, Elm327.MAF, { f(it, 1) + " g/s" })
    add(R.string.obd_l_timing, Elm327.TIMING, { f(it, 1) + "°" })
    add(R.string.obd_l_stft, Elm327.STFT1, { (if (it > 0) "+" else "") + f(it, 1) + "%" }, { kotlin.math.abs(it) > 20 })
    add(R.string.obd_l_ltft, Elm327.LTFT1, { (if (it > 0) "+" else "") + f(it, 1) + "%" }, { kotlin.math.abs(it) > 20 })
    add(R.string.obd_l_ecu_volts, Elm327.ECU_VOLTS, { f(it, 1) + " V" })
    add(R.string.obd_l_runtime, Elm327.RUNTIME, { val s = it.toInt(); String.format(Locale.US, "%d:%02d", s / 60, s % 60) })
    add(R.string.obd_l_dist_cleared, Elm327.DIST_CLEARED, { f(it) + " km" })
    add(R.string.obd_l_odometer, Elm327.ODOMETER, { String.format(java.util.Locale.US, "%,d km", it.toLong()) })
    add(R.string.obd_l_dist_mil, Elm327.DIST_MIL, { f(it) + " km" }, { it > 0 })
    out += Tile(R.string.obd_l_mil, if (r.mil) "⚠ ON" else "OFF", if (r.mil) Dash.Red else Dash.Teal)
    out += Tile(R.string.obd_l_codes, if (r.codes.isEmpty()) "0" else r.codes.joinToString(" "), if (r.codes.isEmpty()) Dash.Teal else Dash.Red)
    return out
}

@Composable
private fun Readings() {
    var reading by remember { mutableStateOf(ObdLink.latest) }
    var problem by remember { mutableStateOf(ObdLink.problem) }
    var history by remember { mutableStateOf(ObdLink.history()) }
    LaunchedEffect(Unit) {
        while (true) {
            reading = ObdLink.latest
            history = ObdLink.history()
            problem = ObdLink.problem
            delay(500)
        }
    }
    LazyVerticalGrid(
        columns = GridCells.Fixed(2),
        modifier = Modifier.fillMaxSize().statusBarsPadding(),
        contentPadding = PaddingValues(16.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item(span = { GridItemSpan(2) }) {
            Column {
                Text(stringResource(R.string.obd_live_title), style = MaterialTheme.typography.headlineSmall)
                Spacer(Modifier.height(4.dp))
                val status = when {
                    reading.connected -> stringResource(R.string.obd_live_connected, reading.supported.size)
                    problem != null -> stringResource(problem!!)
                    else -> stringResource(R.string.obd_live_off)
                }
                Text(status, color = if (reading.connected) Dash.Teal else Dash.Muted, style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(10.dp))
                val ctx = androidx.compose.ui.platform.LocalContext.current
                var phoneOn by remember { mutableStateOf(ObdService.running) }
                LaunchedEffect(Unit) { while (true) { phoneOn = ObdService.running; delay(700) } }
                if (phoneOn) {
                    androidx.compose.material3.OutlinedButton(onClick = { ObdService.stop(ctx); io.github.em07amed.drivefleet.Prefs.setObdEnabled(ctx, false); phoneOn = false }) {
                        Text(stringResource(R.string.obd_phone_stop))
                    }
                } else {
                    androidx.compose.material3.Button(onClick = {
                        if (io.github.em07amed.drivefleet.Prefs.obdDevice(ctx).isNullOrBlank()) {
                            android.widget.Toast.makeText(ctx, R.string.obd_problem_no_device, android.widget.Toast.LENGTH_LONG).show()
                        } else {
                            io.github.em07amed.drivefleet.Prefs.setObdEnabled(ctx, true); ObdService.start(ctx); phoneOn = true
                        }
                    }) { Text(stringResource(R.string.obd_phone_start)) }
                }
            }
        }
        if (reading.connected || history.isNotEmpty()) item(span = { GridItemSpan(2) }) { LiveChart(history, reading) }
        if (reading.connected) items(tiles(reading)) { t ->
            Column(
                Modifier
                    .clip(RoundedCornerShape(16.dp))
                    .background(Dash.Tile)
                    .border(1.dp, Dash.TileBorder, RoundedCornerShape(16.dp))
                    .padding(horizontal = 14.dp, vertical = 12.dp),
            ) {
                Text(stringResource(t.label), color = Dash.Muted, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(4.dp))
                Text(t.value, color = t.color, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, maxLines = 2)
            }
        }
    }
}
