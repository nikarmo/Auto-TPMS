package io.github.nikarmo.autotpms.ui

import android.graphics.RectF
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.times
import androidx.compose.ui.zIndex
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
            VehiclePicture(s, now, Modifier.fillMaxWidth().height(VEHICLE_HEIGHT))
            Column(
                Modifier.align(Alignment.CenterHorizontally).widthIn(max = 440.dp).padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(stringResource(R.string.welcome_title), fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    stringResource(R.string.welcome_text), Modifier.padding(bottom = 6.dp), fontSize = 14.sp, lineHeight = 20.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center,
                )
                SoftButton(stringResource(R.string.add_sensors), Modifier.fillMaxWidth(), accent = true, onClick = onAddSensors)
                SoftButton(stringResource(R.string.try_demo), Modifier.fillMaxWidth(), R.drawable.ic_play) { Repo.setDemo(DemoScenario.NORMAL) }
            }
            UpdateNotice()
            return@Page
        }

        ScanNotice(s)
        Hero(s, now) { opened = it }
        Summary(s, now)
        UpdateNotice()

        if (s.demo != null) Section(
            stringResource(R.string.demo_active),
            action = { TextButton({ Repo.setDemo(null) }) { Text(stringResource(R.string.demo_exit)) } },
        ) {
            Choice(DemoScenario.entries.map { it to stringResource(demoName(it)) }, s.demo) { Repo.setDemo(it) }
        }
    }
    opened?.let { wheel -> TireSheet(s, now, wheel) { opened = null } }
}

@Composable
private fun Hero(s: AppState, now: Long, onOpen: (Wheel) -> Unit) =
    AroundVehicle(s, now, glow = true) { w, side, named -> Reading(s, now, w, side, named) { onOpen(w) } }

/** The vehicle with [item] beside every wheel. Items are told to name their wheel when position does not give it away. */
@Composable
fun AroundVehicle(
    s: AppState, now: Long, glow: Boolean = false,
    item: @Composable (wheel: Wheel, side: Alignment.Horizontal, named: Boolean) -> Unit,
) {
    val type = s.config.vehicleType
    val car = type == VehicleType.CAR
    // Enlarged text does not fit beside the car, so the items go below it.
    val beside = !car || LocalDensity.current.fontScale <= 1.2f
    // Behind its neighbours, because the glow reaches past the picture.
    Column(Modifier.zIndex(-1f).fillMaxWidth().padding(horizontal = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.widthIn(max = 440.dp).fillMaxWidth().height(VEHICLE_HEIGHT)) {
            VehiclePicture(s, now, Modifier.fillMaxSize(), glow)
            if (beside) s.config.wheels.filter { it != Wheel.SPARE }.forEach { w ->
                val left = car && (w == Wheel.FL || w == Wheel.RL)
                Box(
                    Modifier.align(if (left) Alignment.TopStart else Alignment.TopEnd)
                        .offset(y = VEHICLE_HEIGHT * VehicleArt.wheelY(w, type) - READING_HEIGHT / 2).height(READING_HEIGHT),
                    contentAlignment = Alignment.Center,
                ) { item(w, if (left) Alignment.Start else Alignment.End, false) }
            }
        }
        if (!beside) listOf(listOf(Wheel.FL, Wheel.FR), listOf(Wheel.RL, Wheel.RR)).forEach { axle ->
            Row(Modifier.fillMaxWidth().padding(top = 10.dp)) {
                axle.forEach { w -> Box(Modifier.weight(1f)) { item(w, Alignment.Start, true) } }
            }
        }
        if (Wheel.SPARE in s.config.wheels) item(Wheel.SPARE, Alignment.CenterHorizontally, true)
    }
}

/** Small enough for the readings to stand out rather than the car. */
private val VEHICLE_HEIGHT = 260.dp
private val READING_HEIGHT = 96.dp

@Composable
private fun VehiclePicture(s: AppState, now: Long, modifier: Modifier, glow: Boolean = false) {
    // Without the glow this is just a picture of the vehicle: no states on it.
    val art = LocalArt.current
    val type = s.config.vehicleType
    val severities = s.config.wheels.associateWith { if (glow) s.code(it, now).severity else Severity.UNKNOWN }
    Canvas(modifier) {
        val bounds = RectF(0f, 0f, size.width, size.height)
        drawIntoCanvas {
            if (glow) VehicleArt.glow(it.nativeCanvas, bounds, type, severities, art, 300.dp.toPx())
            VehicleArt.draw(it.nativeCanvas, bounds, type, severities, art)
        }
    }
}

