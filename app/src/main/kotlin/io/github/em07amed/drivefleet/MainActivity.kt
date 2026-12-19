package io.github.em07amed.drivefleet

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.em07amed.drivefleet.auth.Session
import io.github.em07amed.drivefleet.obd.ObdService
import io.github.em07amed.drivefleet.shift.ShiftManager
import io.github.em07amed.drivefleet.ui.ConsentScreen
import io.github.em07amed.drivefleet.ui.ShiftCard
import io.github.em07amed.drivefleet.ui.SignInScreen
import io.github.em07amed.drivefleet.ui.CrashCard
import io.github.em07amed.drivefleet.fuel.FuelPrices
import io.github.em07amed.drivefleet.ui.UpdateGate
import io.github.em07amed.drivefleet.ui.Dash
import io.github.em07amed.drivefleet.ui.HealthCard
import io.github.em07amed.drivefleet.ui.LicenceSection
import io.github.em07amed.drivefleet.ui.ServiceCard
import io.github.em07amed.drivefleet.ui.StatusCard
import io.github.em07amed.drivefleet.ui.TripsCard
import io.github.em07amed.drivefleet.ui.DriveNav
import io.github.em07amed.drivefleet.ui.FleetTheme
import io.github.em07amed.drivefleet.ui.NavTab
import kotlinx.coroutines.delay

/** Home: permissions, the adapter, the engine, and the switch that starts reading the car and recording drives. */
class MainActivity : ComponentActivity() {
    override fun attachBaseContext(newBase: android.content.Context) = super.attachBaseContext(io.github.em07amed.drivefleet.Lang.wrap(newBase))

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            FleetTheme {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    UpdateGate()
                    val ctx = LocalContext.current
                    var stage by remember { mutableStateOf(stageOf(ctx)) }
                    // Signed out from elsewhere (the manager turned the account off): back to sign-in.
                    LaunchedEffect(Unit) { while (true) { delay(2_000); stage = stageOf(ctx) } }
                    when (stage) {
                        Stage.SIGN_IN -> SignInScreen(
                            onSignedIn = { stage = stageOf(ctx) },
                            onSkip = { Prefs.setPersonal(ctx, true); stage = stageOf(ctx) },
                        )
                        Stage.CONSENT -> ConsentScreen(
                            onAccepted = { stage = stageOf(ctx) },
                            onSignOut = { Session.signOut(ctx); stage = stageOf(ctx) },
                        )
                        Stage.HOME -> Column(Modifier.fillMaxSize()) {
                            Box(Modifier.weight(1f)) {
                                Home(
                                    onSignOut = { ShiftManager.end(ctx); Session.signOut(ctx); Prefs.setPersonal(ctx, false); stage = stageOf(ctx) },
                                    onSignIn = { Prefs.setPersonal(ctx, false); stage = stageOf(ctx) },
                                )
                            }
                            DriveNav(NavTab.HOME)
                        }
                    }
                }
            }
        }
    }
}

private enum class Stage { SIGN_IN, CONSENT, HOME }

/** Sign-in first (unless the driver chose to use the app on their own), then the tracking notice, then home. */
private fun stageOf(ctx: android.content.Context): Stage = when {
    Session.signedIn(ctx) -> if (Session.consented(ctx)) Stage.HOME else Stage.CONSENT
    Prefs.personal(ctx) -> Stage.HOME
    else -> Stage.SIGN_IN
}

private fun neededPermissions(): Array<String> = buildList {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) add(Manifest.permission.BLUETOOTH_CONNECT)
    add(Manifest.permission.ACCESS_FINE_LOCATION)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) add(Manifest.permission.POST_NOTIFICATIONS)
}.toTypedArray()

