package io.github.em07amed.drivefleet.ui

import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.em07amed.drivefleet.Prefs
import io.github.em07amed.drivefleet.R
import io.github.em07amed.drivefleet.crash.CrashMonitor
import io.github.em07amed.drivefleet.obd.CarHealth
import io.github.em07amed.drivefleet.obd.CarHealthLog
import io.github.em07amed.drivefleet.obd.ObdActivity
import io.github.em07amed.drivefleet.obd.ObdLink
import io.github.em07amed.drivefleet.service.MaintenanceActivity
import io.github.em07amed.drivefleet.service.OilChange
import io.github.em07amed.drivefleet.trips.TripLog
import io.github.em07amed.drivefleet.trips.TripsActivity
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

private fun Modifier.card(border: Color = Dash.TileBorder, fill: Color = Dash.Tile) =
    fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(fill).border(1.dp, border, RoundedCornerShape(16.dp))

private fun one(v: Double) = String.format(Locale.US, "%.1f", v)

/** What the adapter reads right now, or why it doesn't. [tick] changes every second so the card re-reads. */
@Composable
fun StatusCard(tick: Int) {
    val ctx = LocalContext.current
    val r = remember(tick) { ObdLink.latest }
    Column(
        Modifier.card(if (r.connected) Dash.Teal else Dash.TileBorder).clickable { ctx.startActivity(Intent(ctx, ObdActivity::class.java)) }
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            if (r.connected) "● " + stringResource(R.string.home_status_on) else stringResource(ObdLink.problem ?: R.string.obd_live_off),
            color = if (r.connected) Dash.Teal else Dash.Muted, fontWeight = FontWeight.Bold, fontSize = 14.sp,
        )
        if (r.connected) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Stat(R.string.obd_l_coolant, r.coolantC?.let { "${it.roundToInt()}°" })
            Stat(R.string.obd_l_battery, r.volts?.let { one(it) + " V" })
            Stat(R.string.obd_l_rpm, r.rpm?.let { it.roundToInt().toString() })
            Stat(R.string.obd_l_flow, r.lph?.let { one(it) + " L/h" })
        }
    }
}

