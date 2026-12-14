package io.github.em07amed.drivefleet.service

import android.app.DatePickerDialog
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import io.github.em07amed.drivefleet.R
import io.github.em07amed.drivefleet.Prefs
import io.github.em07amed.drivefleet.ui.FleetTheme
import io.github.em07amed.drivefleet.ui.Dash
import java.time.LocalDate
import kotlin.math.roundToInt

/**
 * The maintenance log: the oil change (last, next, km left, all editable), planned work, and
 * done work with what it cost. A done oil change moves the oil reminder on by itself.
 */
class MaintenanceActivity : ComponentActivity() {
    override fun attachBaseContext(newBase: android.content.Context) = super.attachBaseContext(io.github.em07amed.drivefleet.Lang.wrap(newBase))

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            FleetTheme {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    androidx.compose.foundation.layout.Column(Modifier.fillMaxSize()) {
                        androidx.compose.foundation.layout.Box(Modifier.weight(1f)) { Screen() }
                        io.github.em07amed.drivefleet.ui.DriveNav(io.github.em07amed.drivefleet.ui.NavTab.SERVICE)
                    }
                }
            }
        }
    }
}

private val KIND_ICONS = mapOf(
    ServiceKind.OIL to R.drawable.part_oil,
    ServiceKind.AIR_FILTER to R.drawable.part_air,
    ServiceKind.AC_FILTER to R.drawable.part_ac,
    ServiceKind.BRAKES to R.drawable.part_brakes,
    ServiceKind.PLUGS to R.drawable.part_plugs,
    ServiceKind.TIRES to R.drawable.part_tires,
    ServiceKind.BATTERY to R.drawable.part_battery,
    ServiceKind.COOLANT to R.drawable.part_coolant,
    ServiceKind.GEARBOX_OIL to R.drawable.part_gearbox,
    ServiceKind.BELT to R.drawable.part_belt,
    ServiceKind.FUEL_FILTER to R.drawable.part_fuel_filter,
    ServiceKind.BRAKE_FLUID to R.drawable.part_brake_fluid,
    ServiceKind.SHOCKS to R.drawable.part_shocks,
    ServiceKind.ALIGNMENT to R.drawable.part_alignment,
    ServiceKind.WIPERS to R.drawable.part_wipers,
    ServiceKind.CLUTCH to R.drawable.part_clutch,
    ServiceKind.BULBS to R.drawable.part_bulbs,
    ServiceKind.SUSPENSION to R.drawable.part_suspension,
    ServiceKind.SERVICE to R.drawable.part_service,
    ServiceKind.OTHER to R.drawable.part_other,
)

/** The part's picture on its light tile. */
@Composable
private fun PartIcon(kind: ServiceKind, tile: androidx.compose.ui.unit.Dp, img: androidx.compose.ui.unit.Dp) {
    androidx.compose.foundation.layout.Box(
        Modifier.size(tile).clip(RoundedCornerShape(12.dp)).background(Dash.PartTile),
        contentAlignment = Alignment.Center,
    ) {
        androidx.compose.foundation.Image(androidx.compose.ui.res.painterResource(KIND_ICONS.getValue(kind)), contentDescription = null, modifier = Modifier.size(img))
    }
}

private val KIND_NAMES = mapOf(
    ServiceKind.OIL to R.string.svc_k_oil,
    ServiceKind.AIR_FILTER to R.string.svc_k_air,
    ServiceKind.AC_FILTER to R.string.svc_k_ac,
    ServiceKind.BRAKES to R.string.svc_k_brakes,
    ServiceKind.PLUGS to R.string.svc_k_plugs,
    ServiceKind.TIRES to R.string.svc_k_tires,
    ServiceKind.BATTERY to R.string.svc_k_battery,
    ServiceKind.COOLANT to R.string.svc_k_coolant,
    ServiceKind.GEARBOX_OIL to R.string.svc_k_gearbox,
    ServiceKind.BELT to R.string.svc_k_belt,
    ServiceKind.FUEL_FILTER to R.string.svc_k_fuel_filter,
    ServiceKind.BRAKE_FLUID to R.string.svc_k_brake_fluid,
    ServiceKind.SHOCKS to R.string.svc_k_shocks,
    ServiceKind.ALIGNMENT to R.string.svc_k_alignment,
    ServiceKind.WIPERS to R.string.svc_k_wipers,
    ServiceKind.CLUTCH to R.string.svc_k_clutch,
    ServiceKind.BULBS to R.string.svc_k_bulbs,
    ServiceKind.SUSPENSION to R.string.svc_k_suspension,
    ServiceKind.SERVICE to R.string.svc_k_service,
    ServiceKind.OTHER to R.string.svc_k_other,
)