@SuppressLint("MissingPermission")
@Composable
private fun Home(onSignOut: () -> Unit, onSignIn: () -> Unit) {
    val ctx = LocalContext.current
    val fleet = Session.signedIn(ctx)
    fun granted() = neededPermissions().all { ctx.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }
    var allowed by remember { mutableStateOf(granted()) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { allowed = granted() }
    var device by remember { mutableStateOf(Prefs.obdDevice(ctx)) }
    var cc by remember { mutableStateOf(String.format(java.util.Locale.US, "%.1f", Prefs.displacement(ctx))) }
    var grade by remember { mutableStateOf(Prefs.fuelGrade(ctx)) }
    var price by remember { mutableStateOf("") }
    val licenceLitres = Prefs.license(ctx)?.litres()
    // Petrol or diesel comes from the licence: it limits the fuel buttons and picks a sensible grade.
    val fuelKind = FuelPrices.kindOf(Prefs.license(ctx)?.fuel)
    LaunchedEffect(fuelKind) {
        val allowed = FuelPrices.gradesFor(fuelKind)
        if (grade !in allowed) {
            grade = if (fuelKind == "diesel") "diesel" else FuelPrices.DEFAULT_GRADE
            Prefs.setFuelGrade(ctx, grade); Prefs.setFuelManual(ctx, false); FuelPrices.apply(ctx)
            price = Prefs.fuelPrice(ctx).let { String.format(java.util.Locale.US, "%.2f", it) }
        }
    }
    LaunchedEffect(licenceLitres) { licenceLitres?.let { Prefs.setDisplacement(ctx, it) } }
    // Engine size comes from the licence when it was scanned; the price from the price file for the chosen fuel.
    LaunchedEffect(Unit) {
        FuelPrices.apply(ctx)
        price = Prefs.fuelPrice(ctx).takeIf { it > 0 }?.let { String.format(java.util.Locale.US, "%.2f", it) }.orEmpty()
        Thread {
            if (FuelPrices.refresh(ctx)) {
                FuelPrices.apply(ctx)
                android.os.Handler(android.os.Looper.getMainLooper()).post {
                    price = Prefs.fuelPrice(ctx).takeIf { it > 0 }?.let { String.format(java.util.Locale.US, "%.2f", it) }.orEmpty()
                }
            }
        }.start()
    }
    var on by remember { mutableStateOf(ObdService.running) }
    var tick by remember { mutableStateOf(0) }
    LaunchedEffect(Unit) { while (true) { on = ObdService.running; tick++; delay(1000) } }
    val paired = remember(allowed) {
        if (!allowed) emptyList()
        else runCatching {
            ctx.getSystemService(BluetoothManager::class.java)?.adapter?.bondedDevices.orEmpty()
                .map { (it.name ?: it.address) to it.address }.sortedBy { it.first }
        }.getOrDefault(emptyList())
    }

    var settings by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    androidx.activity.compose.BackHandler(enabled = settings) { settings = false }

    LazyColumn(
        Modifier.fillMaxSize().statusBarsPadding().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // Header: the name on one side, the settings tab on the other.
        item {
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                if (settings) {
                    OutlinedButton(onClick = { settings = false }) { Text("‹ " + stringResource(R.string.set_back)) }
                    Spacer(Modifier.weight(1f))
                    Text(stringResource(R.string.set_title), color = Dash.Text, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
                } else {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.app_name), color = Dash.Text, fontSize = 26.sp, fontWeight = FontWeight.ExtraBold)
                        Text(stringResource(R.string.home_sub), color = Dash.Muted, fontSize = 12.sp, maxLines = 2)
                    }
                    OutlinedButton(onClick = { settings = true }) { Text("⚙  " + stringResource(R.string.set_title)) }
                }
            }
        }
        if (!settings) {
            if (!allowed) item {
                Button(onClick = { ask.launch(neededPermissions()) }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.home_allow))
                }
            }
            // A company driver starts and ends a shift; on their own, they switch OBD on and off.
            if (fleet) item { ShiftCard(tick, onSignOut) }
            else item {
                if (on) OutlinedButton(onClick = { ObdService.stop(ctx); Prefs.setObdEnabled(ctx, false); on = false }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.obd_phone_stop))
                } else Button(
                    onClick = {
                        if (device.isNullOrBlank()) {
                            android.widget.Toast.makeText(ctx, R.string.obd_problem_no_device, android.widget.Toast.LENGTH_LONG).show()
                        } else {
                            Prefs.setObdEnabled(ctx, true); ObdService.start(ctx); on = true
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(stringResource(R.string.obd_phone_start)) }
                androidx.compose.material3.TextButton(onClick = onSignIn, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.fleet_sign_in_card), color = Dash.Muted)
                }
            }
            item { StatusCard(tick) }
            item { LicenceSection(tick) }
            item { HealthCard(tick) }
            // Drives and the oil change, side by side.
            item {
                Row(Modifier.fillMaxWidth().height(androidx.compose.foundation.layout.IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    TripsCard(tick, Modifier.weight(1f).fillMaxHeight())
                    ServiceCard(tick, Modifier.weight(1f).fillMaxHeight())
                }
            }
        } else {
            // Language
            item {
                Text(stringResource(R.string.set_language), color = Dash.Teal, fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for ((code, label) in listOf("ar" to "العربية", "en" to "English")) {
                        val selected = Lang.get(ctx) == code
                        OutlinedButton(
                            onClick = { if (!selected) { Lang.set(ctx, code); (ctx as? android.app.Activity)?.recreate() } },
                            colors = androidx.compose.material3.ButtonDefaults.outlinedButtonColors(
                                containerColor = if (selected) Dash.Teal else androidx.compose.ui.graphics.Color.Transparent,
                                contentColor = if (selected) androidx.compose.ui.graphics.Color(0xFF03200E) else Dash.Teal,
                            ),
                        ) { Text(label) }
                    }
                }
            }
            // Bluetooth: permission, then a drop-down of the paired adapters
            item {
                Text(stringResource(R.string.set_bluetooth), color = Dash.Teal, fontWeight = FontWeight.Bold)
                if (!allowed) {
                    Button(onClick = { ask.launch(neededPermissions()) }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.home_allow)) }
                } else {
                    var open by remember { mutableStateOf(false) }
                    val pickedName = paired.firstOrNull { it.second == device }?.first
                    Box {
                        OutlinedButton(onClick = { open = true }, modifier = Modifier.fillMaxWidth()) {
                            Text((pickedName ?: stringResource(R.string.set_pick_device)) + "  ▾", maxLines = 1)
                        }
                        androidx.compose.material3.DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                            if (paired.isEmpty()) androidx.compose.material3.DropdownMenuItem(
                                text = { Text(stringResource(R.string.home_no_paired)) }, onClick = { open = false },
                            )
                            for ((name, address) in paired) androidx.compose.material3.DropdownMenuItem(
                                text = { Text("$name  ($address)") },
                                onClick = { device = address; Prefs.setObdDevice(ctx, address); open = false },
                            )
                        }
                    }
                }
            }
            // Crash detection
            item { CrashCard() }
            // Fuel: petrol or diesel (from the licence), the price, the engine size
            item {
                if (licenceLitres != null) {
                    Text(stringResource(R.string.home_engine_licence, String.format(java.util.Locale.US, "%.3f", licenceLitres)), color = Dash.Text, fontSize = 14.sp)
                } else {
                    OutlinedTextField(
                        value = cc, onValueChange = { cc = it; it.toDoubleOrNull()?.let { v -> Prefs.setDisplacement(ctx, v) } },
                        label = { Text(stringResource(R.string.home_engine)) }, supportingText = { Text(stringResource(R.string.home_engine_hint)) },
                        singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            item {
                Text(stringResource(R.string.home_fuel_title) + (if (fuelKind != null) " " + stringResource(R.string.home_fuel_from_licence) else ""), color = Dash.Teal, fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (g in FuelPrices.gradesFor(fuelKind)) {
                        val selected = grade == g
                        OutlinedButton(
                            onClick = {
                                grade = g; Prefs.setFuelGrade(ctx, g); Prefs.setFuelManual(ctx, false); FuelPrices.apply(ctx)
                                price = Prefs.fuelPrice(ctx).let { String.format(java.util.Locale.US, "%.2f", it) }
                            },
                            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 10.dp),
                            colors = androidx.compose.material3.ButtonDefaults.outlinedButtonColors(
                                containerColor = if (selected) Dash.Teal else androidx.compose.ui.graphics.Color.Transparent,
                                contentColor = if (selected) androidx.compose.ui.graphics.Color(0xFF03200E) else Dash.Teal,
                            ),
                        ) { Text(if (g == "diesel") stringResource(R.string.fuel_diesel) else g) }
                    }
                }
                OutlinedTextField(
                    value = price, onValueChange = { price = it; Prefs.setFuelManual(ctx, true); Prefs.setFuelPrice(ctx, it.toDoubleOrNull() ?: 0.0) },
                    label = { Text(stringResource(R.string.home_price)) },
                    supportingText = { Text(stringResource(if (Prefs.fuelManual(ctx)) R.string.home_price_manual else R.string.home_price_auto)) },
                    singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth(),
                )
            }
        }
        item { Spacer(Modifier.height(16.dp)) }
    }
}
