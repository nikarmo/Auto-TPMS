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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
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
    VehiclePage(s, stringResource(R.string.tab_sensors)) {
        AroundVehicle(s, now) { w, side, named -> SensorSlot(s, w, side, named) { Repo.unassign(w); MonitorService.sync(context) } }
        if (s.demo != null) Notice(stringResource(R.string.demo_active), stringResource(R.string.demo_exit)) { Repo.setDemo(null) }
        ScanNotice(s)

        val nearby = s.discovered.values.filter { p -> s.realTires.values.none { it.sensorId == p.sensorId } }
        Section(stringResource(R.string.sensors_nearby), stringResource(R.string.sensors_hint)) {
            // Free ones first: taking a sensor off another vehicle is the exception.
            fun owner(p: Packet) = s.others.find { it.tireWith(p.sensorId) != null }
            Rows(nearby.sortedWith(compareBy<Packet> { owner(it) != null }.thenByDescending { it.rssi })) { p ->
                val owner = owner(p)
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            "${fmt.pressure(p.pressureKpa)} · ${fmt.temperature(p.temperatureC)}",
                            fontSize = 20.sp, letterSpacing = (-0.3).sp, fontWeight = FontWeight.Medium,
                        )
                        if (owner != null) Text(stringResource(R.string.assigned_to, fmt.vehicle(owner.config)), fontSize = 13.sp)
                        else p.suggestedWheel?.let { Text(stringResource(R.string.factory_label, fmt.wheel(it)), fontSize = 13.sp) }
                        Text("${p.sensorId} · ${p.rssi} dBm", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    SoftButton(stringResource(R.string.assign), accent = owner == null) { assigning = p }
                }
            }
            if (s.scan == ScanStatus.SCANNING) Text(stringResource(R.string.scanning), fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }

        if (s.config.vehicleType == VehicleType.CAR && s.hasSensors) {
            Section(stringResource(R.string.rotation), stringResource(R.string.rotation_hint)) {
                Choice(Rotation.entries.map { it to stringResource(rotationName(it)) }, null) { rotating = it }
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

/** The sensor of one wheel, shown where the wheel is. */
@Composable
private fun SensorSlot(s: AppState, wheel: Wheel, side: Alignment.Horizontal, named: Boolean, onRemove: () -> Unit) {
    val fmt = LocalFormatter.current
    val tire = s.realTires.getValue(wheel)
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    val name = fmt.wheel(wheel)
    val id = tire.sensorId
    val state = tire.packet?.let { fmt.pressure(it.pressureKpa) } ?: fmt.code(if (id == null) Code.NO_SENSOR else Code.WAITING)
    Column(Modifier.widthIn(max = if (named) Dp.Unspecified else 104.dp).padding(horizontal = 8.dp), horizontalAlignment = side) {
        if (named) Text(name, fontSize = 14.sp, color = quiet)
        Text(
            state, Modifier.semantics { contentDescription = "$name: $state" },
            fontSize = if (tire.packet != null) 19.sp else 13.sp, lineHeight = if (tire.packet != null) 24.sp else 17.sp,
            fontWeight = FontWeight.Medium, color = if (id != null) MaterialTheme.colorScheme.onSurface else quiet,
            textAlign = when (side) { Alignment.Start -> TextAlign.Start; Alignment.End -> TextAlign.End; else -> TextAlign.Center },
        )
        if (id != null) {
            Text(id.takeLast(8), fontSize = 13.sp, lineHeight = 17.sp, color = quiet, maxLines = 1)
            val remove = stringResource(R.string.unassign)
            Text(
                remove,
                Modifier.clip(CircleShape).clickable(onClick = onRemove).semantics { contentDescription = "$remove: $name" }
                    .heightIn(min = 40.dp).wrapContentHeight(),
                fontSize = 14.sp, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

private fun rotationName(r: Rotation) = when (r) {
    Rotation.FRONT_REAR -> R.string.rot_front_rear
    Rotation.X_PATTERN -> R.string.rot_x
    Rotation.FORWARD_CROSS -> R.string.rot_forward
    Rotation.REARWARD_CROSS -> R.string.rot_rearward
}