private fun km(v: Number) = String.format(java.util.Locale.US, "%,d", v.toLong())
private fun money(v: Double) = String.format(java.util.Locale.US, "%,d", v.roundToInt())

@Composable
private fun Box(content: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Dash.Tile)
            .border(1.dp, Dash.TileBorder, RoundedCornerShape(16.dp)).padding(14.dp),
    ) { content() }
}

@Composable
private fun Screen() {
    val ctx = LocalContext.current
    var version by remember { mutableStateOf(0) }
    val all = remember(version) { ServiceLog.load(ctx) }
    val odo = remember(version) { OilChange.odometerKm(ctx) }
    val today = LocalDate.now()
    var editing by remember { mutableStateOf<ServiceRecord?>(null) }
    var askNumber by remember { mutableStateOf<Int?>(null) } // which number to type: 0 odometer, 1 last oil, 2 next oil

    editing?.let { r ->
        RecordForm(r, odo, onDismiss = { editing = null }, onSave = { ServiceLog.put(ctx, it); editing = null; version++ },
            onDelete = { ServiceLog.remove(ctx, r.id); editing = null; version++ })
    }
    askNumber?.let { which ->
        val start = when (which) {
            0 -> odo
            1 -> Prefs.serviceLastOilKm(ctx)
            else -> OilChange.nextKm(ctx)
        }
        NumberDialog(
            title = stringResource(listOf(R.string.svc_odometer, R.string.svc_last_oil, R.string.svc_next_oil)[which]),
            start = start,
            onDismiss = { askNumber = null },
            onSave = { v ->
                when (which) {
                    0 -> { Prefs.setServiceOdometer(ctx, v); OilChange.odometerSet(ctx) }
                    1 -> { Prefs.setServiceLastOilKm(ctx, v); Prefs.setServiceNextOilKm(ctx, null) }
                    else -> Prefs.setServiceNextOilKm(ctx, v)
                }
                askNumber = null
                version++
            },
        )
    }

    val history = Maintenance.history(all)
    val upcoming = Maintenance.upcoming(all, odo, today)
    LazyColumn(
        Modifier.fillMaxSize().statusBarsPadding(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item { Text(stringResource(R.string.svc_title), style = MaterialTheme.typography.headlineSmall) }
        item {
            Box {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    PartIcon(ServiceKind.OIL, 36.dp, 30.dp)
                    Spacer(Modifier.size(8.dp))
                    Text(stringResource(R.string.svc_oil_card), color = Dash.Muted, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                }
                Spacer(Modifier.height(6.dp))
                val left = OilChange.remaining(ctx)
                Text(
                    left?.let { if (it < 0) stringResource(R.string.card_oil_over, (-it).roundToInt()) else stringResource(R.string.svc_left, km(it.roundToInt())) } ?: "—",
                    color = when { left == null -> Dash.Text; left < 0 -> Dash.Red; left < 500 -> Dash.Amber; else -> Dash.Teal },
                    fontSize = 26.sp, fontWeight = FontWeight.ExtraBold,
                )
                // How much of this oil's distance is used.
                val last = Prefs.serviceLastOilKm(ctx)
                val next = OilChange.nextKm(ctx)
                if (odo != null && last != null && next != null && next > last) {
                    val used = ((odo - last) / (next - last)).toFloat().coerceIn(0f, 1f)
                    val barColor = when { left == null -> Dash.Teal; left < 0 -> Dash.Red; left < 500 -> Dash.Amber; else -> Dash.Teal }
                    androidx.compose.foundation.layout.Box(Modifier.fillMaxWidth().padding(top = 8.dp).height(8.dp).clip(RoundedCornerShape(4.dp)).background(Color(0xFF1A231D))) {
                        androidx.compose.foundation.layout.Box(Modifier.fillMaxWidth(used).height(8.dp).clip(RoundedCornerShape(4.dp)).background(barColor))
                    }
                }
                Spacer(Modifier.height(8.dp))
                val lastOil = Maintenance.lastOil(all)
                NumberRow(stringResource(R.string.svc_odometer), odo?.let { km(it.roundToInt()) + if (OilChange.obdAt(ctx) > 0) "  · OBD" else "" }) { askNumber = 0 }
                NumberRow(
                    stringResource(R.string.svc_last_oil),
                    Prefs.serviceLastOilKm(ctx)?.let { km(it) + (lastOil?.date?.let { d -> " • $d" } ?: "") },
                ) { askNumber = 1 }
                NumberRow(stringResource(R.string.svc_next_oil), OilChange.nextKm(ctx)?.let { km(it) }) { askNumber = 2 }
                Text(stringResource(R.string.svc_interval_note, km(Prefs.serviceOilIntervalKm(ctx))), color = Dash.Muted, fontSize = 11.sp)
                Spacer(Modifier.height(8.dp))
                Button(onClick = { editing = ServiceRecord(System.currentTimeMillis(), ServiceKind.OIL, false, today, odo?.roundToInt()) }) {
                    Text(stringResource(R.string.svc_oil_done))
                }
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { editing = ServiceRecord(System.currentTimeMillis(), ServiceKind.SERVICE, false, today, odo?.roundToInt()) }) {
                    Text(stringResource(R.string.svc_add_done))
                }
                OutlinedButton(onClick = { editing = ServiceRecord(System.currentTimeMillis(), ServiceKind.SERVICE, true) }) {
                    Text(stringResource(R.string.svc_add_planned))
                }
            }
        }
        item { Header(stringResource(R.string.svc_upcoming), null) }
        if (upcoming.isEmpty()) item { Text(stringResource(R.string.svc_none), color = Dash.Muted) }
        items(upcoming, key = { it.id }) { r -> RecordRow(r, odo, today) { editing = r } }
        item {
            Header(
                stringResource(R.string.svc_history),
                stringResource(R.string.svc_spent, money(Maintenance.spentIn(all, today.year)), today.year, money(Maintenance.spent(all))),
            )
        }
        if (history.isEmpty()) item { Text(stringResource(R.string.svc_none), color = Dash.Muted) }
        items(history, key = { it.id }) { r -> RecordRow(r, odo, today) { editing = r } }
    }
}

