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
