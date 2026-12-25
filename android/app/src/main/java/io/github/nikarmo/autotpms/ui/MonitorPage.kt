package io.github.nikarmo.autotpms.ui

import android.graphics.RectF
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.nikarmo.autotpms.R
import io.github.nikarmo.autotpms.core.*
import io.github.nikarmo.autotpms.data.AppState
import io.github.nikarmo.autotpms.data.Repo
import io.github.nikarmo.autotpms.draw.TrendArt
import io.github.nikarmo.autotpms.draw.VehicleArt

fun demoName(d: DemoScenario) = when (d) {
    DemoScenario.NORMAL -> R.string.demo_normal
    DemoScenario.SLOW_LEAK -> R.string.demo_slow_leak
    DemoScenario.PUNCTURE -> R.string.demo_puncture
    DemoScenario.HOT_BRAKE -> R.string.demo_hot_brake
    DemoScenario.WEAK_BATTERY -> R.string.demo_weak_battery
}

@Composable
fun MonitorPage(s: AppState, now: Long, onAddSensors: () -> Unit) {
    var opened by remember { mutableStateOf<Wheel?>(null) }
    val fmt = LocalFormatter.current
    Page(s.config.vehicleName.ifBlank { stringResource(R.string.my_car) }) {
        if (s.demo == null && !s.hasSensors) {
            Section(stringResource(R.string.welcome_title), stringResource(R.string.welcome_text)) {
                VehiclePicture(s, now, Modifier.fillMaxWidth().height(260.dp))
                Button(onAddSensors, Modifier.fillMaxWidth().height(52.dp), shape = CircleShape) { Text(stringResource(R.string.add_sensors)) }
                SoftButton(stringResource(R.string.try_demo), Modifier.fillMaxWidth(), R.drawable.ic_play) { Repo.setDemo(DemoScenario.NORMAL) }
            }
            return@Page
        }

        ScanNotice(s)
        Section {
            val faults = s.faults(now)
            val silent = s.activeTires.count { it.packet == null }
            when {
                faults.isNotEmpty() -> Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    faults.forEach { (wheel, code) -> StatusLine(code.severity, "${fmt.wheel(wheel)}: ${fmt.code(code)}", size = 17) }
                }
                silent == 0 -> StatusLine(Severity.OK, stringResource(R.string.all_good), size = 17)
                silent == s.activeTires.size -> StatusLine(Severity.UNKNOWN, stringResource(R.string.no_data_yet), size = 17)
                else -> StatusLine(Severity.UNKNOWN, stringResource(R.string.partial_data), size = 17)
            }

            val car = s.config.vehicleType == VehicleType.CAR
            if (car && LocalDensity.current.fontScale > 1.2f) {
                // Enlarged text does not fit beside the car, so the cards go below it.
                VehiclePicture(s, now, Modifier.fillMaxWidth().height(220.dp))
                listOf(listOf(Wheel.FL, Wheel.FR), listOf(Wheel.RL, Wheel.RR)).forEach { axle ->
                    Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        axle.forEach { w -> TireCard(s, now, w, Modifier.weight(1f).fillMaxHeight()) { opened = w } }
                    }
                }
            } else Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                if (car) TireColumn(s, now, listOf(Wheel.FL, Wheel.RL), Modifier.weight(1f)) { opened = it }
                VehiclePicture(s, now, Modifier.weight(if (car) 0.95f else 1f).height(300.dp).padding(horizontal = 6.dp))
                TireColumn(s, now, if (car) listOf(Wheel.FR, Wheel.RR) else listOf(Wheel.FL, Wheel.RL), Modifier.weight(1f)) { opened = it }
            }
            if (Wheel.SPARE in s.config.wheels) TireCard(s, now, Wheel.SPARE, Modifier.fillMaxWidth()) { opened = Wheel.SPARE }
        }

        if (s.demo != null) Section(stringResource(R.string.demo_active)) {
            Choice(DemoScenario.entries.map { it to stringResource(demoName(it)) }, s.demo) { Repo.setDemo(it) }
            SoftButton(stringResource(R.string.demo_exit), Modifier.fillMaxWidth()) { Repo.setDemo(null) }
        }
    }
    opened?.let { wheel -> TireSheet(s, now, wheel) { opened = null } }
}