@Composable
private fun Header(title: String, sub: String?) {
    Column(Modifier.padding(top = 10.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        sub?.let { Text(it, color = Dash.Muted, fontSize = 12.sp) }
    }
}

@Composable
private fun NumberRow(label: String, value: String?, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), color = Dash.Text, fontSize = 14.sp)
        Text((value ?: stringResource(R.string.svc_tap_to_set)) + "  ✎", color = if (value == null) Dash.Amber else Dash.Text, fontWeight = FontWeight.Bold, fontSize = 14.sp)
    }
}

@Composable
private fun RecordRow(r: ServiceRecord, odo: Double?, today: LocalDate, onClick: () -> Unit) {
    val dueSoon = r.planned && Maintenance.due(listOf(r), odo, today).isNotEmpty()
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Dash.Tile)
            .border(1.dp, if (dueSoon) Dash.Amber else Dash.TileBorder, RoundedCornerShape(14.dp))
            .clickable(onClick = onClick).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PartIcon(r.kind, 48.dp, 40.dp)
        Spacer(Modifier.size(10.dp))
        Column(Modifier.weight(1f)) {
            Text(recordTitle(r) + if (r.notes.isNotBlank()) " • ${r.notes}" else "", fontWeight = FontWeight.Bold, maxLines = 2)
            val parts = listOfNotNull(
                r.date?.toString(),
                r.km?.let { km(it) + " " + stringResource(R.string.card_km) },
                if (r.planned && r.km != null && odo != null) stringResource(R.string.svc_left, km((r.km - odo).roundToInt())) else null,
            )
            Text(parts.joinToString(" • "), color = Dash.Muted, fontSize = 12.sp)
        }
        if (r.cost > 0) Text(
            money(r.cost) + " " + stringResource(R.string.trip_d_egp),
            color = if (r.planned) Dash.Muted else Dash.Teal, fontWeight = FontWeight.Bold,
        )
    }
}

/** "Oil and filter + Air filter + <the driver's own part>". */
@Composable
private fun recordTitle(r: ServiceRecord): String =
    r.kinds.map { k -> if (k == ServiceKind.OTHER && r.name.isNotBlank()) r.name else stringResource(KIND_NAMES.getValue(k)) }.joinToString(" + ")

@Composable
private fun NumberDialog(title: String, start: Double?, onDismiss: () -> Unit, onSave: (Double) -> Unit) {
    var text by remember { mutableStateOf(start?.roundToInt()?.toString() ?: "") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(text, { text = it.filter(Char::isDigit) }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), suffix = { Text(stringResource(R.string.card_km)) })
        },
        confirmButton = { TextButton(onClick = { text.toDoubleOrNull()?.let(onSave) }) { Text(stringResource(R.string.license_save)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(android.R.string.cancel)) } },
    )
}

