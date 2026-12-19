package io.github.em07amed.drivefleet.ui

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.em07amed.drivefleet.R
import io.github.em07amed.drivefleet.auth.LoginResult
import io.github.em07amed.drivefleet.auth.Session
import io.github.em07amed.drivefleet.shift.ShiftManager
import io.github.em07amed.drivefleet.store.FleetDb
import io.github.em07amed.drivefleet.store.OutboxRows
import io.github.em07amed.drivefleet.sync.Sync
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Sign-in with the username and password the manager made (DRIVE-26, DRIVE-186). No sign-up here. */
@Composable
fun SignInScreen(onSignedIn: () -> Unit, onSkip: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var user by remember { mutableStateOf(Session.username(ctx)) }
    var pass by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf(if (Session.disabled(ctx)) R.string.fleet_login_disabled else if (Session.expired(ctx)) R.string.fleet_login_expired else 0) }
    fun go() {
        if (busy || user.isBlank() || pass.isEmpty()) return
        busy = true
        error = 0
        scope.launch {
            val r = withContext(Dispatchers.IO) { Session.login(ctx, user, pass) }
            busy = false
            when (r) {
                LoginResult.OK -> { pass = ""; onSignedIn() }
                LoginResult.BAD_CREDENTIALS -> error = R.string.fleet_login_bad
                LoginResult.LOCKED -> error = R.string.fleet_login_locked
                LoginResult.DISABLED -> error = R.string.fleet_login_disabled
                LoginResult.NO_SERVER -> error = R.string.fleet_login_no_server
                LoginResult.NETWORK -> error = R.string.fleet_login_network
                LoginResult.SERVER_ERROR -> error = R.string.fleet_login_server
            }
        }
    }
    Column(
        Modifier.fillMaxSize().statusBarsPadding().imePadding().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Spacer(Modifier.height(32.dp))
        Text(stringResource(R.string.app_name), color = Dash.Text, fontSize = 30.sp, fontWeight = FontWeight.ExtraBold)
        Text(stringResource(R.string.fleet_login_title), color = Dash.Text, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        Text(stringResource(R.string.fleet_login_sub), color = Dash.Muted, fontSize = 14.sp)
        OutlinedTextField(
            value = user, onValueChange = { user = it }, singleLine = true, enabled = !busy,
            label = { Text(stringResource(R.string.fleet_login_user)) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii, imeAction = ImeAction.Next),
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = pass, onValueChange = { pass = it }, singleLine = true, enabled = !busy,
            label = { Text(stringResource(R.string.fleet_login_pass)) },
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
            keyboardActions = androidx.compose.foundation.text.KeyboardActions(onDone = { go() }),
            modifier = Modifier.fillMaxWidth(),
        )
        if (error != 0) Text(stringResource(error), color = Dash.Red, fontSize = 14.sp)
        Button(onClick = { go() }, enabled = !busy && user.isNotBlank() && pass.isNotEmpty(), modifier = Modifier.fillMaxWidth().height(52.dp)) {
            if (busy) CircularProgressIndicator(Modifier.height(22.dp), strokeWidth = 2.dp) else Text(stringResource(R.string.fleet_login_go), fontSize = 16.sp)
        }
        Text(stringResource(R.string.fleet_login_help), color = Dash.Muted, fontSize = 13.sp)
        Spacer(Modifier.height(12.dp))
        TextButton(onClick = onSkip, modifier = Modifier.align(Alignment.CenterHorizontally)) {
            Text(stringResource(R.string.fleet_login_skip), color = Dash.Muted)
        }
    }
}

