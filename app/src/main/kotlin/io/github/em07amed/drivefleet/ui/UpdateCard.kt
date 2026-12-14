package io.github.em07amed.drivefleet.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.em07amed.drivefleet.BuildConfig
import io.github.em07amed.drivefleet.R
import io.github.em07amed.drivefleet.update.UpdateCheck

/** "Check for update": asks GitHub for the latest release and offers its download when it is newer than this build. */
@Composable
fun UpdateCard() {
    val ctx = LocalContext.current
    var busy by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<UpdateCheck.Result?>(null) }
    val shape = RoundedCornerShape(14.dp)
    Column(
        Modifier.fillMaxWidth().clip(shape).background(Dash.Tile).border(1.dp, Dash.TileBorder, shape).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(stringResource(R.string.home_update_title), color = Dash.Text, fontWeight = FontWeight.Bold, fontSize = 16.sp)
        Text(stringResource(R.string.home_update_current, BuildConfig.VERSION_NAME), color = Dash.Muted, fontSize = 12.sp)
        when (val r = result) {
            is UpdateCheck.Result.Newer -> {
                Text(stringResource(R.string.home_update_new, r.release.tag), color = Dash.Teal, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                OutlinedButton(onClick = {
                    ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(r.release.apk ?: r.release.page)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }) { Text(stringResource(R.string.home_update_download)) }
            }
            UpdateCheck.Result.UpToDate -> Text(stringResource(R.string.home_update_latest), color = Dash.Teal, fontSize = 13.sp)
            is UpdateCheck.Result.Failed -> Text(stringResource(R.string.home_update_failed, r.why), color = Dash.Amber, fontSize = 12.sp)
            null -> {}
        }
        OutlinedButton(enabled = !busy, onClick = {
            busy = true
            Thread {
                val res = UpdateCheck.check()
                android.os.Handler(android.os.Looper.getMainLooper()).post { result = res; busy = false }
            }.start()
        }) { Text(stringResource(if (busy) R.string.home_update_checking else R.string.home_update_check)) }
    }
}

/**
 * Mandatory update: on every start the app asks for the latest release; when it is newer than this build, a dialog covers
 * the app and cannot be dismissed, only "Download". If the check cannot be made (offline, no release), the app opens as usual.
 */
@Composable
fun UpdateGate() {
    val ctx = LocalContext.current
    var newer by remember { mutableStateOf<io.github.em07amed.drivefleet.update.Release?>(null) }
    androidx.compose.runtime.LaunchedEffect(Unit) {
        Thread {
            (UpdateCheck.check() as? UpdateCheck.Result.Newer)?.let { r ->
                android.os.Handler(android.os.Looper.getMainLooper()).post { newer = r.release }
            }
        }.start()
    }
    newer?.let { rel ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = {},
            properties = androidx.compose.ui.window.DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false),
            title = { Text(stringResource(R.string.update_required_title)) },
            text = { Text(stringResource(R.string.update_required_text, rel.tag)) },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = {
                    ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(rel.apk ?: rel.page)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }) { Text(stringResource(R.string.home_update_download)) }
            },
        )
    }
}
