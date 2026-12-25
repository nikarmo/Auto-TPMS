package io.github.nikarmo.autotpms.ui

import android.bluetooth.BluetoothAdapter
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.nikarmo.autotpms.MainActivity
import io.github.nikarmo.autotpms.MonitorService
import io.github.nikarmo.autotpms.R
import io.github.nikarmo.autotpms.core.*
import io.github.nikarmo.autotpms.data.AppState
import io.github.nikarmo.autotpms.data.Repo
import io.github.nikarmo.autotpms.data.ScanStatus

@Composable
fun ScanNotice(s: AppState) {
    if (s.demo != null) return
    val context = LocalContext.current
    val enable = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {}
    when (s.scan) {
        ScanStatus.NO_PERMISSION -> Notice(stringResource(R.string.scan_permission), stringResource(R.string.allow)) {
            (context as? MainActivity)?.askPermissions()
        }
        ScanStatus.BLUETOOTH_OFF -> Notice(stringResource(R.string.scan_off), stringResource(R.string.turn_on)) {
            // Needs BLUETOOTH_CONNECT, which this state implies: a missing permission is reported first.
            enable.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
        }
        ScanStatus.UNSUPPORTED -> Notice(stringResource(R.string.scan_unsupported), null) {}
        ScanStatus.FAILED -> Notice(stringResource(R.string.scan_failed), null) {}
        ScanStatus.IDLE, ScanStatus.SCANNING -> Unit
    }
}

@Composable
fun SensorsPage(s: AppState, now: Long) {
    val fmt = LocalFormatter.current
    val context = LocalContext.current
    var assigning by remember { mutableStateOf<Packet?>(null) }
    var rotating by remember { mutableStateOf<Rotation?>(null) }
    val scanning = s.scan == ScanStatus.SCANNING
    Page(stringResource(R.string.tab_sensors), if (scanning) stringResource(R.string.scanning) else null) {
        if (s.demo != null) Notice(stringResource(R.string.demo_active), stringResource(R.string.demo_exit)) { Repo.setDemo(null) }
        ScanNotice(s)

        val nearby = s.discovered.values.filter { p -> s.realTires.values.none { it.sensorId == p.sensorId } }
        Section(stringResource(R.string.sensors_nearby), stringResource(R.string.sensors_hint)) {
            nearby.sortedByDescending { it.rssi }.forEach { p ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("${fmt.pressure(p.pressureKpa)} · ${fmt.temperature(p.temperatureC)}", fontWeight = FontWeight.SemiBold)
                        p.suggestedWheel?.let { Text(stringResource(R.string.factory_label, fmt.wheel(it)), fontSize = 13.sp) }
                        Text("${p.sensorId} · ${p.rssi} dBm", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Button({ assigning = p }, Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.assign)) }
                }
            }
        }

        Section(stringResource(R.string.sensors_wheels)) {
            s.config.wheels.forEach { w ->
                val tire = s.realTires.getValue(w)
                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        painterResource(R.drawable.ic_tire), null, Modifier.size(24.dp),
                        tint = if (tire.sensorId != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                        Text(fmt.wheel(w), fontWeight = FontWeight.SemiBold)
                        val p = tire.packet
                        Text(
                            when {
                                tire.sensorId == null -> fmt.code(Code.NO_SENSOR)
                                p == null -> "${tire.sensorId}\n${fmt.code(Code.WAITING)}"
                                else -> "${tire.sensorId}\n${fmt.pressure(p.pressureKpa)} · ${fmt.ago(tire.lastSeen, now)}"
                            },
                            fontSize = 13.sp, lineHeight = 18.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (tire.sensorId != null) TextButton({ Repo.unassign(w); MonitorService.sync(context) }) { Text(stringResource(R.string.unassign)) }
                }
            }
        }

        if (s.config.vehicleType == VehicleType.CAR && s.hasSensors) {
            Section(stringResource(R.string.rotation), stringResource(R.string.rotation_hint)) {
                Rotation.entries.forEach { r -> SoftButton(stringResource(rotationName(r)), Modifier.fillMaxWidth()) { rotating = r } }
            }
        }
    }

    assigning?.let { p ->
        AlertDialog(
            onDismissRequest = { assigning = null },
            title = { Text(stringResource(R.string.assign_title)) },
            text = {
                Column {
                    s.config.wheels.forEach { w ->
                        val suggested = p.suggestedWheel == w
                        Row(
                            Modifier.fillMaxWidth().clip(CircleShape).clickable {
                                Repo.assign(p.sensorId, w)
                                assigning = null
                                MonitorService.sync(context)
                            }.heightIn(min = 52.dp).padding(horizontal = 14.dp),
                            Arrangement.SpaceBetween, Alignment.CenterVertically,
                        ) {
                            Text(fmt.wheel(w), fontSize = 16.sp, fontWeight = if (suggested) FontWeight.Bold else FontWeight.Normal)
                            s.realTires.getValue(w).sensorId?.let {
                                Text(it.takeLast(8), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton({ assigning = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }

    rotating?.let { r ->
        AlertDialog(
            onDismissRequest = { rotating = null },
            title = { Text(stringResource(R.string.rot_confirm)) },
            text = { Text(r.moves.entries.joinToString("\n") { (from, to) -> "${fmt.wheel(from)} → ${fmt.wheel(to)}" }, lineHeight = 26.sp) },
            confirmButton = { TextButton({ Repo.move(r.moves); rotating = null }) { Text(stringResource(R.string.move)) } },
            dismissButton = { TextButton({ rotating = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

private fun rotationName(r: Rotation) = when (r) {
    Rotation.FRONT_REAR -> R.string.rot_front_rear
    Rotation.X_PATTERN -> R.string.rot_x
    Rotation.FORWARD_CROSS -> R.string.rot_forward
    Rotation.REARWARD_CROSS -> R.string.rot_rearward
}