/** The tracking notice, once after the first sign-in, before anything is recorded (DRIVE-28). */
@Composable
fun ConsentScreen(onAccepted: () -> Unit, onSignOut: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val cfg = Session.config(ctx)
    Column(
        Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Spacer(Modifier.height(24.dp))
        Text(stringResource(R.string.fleet_consent_title), color = Dash.Text, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
        Text(stringResource(R.string.fleet_consent_company, cfg?.company?.name.orEmpty()), color = Dash.Muted, fontSize = 14.sp)
        for (line in listOf(R.string.fleet_consent_what, R.string.fleet_consent_when, R.string.fleet_consent_who, R.string.fleet_consent_not)) {
            Text("•  " + stringResource(line), color = Dash.Text, fontSize = 15.sp)
        }
        Spacer(Modifier.height(8.dp))
        Button(
            onClick = {
                val version = cfg?.consent?.version ?: return@Button
                scope.launch {
                    withContext(Dispatchers.IO) {
                        val body = Session.acceptConsent(ctx, version)
                        FleetDb.get(ctx).dao().insertOutbox(OutboxRows.make("CONSENT", "POST", "/consents", body))
                    }
                    Sync.kick(ctx)
                    onAccepted()
                }
            },
            modifier = Modifier.fillMaxWidth().height(52.dp),
        ) { Text(stringResource(R.string.fleet_consent_ok), fontSize = 16.sp) }
        OutlinedButton(onClick = onSignOut, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.fleet_sign_out)) }
    }
}

/** The shift on the home screen: the vehicle, work hours, start and end, and what is still to send. */
@Composable
fun ShiftCard(tick: Int, onSignOut: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val cfg = Session.config(ctx)
    val shift = remember(tick) { ShiftManager.current(ctx) }
    var busy by remember { mutableStateOf(false) }
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Dash.Tile)
            .border(1.dp, if (shift != null) Dash.Teal else Dash.TileBorder, RoundedCornerShape(14.dp)).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(cfg?.driver?.name ?: Session.username(ctx), color = Dash.Text, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                Text(cfg?.company?.name.orEmpty(), color = Dash.Muted, fontSize = 13.sp)
            }
            TextButton(onClick = onSignOut, enabled = shift == null) { Text(stringResource(R.string.fleet_sign_out), color = Dash.Muted) }
        }
        val vehicle = cfg?.vehicle
        Text(
            if (vehicle != null) stringResource(R.string.fleet_vehicle, vehicle.plate) else stringResource(R.string.fleet_no_vehicle),
            color = Dash.Text, fontSize = 14.sp,
        )
        cfg?.shift?.let { Text(stringResource(R.string.fleet_hours, it.start, it.end), color = Dash.Muted, fontSize = 13.sp) }
        if (shift != null) {
            val mins = ((System.currentTimeMillis() - shift.startedAt) / 60_000).toInt()
            Text(stringResource(R.string.fleet_on_shift, mins / 60, mins % 60), color = Dash.Teal, fontWeight = FontWeight.Bold)
            val waiting = Sync.waiting
            Text(
                if (waiting > 0) stringResource(R.string.fleet_queue, waiting) else stringResource(R.string.fleet_queue_empty),
                color = if (waiting > 50) Dash.Amber else Dash.Muted, fontSize = 13.sp,
            )
            OutlinedButton(
                onClick = { busy = true; ShiftManager.end(ctx); busy = false },
                enabled = !busy, modifier = Modifier.fillMaxWidth(),
            ) { Text(stringResource(R.string.fleet_end_shift)) }
        } else {
            Button(
                onClick = {
                    busy = true
                    scope.launch {
                        val r = withContext(Dispatchers.IO) { ShiftManager.start(ctx) }
                        busy = false
                        val why = when (r) {
                            ShiftManager.Start.OK -> null
                            ShiftManager.Start.OUTSIDE_HOURS -> R.string.fleet_start_outside
                            ShiftManager.Start.NO_ADAPTER -> R.string.obd_problem_no_device
                            ShiftManager.Start.NO_CONSENT, ShiftManager.Start.NOT_SIGNED_IN -> R.string.fleet_start_signin
                        }
                        why?.let { Toast.makeText(ctx, it, Toast.LENGTH_LONG).show() }
                    }
                },
                enabled = !busy, modifier = Modifier.fillMaxWidth().height(50.dp),
            ) { Text(stringResource(R.string.fleet_start_shift), fontSize = 16.sp) }
        }
    }
}