/** Add or change one record. Planned work: due date and/or due km and an estimated cost. */
@Composable
private fun RecordForm(r: ServiceRecord, odo: Double?, onDismiss: () -> Unit, onSave: (ServiceRecord) -> Unit, onDelete: () -> Unit) {
    val ctx = LocalContext.current
    // Several parts can go in one visit; tapping a part adds or removes it.
    var chosen by remember { mutableStateOf(r.kinds.filter { it != ServiceKind.OTHER || r.name.isBlank() }.toSet()) }
    var other by remember { mutableStateOf(r.name) }
    var planned by remember { mutableStateOf(r.planned) }
    var date by remember { mutableStateOf(r.date) }
    var kmText by remember { mutableStateOf(r.km?.toString() ?: "") }
    var cost by remember { mutableStateOf(if (r.cost > 0) r.cost.roundToInt().toString() else "") }
    var notes by remember { mutableStateOf(r.notes) }
    val isNew = remember { ServiceLog.load(ctx).none { it.id == r.id } }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (planned) R.string.svc_add_planned else R.string.svc_add_done)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                // The parts, four to a row, each with its picture.
                ServiceKind.values().toList().chunked(4).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        row.forEach { k ->
                            val on = k in chosen
                            Column(
                                Modifier.weight(1f).clip(RoundedCornerShape(12.dp))
                                    .border(1.dp, if (on) Dash.Teal else Color(0xFF23302A), RoundedCornerShape(12.dp))
                                    .background(if (on) Color(0xFF0A1F12) else Color.Transparent)
                                    .clickable { chosen = if (k in chosen) chosen - k else chosen + k }.padding(vertical = 6.dp, horizontal = 2.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                PartIcon(k, 38.dp, 32.dp)
                                Text(stringResource(KIND_NAMES.getValue(k)), fontSize = 10.sp, maxLines = 1, color = if (on) Dash.Teal else Dash.Muted)
                            }
                        }
                    }
                }
                // A part that isn't in the list: typed by the driver.
                OutlinedTextField(other, { other = it }, singleLine = true, label = { Text(stringResource(R.string.svc_other_part)) })
                OutlinedButton(onClick = {
                    val d = date ?: LocalDate.now()
                    DatePickerDialog(ctx, { _, y, m, day -> date = LocalDate.of(y, m + 1, day) }, d.year, d.monthValue - 1, d.dayOfMonth).show()
                }, modifier = Modifier.fillMaxWidth()) {
                    Text((if (planned) stringResource(R.string.svc_due_date) else stringResource(R.string.svc_date)) + ": " + (date?.toString() ?: "—"))
                }
                OutlinedTextField(kmText, { kmText = it.filter(Char::isDigit) }, singleLine = true,
                    label = { Text(stringResource(if (planned) R.string.svc_due_km else R.string.svc_km)) },
                    supportingText = { odo?.let { Text(stringResource(R.string.svc_now_at, km(it.roundToInt()))) } },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                OutlinedTextField(cost, { cost = it.filter(Char::isDigit) }, singleLine = true,
                    label = { Text(stringResource(if (planned) R.string.svc_cost_estimate else R.string.svc_cost)) },
                    suffix = { Text(stringResource(R.string.trip_d_egp)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                OutlinedTextField(notes, { notes = it }, label = { Text(stringResource(R.string.svc_notes)) })
                if (!isNew && planned) TextButton(onClick = {
                    // Planned work done today: becomes history, at today's date and odometer.
                    planned = false
                    date = LocalDate.now()
                    odo?.let { kmText = it.roundToInt().toString() }
                }) { Text("✓ " + stringResource(R.string.svc_mark_done), color = Dash.Teal) }
            }
        },
        confirmButton = {
            val kinds = (chosen + if (other.isNotBlank()) setOf(ServiceKind.OTHER) else emptySet()).sortedBy { it.ordinal }
            TextButton(enabled = kinds.isNotEmpty(), onClick = {
                onSave(r.copy(kind = kinds.first(), extra = kinds.drop(1), name = other.trim(), planned = planned, date = date, km = kmText.toIntOrNull(), cost = cost.toDoubleOrNull() ?: 0.0, notes = notes.trim()))
            }) { Text(stringResource(R.string.license_save)) }
        },
        dismissButton = {
            Row {
                if (!isNew) TextButton(onClick = onDelete) { Text(stringResource(R.string.svc_delete), color = Color(0xFFEF4444)) }
                TextButton(onClick = onDismiss) { Text(stringResource(android.R.string.cancel)) }
            }
        },
    )
}
