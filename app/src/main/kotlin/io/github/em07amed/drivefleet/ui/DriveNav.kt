package io.github.em07amed.drivefleet.ui

import android.app.Activity
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.em07amed.drivefleet.MainActivity
import io.github.em07amed.drivefleet.R
import io.github.em07amed.drivefleet.obd.ObdActivity
import io.github.em07amed.drivefleet.service.MaintenanceActivity
import io.github.em07amed.drivefleet.trips.TripsActivity

enum class NavTab { HOME, TRIPS, SERVICE, OBD }

/** The bar at the bottom of the main screens. Each tab is its own activity; switching brings an open one to the front. */
@Composable
fun DriveNav(current: NavTab) {
    val ctx = LocalContext.current
    val tabs = listOf(
        Triple(NavTab.HOME, R.drawable.ic_nav_home, R.string.nav_home) to MainActivity::class.java,
        Triple(NavTab.TRIPS, R.drawable.ic_nav_trips, R.string.nav_trips) to TripsActivity::class.java,
        Triple(NavTab.SERVICE, R.drawable.ic_nav_tool, R.string.nav_service) to MaintenanceActivity::class.java,
        Triple(NavTab.OBD, R.drawable.ic_nav_gauge, R.string.nav_obd) to ObdActivity::class.java,
    )
    Column(Modifier.fillMaxWidth().background(Dash.NavBar)) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(Dash.TileBorder))
        Row(Modifier.fillMaxWidth().navigationBarsPadding().height(64.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
            for ((t, cls) in tabs) {
                val (tab, icon, label) = t
                val on = tab == current
                Column(
                    Modifier.weight(1f).height(64.dp).clickable(enabled = !on) {
                        ctx.startActivity(
                            Intent(ctx, cls).addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or Intent.FLAG_ACTIVITY_NO_ANIMATION),
                        )
                        (ctx as? Activity)?.overridePendingTransition(0, 0)
                    },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    val c = if (on) Dash.Teal else Dash.Muted
                    Icon(painterResource(icon), contentDescription = null, tint = c, modifier = Modifier.size(22.dp))
                    Text(stringResource(label), color = c, fontSize = 11.sp)
                }
            }
        }
    }
}