@Composable
private fun Stat(label: Int, value: String?) {
    Column {
        Text(stringResource(label), color = Dash.Muted, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        Text(value ?: "–", color = Dash.Text, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
    }
}

private val HEALTH_TITLES = mapOf(
    CarHealth.Kind.COOLANT_HOT to R.string.health_coolant_hot,
    CarHealth.Kind.OIL_HOT to R.string.health_oil_hot,
    CarHealth.Kind.BATTERY_LOW to R.string.health_battery_low,
    CarHealth.Kind.NOT_CHARGING to R.string.health_not_charging,
    CarHealth.Kind.OVERCHARGING to R.string.health_overcharging,
    CarHealth.Kind.CHECK_ENGINE to R.string.health_check_engine,
    CarHealth.Kind.FUEL_LOW to R.string.health_fuel_low,
    CarHealth.Kind.FUEL_MIXTURE to R.string.health_mixture,
)

private val HEALTH_ADVICE = mapOf(
    CarHealth.Kind.COOLANT_HOT to R.string.health_coolant_hot_tip,
    CarHealth.Kind.OIL_HOT to R.string.health_oil_hot_tip,
    CarHealth.Kind.BATTERY_LOW to R.string.health_battery_low_tip,
    CarHealth.Kind.NOT_CHARGING to R.string.health_not_charging_tip,
    CarHealth.Kind.OVERCHARGING to R.string.health_overcharging_tip,
    CarHealth.Kind.CHECK_ENGINE to R.string.health_check_engine_tip,
    CarHealth.Kind.FUEL_LOW to R.string.health_fuel_low_tip,
    CarHealth.Kind.FUEL_MIXTURE to R.string.health_mixture_tip,
)

/** Green when the OBD found nothing wrong, red with what it found otherwise; tap for what it means. */
@Composable
fun HealthCard(tick: Int) {
    val ctx = LocalContext.current
    var bump by remember { mutableStateOf(0) }
    val issues = remember(tick, bump) { CarHealthLog.load(ctx) }
    var open by remember { mutableStateOf(false) }
    val clock = remember { SimpleDateFormat("EEE h:mm a", Locale.getDefault()) }
    if (issues.isEmpty()) {
        val checked = remember(tick) { CarHealthLog.lastCheck(ctx) }
        Row(
            Modifier.card(Dash.Teal.copy(alpha = 0.6f), Color(0xFF0A1F12)).clickable { ctx.startActivity(Intent(ctx, ObdActivity::class.java)) }
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text("✓ " + stringResource(R.string.health_title), color = Dash.Teal, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                Text(
                    stringResource(if (checked > 0) R.string.health_all_ok else R.string.health_never),
                    color = Dash.Text, fontWeight = FontWeight.Bold, fontSize = 15.sp,
                )
            }
            if (checked > 0) Text(clock.format(Date(checked)), color = Dash.Muted, fontSize = 12.sp)
        }
        return
    }
    Column(
        Modifier.card(Dash.Red, Color(0xFF2A0E0E)).clickable { open = true }.padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text("⚠ " + stringResource(R.string.health_title), color = Dash.Red, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        for (e in issues.take(3)) Row {
            Text(stringResource(HEALTH_TITLES.getValue(e.kind)), Modifier.weight(1f), color = Dash.Text, fontWeight = FontWeight.Bold, fontSize = 15.sp)
            Text(e.value, color = Dash.Red, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
        }
        if (issues.size > 3) Text(stringResource(R.string.health_more, issues.size - 3), color = Dash.Muted, fontSize = 12.sp)
        Text(stringResource(R.string.health_seen_at, clock.format(Date(issues.first().last))), color = Dash.Muted, fontSize = 12.sp)
    }
    if (open) AlertDialog(
        onDismissRequest = { open = false },
        title = { Text("⚠ " + stringResource(R.string.health_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                for (e in issues) Column {
                    Row {
                        Text(stringResource(HEALTH_TITLES.getValue(e.kind)), Modifier.weight(1f), fontWeight = FontWeight.Bold)
                        Text(e.value, color = Dash.Red, fontWeight = FontWeight.Bold)
                    }
                    Text(stringResource(HEALTH_ADVICE.getValue(e.kind)), fontSize = 13.sp)
                    Text(stringResource(R.string.health_seen_at, clock.format(Date(e.last))), color = Dash.Muted, fontSize = 11.sp)
                }
            }
        },
        confirmButton = { TextButton(onClick = { CarHealthLog.clear(ctx); open = false; bump++ }) { Text(stringResource(R.string.health_seen)) } },
        dismissButton = {
            TextButton(onClick = { open = false; ctx.startActivity(Intent(ctx, ObdActivity::class.java)) }) { Text(stringResource(R.string.obd_live_title)) }
        },
    )
}

/** Today's drives and the last one; tap for the whole history. */
@Composable
fun TripsCard(tick: Int, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val trips = remember(tick) { TripLog.load(ctx) }
    val startOfDay = remember(tick) {
        Calendar.getInstance().apply { set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0) }.timeInMillis
    }
    val today = trips.filter { it.start >= startOfDay }
    val last = trips.lastOrNull()
    Column(
        modifier.card().clickable { ctx.startActivity(Intent(ctx, TripsActivity::class.java)) }.padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(stringResource(R.string.home_trips_title), color = Dash.Teal, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        Text(
            if (today.isEmpty()) stringResource(R.string.home_today_none)
            else stringResource(R.string.home_today, one(today.sumOf { it.meters } / 1000), today.size),
            color = Dash.Text, fontWeight = FontWeight.Bold, fontSize = 14.sp,
        )
        if (last != null) Text(
            stringResource(R.string.home_last, one(last.meters / 1000), ((last.end - last.start) / 60_000).toString()),
            color = Dash.Muted, fontSize = 13.sp,
        )
    }
}

/** Kilometres to the next oil change; tap for the whole maintenance log. */
@Composable
fun ServiceCard(tick: Int, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val left = remember(tick) { OilChange.remaining(ctx) }
    val over = left != null && left < 0
    Column(
        modifier.card(if (over) Dash.Amber else Dash.TileBorder).clickable { ctx.startActivity(Intent(ctx, MaintenanceActivity::class.java)) }
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(stringResource(R.string.home_oil_title), color = if (over) Dash.Amber else Dash.Teal, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        Text(
            when {
                left == null -> stringResource(R.string.home_oil_unset)
                over -> stringResource(R.string.home_oil_over, String.format(Locale.US, "%,d", (-left).roundToInt()))
                else -> stringResource(R.string.home_oil_left, String.format(Locale.US, "%,d", left.roundToInt()))
            },
            color = Dash.Text, fontWeight = FontWeight.Bold, fontSize = 14.sp,
        )
    }
}

/** Crash detection: the switch, the number to message, and a drill of the whole flow. */
@Composable
fun CrashCard() {
    val ctx = LocalContext.current
    var on by remember { mutableStateOf(Prefs.crashDetect(ctx)) }
    var number by remember { mutableStateOf(Prefs.crashContact(ctx).orEmpty()) }
    Column(Modifier.card().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.home_crash_title), Modifier.weight(1f), color = Dash.Text, fontWeight = FontWeight.Bold, fontSize = 16.sp)
            Switch(checked = on, onCheckedChange = { on = it; Prefs.setCrashDetect(ctx, it); CrashMonitor.start(ctx) })
        }
        Text(stringResource(R.string.home_crash_sub), color = Dash.Muted, fontSize = 12.sp)
        OutlinedTextField(
            value = number, onValueChange = { number = it; Prefs.setCrashContact(ctx, it); CrashMonitor.start(ctx) },
            label = { Text(stringResource(R.string.home_crash_number)) }, singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone), modifier = Modifier.fillMaxWidth(),
        )
        OutlinedButton(
            onClick = {
                if (number.isBlank()) Toast.makeText(ctx, R.string.home_crash_need_number, Toast.LENGTH_LONG).show()
                else { Prefs.setCrashDetect(ctx, true); on = true; CrashMonitor.simulate(ctx); Toast.makeText(ctx, R.string.home_crash_started, Toast.LENGTH_LONG).show() }
            },
            modifier = Modifier.fillMaxWidth(),
        ) { Text(stringResource(R.string.home_crash_test)) }
    }
}