@Composable
private fun Reading(
    s: AppState, now: Long, wheel: Wheel, side: Alignment.Horizontal, named: Boolean, onClick: () -> Unit,
) {
    val fmt = LocalFormatter.current
    val tire = s.tires.getValue(wheel)
    val code = s.code(wheel, now)
    val p = tire.packet
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    val name = fmt.wheel(wheel)
    val status = fmt.code(code)
    Column(
        Modifier.clip(RoundedCornerShape(20.dp)).clickable(onClick = onClick).padding(horizontal = 8.dp, vertical = 6.dp)
            // Position and colour say this on screen; a screen reader needs the words.
            .semantics { contentDescription = "$name, $status" },
        horizontalAlignment = side,
    ) {
        if (named) Text(name, fontSize = 14.sp, color = quiet)
        Text(
            p?.let { fmt.pressureValue(it.pressureKpa) } ?: "–", fontSize = 38.sp, lineHeight = 42.sp, fontWeight = FontWeight.Medium,
            letterSpacing = (-1).sp, maxLines = 1,
            color = when {
                code.severity >= Severity.WARNING -> Color(LocalArt.current.of(code.severity))
                tire.isStale(now) -> quiet
                else -> MaterialTheme.colorScheme.onSurface
            },
        )
        Text(
            when {
                p == null -> status
                tire.isStale(now) -> fmt.ago(tire.lastSeen, now)
                else -> fmt.temperature(p.temperatureC)
            },
            Modifier.widthIn(max = if (named) Dp.Unspecified else 96.dp), fontSize = if (p == null || tire.isStale(now)) 13.sp else 17.sp, color = quiet,
            textAlign = when (side) { Alignment.Start -> TextAlign.Start; Alignment.End -> TextAlign.End; else -> TextAlign.Center },
        )
    }
}

/** What the readings mean, in words: every fault, or the all-clear. */
@Composable
private fun Summary(s: AppState, now: Long) {
    val fmt = LocalFormatter.current
    val faults = s.faults(now)
    val silent = s.activeTires.count { it.packet == null }
    Column(
        Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp), horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (faults.isEmpty()) {
            val targets = s.config.wheels.filter { it != Wheel.SPARE }.map { fmt.pressureValue(s.config.targetKpa(it)) }.distinct()
            val target = "${stringResource(R.string.target)} ${targets.joinToString(" / ")} ${fmt.pressureUnit}"
            when (silent) {
                0 -> SummaryLine(Severity.OK, stringResource(R.string.all_good), target)
                s.activeTires.size -> SummaryLine(Severity.UNKNOWN, stringResource(R.string.no_data_yet), target)
                else -> SummaryLine(Severity.UNKNOWN, stringResource(R.string.partial_data), target)
            }
        }
        faults.forEach { (wheel, code) ->
            val tire = s.tires.getValue(wheel)
            val detail = when (code) {
                Code.RAPID_LEAK -> tire.rateKpaPerMin.takeIf { it < 0 }?.let { stringResource(R.string.losing, fmt.pressure(-it)) }
                Code.HIGH_TEMP -> tire.packet?.let { fmt.temperature(it.temperatureC) }
                Code.LOW_BATTERY -> tire.packet?.batteryPercent?.let { "$it%" }
                else -> null
            } ?: tire.packet?.let { stringResource(R.string.off_target, fmt.delta(it.pressureKpa - s.config.targetKpa(wheel))) }
            SummaryLine(code.severity, fmt.code(code), listOfNotNull(fmt.wheel(wheel), detail).joinToString(" · "))
        }
    }
}

@Composable
private fun SummaryLine(severity: Severity, title: String, detail: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp)) {
        StatusLine(severity, title, size = 18)
        Text(detail, fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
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
        Column {
            Text(fmt.wheel(wheel), fontSize = 16.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    p?.let { fmt.pressureValue(it.pressureKpa) } ?: "–", fontSize = 56.sp, lineHeight = 62.sp, letterSpacing = (-1.5).sp, fontWeight = FontWeight.Medium,
                    color = if (code.severity >= Severity.WARNING) Color(LocalArt.current.of(code.severity)) else MaterialTheme.colorScheme.onSurface,
                )
                if (p != null) Text(" ${fmt.pressureUnit}", Modifier.padding(bottom = 10.dp), fontSize = 18.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            StatusLine(code.severity, fmt.code(code), size = 16)
        }
        val window = TrendArt.window(tire.history)
        Trend(window, TrendArt.range(listOfNotNull(window), listOf(target)), target, fmt.wheel(wheel), Modifier.fillMaxWidth().height(180.dp), showLatest = false)
        val rows = listOf(
            R.string.target to (fmt.pressure(target) + (p?.let { "  (${fmt.delta(it.pressureKpa - target)})" } ?: "")),
            R.string.temperature to (p?.let { fmt.temperature(it.temperatureC) } ?: "–"),
            R.string.battery to (p?.batteryPercent?.let { "$it%" } ?: "–"),
            R.string.last_reading to (if (p != null) fmt.ago(tire.lastSeen, now) else "–"),
        )
        Rows(rows) { (label, value) ->
            Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), Arrangement.SpaceBetween) {
                Text(stringResource(label), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 15.sp)
                Text(value, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            }
        }
    }
}
