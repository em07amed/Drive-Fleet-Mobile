package io.github.em07amed.drivefleet.ui

import android.app.Activity
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.em07amed.drivefleet.Prefs
import io.github.em07amed.drivefleet.R
import io.github.em07amed.drivefleet.licence.CarDate
import io.github.em07amed.drivefleet.licence.LicenseCameraActivity
import io.github.em07amed.drivefleet.licence.LicenseInfo
import io.github.em07amed.drivefleet.licence.LicenseScanner
import java.io.File
import java.time.LocalDate

private const val ARABIC_DIGITS = "٠١٢٣٤٥٦٧٨٩"

/** "1387" → "١٣٨٧", as the licence prints it. */
private fun arabicDigits(s: String) = buildString { for (c in s) append(if (c in '0'..'9') ARABIC_DIGITS[c - '0'] else c) }

/** The car as its licence card shows it: the plate in its box, make, model and year, colour and engine. */
@Composable
fun LicenceCard(car: LicenseInfo, onClick: (() -> Unit)?) {
    val shape = RoundedCornerShape(14.dp)
    Column(
        Modifier.fillMaxWidth().clip(shape).background(Dash.LicenceCard).border(1.dp, Color(0xFFC9D5D8), shape)
            .let { m -> onClick?.let { m.clickable(onClick = it) } ?: m },
    ) {
        // The licence's yellow wave band, as stripes.
        androidx.compose.foundation.Canvas(Modifier.fillMaxWidth().height(6.dp)) {
            val step = 12.dp.toPx()
            var x = 0f
            var odd = false
            while (x < size.width) {
                drawRect(if (odd) Color(0xFFD9E6C2) else Color(0xFFE9E28A), androidx.compose.ui.geometry.Offset(x, 0f), androidx.compose.ui.geometry.Size(step, size.height))
                x += step; odd = !odd
            }
        }
        val plate = arabicDigits(car.plate.ifBlank { "—" })
        val engine = listOfNotNull(car.color.takeIf { it.isNotBlank() }, car.cc?.let { arabicDigits(it.toString()) + " سم³" }, car.fuel.takeIf { it.isNotBlank() })
        Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                plate, color = Dash.LicenceInk, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 3.sp, maxLines = 1,
                modifier = Modifier.border(2.dp, Dash.LicenceInk, RoundedCornerShape(5.dp)).background(Color(0xFFF4F8F9), RoundedCornerShape(5.dp))
                    .padding(horizontal = 10.dp, vertical = 1.dp),
            )
            Spacer(Modifier.size(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    listOf(car.make, car.model, car.year?.let { arabicDigits(it.toString()) } ?: "").filter { it.isNotBlank() }.joinToString(" "),
                    color = Dash.LicenceInk, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                Text((engine + stringResource(R.string.licence_label)).joinToString(" • "), color = Dash.LicenceMuted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** First time, before the licence is read: a card that starts the scan. */
@Composable
fun ScanPrompt(onClick: () -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    Row(
        Modifier.fillMaxWidth().clip(shape).background(Color(0xFF0A1F12)).border(1.5.dp, Color(0xFF23573A), shape)
            .clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).background(Color(0xFF123222)), contentAlignment = Alignment.Center) {
            Text("📷", fontSize = 20.sp)
        }
        Spacer(Modifier.size(12.dp))
        Column {
            Text(stringResource(R.string.scan_prompt_title), color = Dash.Teal, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            Text(stringResource(R.string.scan_prompt_sub), color = Dash.Muted, fontSize = 12.sp)
        }
    }
}

/**
 * The car's licence on the home screen: the card (or the prompt to scan it), the scan itself (camera, reading, a form to check
 * before saving), and a line when the licence renewal is due within a week.
 */
@Composable
fun LicenceSection(tick: Int) {
    val ctx = LocalContext.current
    var version by remember { mutableStateOf(0) }
    val car = remember(version, tick) { Prefs.license(ctx) }
    var reading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var review by remember { mutableStateOf<LicenseInfo?>(null) }

    val photo = File(File(ctx.cacheDir, "scan"), "licence.jpg")
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        if (r.resultCode == Activity.RESULT_OK) {
            reading = true
            Thread {
                val result = runCatching { LicenseScanner.read(ctx, android.net.Uri.fromFile(photo)) }
                photo.delete() // the photo is not kept
                android.os.Handler(android.os.Looper.getMainLooper()).post {
                    reading = false
                    result.onSuccess { review = it }.onFailure { e ->
                        error = when ((e as? LicenseScanner.ScanError)?.reason) {
                            LicenseScanner.ScanError.Reason.NOT_A_LICENCE -> ctx.getString(R.string.license_not_found)
                            LicenseScanner.ScanError.Reason.LIMIT -> ctx.getString(R.string.license_limit)
                            else -> ctx.getString(R.string.license_network) + "\n" + (e.message ?: "")
                        }
                    }
                }
            }.start()
        }
    }
    val scan = { camera.launch(Intent(ctx, LicenseCameraActivity::class.java)) }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (car == null) ScanPrompt(scan) else LicenceCard(car, scan)
        val expires = car?.expires
        if (expires != null) {
            val left = CarDate.daysLeft(expires, LocalDate.now())
            if (left <= CarDate.WARN_DAYS) Text(
                when {
                    left > 0 -> stringResource(R.string.car_date_line_soon, stringResource(R.string.car_date_license), left.toInt())
                    left == 0L -> stringResource(R.string.car_date_line_today, stringResource(R.string.car_date_license))
                    else -> stringResource(R.string.car_date_line_past, stringResource(R.string.car_date_license), (-left).toInt())
                },
                color = Dash.Amber, fontWeight = FontWeight.Bold, fontSize = 13.sp,
            )
        }
    }

    if (reading) AlertDialog(onDismissRequest = {}, confirmButton = {}, text = { Text(stringResource(R.string.license_reading)) })
    error?.let { msg ->
        AlertDialog(
            onDismissRequest = { error = null },
            confirmButton = { TextButton(onClick = { error = null }) { Text(stringResource(android.R.string.ok)) } },
            text = { Text(msg) },
        )
    }
    review?.let { l -> ReviewDialog(l, onDismiss = { review = null }, onSave = { saved ->
        Prefs.setLicense(ctx, saved)
        saved.expires?.let { Prefs.setCarDate(ctx, CarDate.LICENSE, it) }
        saved.litres()?.let { Prefs.setDisplacement(ctx, it) }
        review = null
        version++
        android.widget.Toast.makeText(ctx, R.string.license_saved, android.widget.Toast.LENGTH_LONG).show()
    }) }
}

/** Every field the scan read, editable; Save keeps them and fills the licence date and engine size. */
@Composable
private fun ReviewDialog(l: LicenseInfo, onDismiss: () -> Unit, onSave: (LicenseInfo) -> Unit) {
    var plate by remember { mutableStateOf(l.plate) }
    var make by remember { mutableStateOf(l.make) }
    var model by remember { mutableStateOf(l.model) }
    var year by remember { mutableStateOf(l.year?.toString() ?: "") }
    var color by remember { mutableStateOf(l.color) }
    var cc by remember { mutableStateOf(l.cc?.toString() ?: "") }
    var engine by remember { mutableStateOf(l.engineNo) }
    var chassis by remember { mutableStateOf(l.chassisNo) }
    var expires by remember { mutableStateOf(l.expires?.toString() ?: "") }
    var inspection by remember { mutableStateOf(l.inspectionYear?.toString() ?: "") }
    @Composable
    fun field(label: Int, value: String, numeric: Boolean = false, set: (String) -> Unit) = OutlinedTextField(
        value = value, onValueChange = set, label = { Text(stringResource(label)) }, singleLine = true,
        keyboardOptions = if (numeric) KeyboardOptions(keyboardType = KeyboardType.Number) else KeyboardOptions.Default,
        modifier = Modifier.fillMaxWidth(),
    )
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.license_check_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                field(R.string.license_plate, plate) { plate = it }
                field(R.string.license_make, make) { make = it }
                field(R.string.license_model, model) { model = it }
                field(R.string.license_year, year, true) { year = it }
                field(R.string.license_color, color) { color = it }
                field(R.string.license_cc, cc, true) { cc = it }
                field(R.string.license_engine, engine) { engine = it }
                field(R.string.license_chassis, chassis) { chassis = it }
                field(R.string.license_expires, expires) { expires = it }
                field(R.string.license_inspection, inspection, true) { inspection = it }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                onSave(
                    l.copy(
                        plate = plate.trim(), make = make.trim(), model = model.trim(), year = year.toIntOrNull(), color = color.trim(),
                        cc = LicenseInfo.number(cc), engineNo = engine.trim(), chassisNo = chassis.trim(),
                        expires = LicenseInfo.date(expires), inspectionYear = inspection.toIntOrNull(),
                    ),
                )
            }) { Text(stringResource(R.string.license_save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(android.R.string.cancel)) } },
    )
}