@Composable
private fun VehiclePicture(s: AppState, now: Long, modifier: Modifier) {
    val art = LocalArt.current
    val severities = s.config.wheels.associateWith { s.code(it, now).severity }
    Canvas(modifier) {
        drawIntoCanvas { VehicleArt.draw(it.nativeCanvas, RectF(0f, 0f, size.width, size.height), s.config.vehicleType, severities, art) }
    }
}

@Composable
private fun TireColumn(s: AppState, now: Long, wheels: List<Wheel>, modifier: Modifier, onOpen: (Wheel) -> Unit) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        wheels.forEach { w -> TireCard(s, now, w, Modifier.fillMaxWidth()) { onOpen(w) } }
    }
}

@Composable
private fun TireCard(s: AppState, now: Long, wheel: Wheel, modifier: Modifier, onClick: () -> Unit) {
    val fmt = LocalFormatter.current
    val tire = s.tires.getValue(wheel)
    val code = s.code(wheel, now)
    val p = tire.packet
    val alarming = code.severity >= Severity.WARNING
    val tone = Color(LocalArt.current.of(code.severity))
    val shape = RoundedCornerShape(22.dp)
    Column(
        modifier.clip(shape)
            .background(if (alarming) tone.copy(alpha = 0.13f) else MaterialTheme.colorScheme.surfaceContainerHigh)
            .then(if (alarming) Modifier.border(1.5.dp, tone, shape) else Modifier)
            .clickable(onClick = onClick).heightIn(min = 150.dp).padding(horizontal = 13.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Text(fmt.wheel(wheel), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                p?.let { fmt.pressureValue(it.pressureKpa) } ?: "–", fontSize = 32.sp, lineHeight = 38.sp, fontWeight = FontWeight.Bold,
                color = if (tire.isStale(now) && !alarming) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
            )
            if (p != null) Text(" ${fmt.pressureUnit}", Modifier.padding(bottom = 5.dp), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (p != null) Text(
            if (tire.isStale(now)) fmt.ago(tire.lastSeen, now) else fmt.temperature(p.temperatureC),
            fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(5.dp))
        StatusLine(code.severity, fmt.code(code), size = 12)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TireSheet(s: AppState, now: Long, wheel: Wheel, onClose: () -> Unit) {
    ModalBottomSheet(
        onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp), containerColor = MaterialTheme.colorScheme.surfaceContainer,
    ) { TireDetails(s, now, wheel) }
}

@Composable
fun TireDetails(s: AppState, now: Long, wheel: Wheel) {
    val fmt = LocalFormatter.current
    val tire = s.tires.getValue(wheel)
    val p = tire.packet
    val target = s.config.targetKpa(wheel)
    val code = s.code(wheel, now)
    Column(Modifier.padding(start = 24.dp, end = 24.dp, bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text(fmt.wheel(wheel), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        StatusLine(code.severity, fmt.code(code), size = 15)
        val window = TrendArt.window(tire.history)
        Text(stringResource(R.string.trend), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Trend(window, TrendArt.range(listOfNotNull(window), listOf(target)), target, fmt.wheel(wheel), Modifier.fillMaxWidth().height(170.dp))
        val rows = listOf(
            R.string.pressure to (p?.let { "${fmt.pressure(it.pressureKpa)}  (${fmt.delta(it.pressureKpa - target)})" } ?: "–"),
            R.string.target to fmt.pressure(target),
            R.string.temperature to (p?.let { fmt.temperature(it.temperatureC) } ?: "–"),
            R.string.battery to (p?.batteryPercent?.let { "$it%" } ?: "–"),
            R.string.last_reading to (if (p != null) fmt.ago(tire.lastSeen, now) else "–"),
        )
        Column {
            rows.forEach { (label, value) ->
                Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), Arrangement.SpaceBetween) {
                    Text(stringResource(label), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 15.sp)
                    Text(value, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}
