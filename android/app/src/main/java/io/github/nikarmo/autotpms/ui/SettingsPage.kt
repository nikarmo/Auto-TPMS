package io.github.nikarmo.autotpms.ui

import android.graphics.RectF
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.nikarmo.autotpms.KPA_PER_PSI
import io.github.nikarmo.autotpms.MonitorService
import io.github.nikarmo.autotpms.R
import io.github.nikarmo.autotpms.core.*
import io.github.nikarmo.autotpms.data.AppState
import io.github.nikarmo.autotpms.data.Repo
import io.github.nikarmo.autotpms.draw.VehicleArt
import kotlin.math.roundToInt

@Composable
fun SettingsPage(s: AppState) {
    val c = s.config
    val fmt = LocalFormatter.current
    val context = LocalContext.current
    val set = Repo::updateConfig
    // One tap is the smallest step people quote in the chosen unit.
    val step = when (c.pressureUnit) {
        PressureUnit.BAR -> 5.0
        PressureUnit.PSI -> KPA_PER_PSI
        PressureUnit.KPA -> 5.0
    }
    fun bump(kpa: Double, by: Int, range: ClosedFloatingPointRange<Double>) =
        (((kpa / step).roundToInt() + by) * step).coerceIn(range)

    Page(stringResource(R.string.tab_settings)) {
        val several = s.others.isNotEmpty()
        Section(stringResource(if (several) R.string.vehicles else R.string.set_vehicle)) {
            if (several) Choice(s.vehicles.map { it.id to fmt.vehicle(it.config) }, s.vehicleId, Repo::selectVehicle)
            TextField(
                c.vehicleName, { name -> set { it.copy(vehicleName = name.take(30)) } }, Modifier.fillMaxWidth(),
                label = { Text(stringResource(R.string.set_name)) }, singleLine = true, shape = RoundedCornerShape(20.dp),
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = softFill, unfocusedContainerColor = softFill,
                    focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
                ),
            )
            Choice(
                listOf(VehicleType.CAR to stringResource(R.string.set_car), VehicleType.MOTORCYCLE to stringResource(R.string.set_moto)), c.vehicleType,
            ) { v -> set { it.copy(vehicleType = v) } }
            if (c.vehicleType == VehicleType.CAR) Toggle(R.string.set_spare, null, c.includeSpare) { v -> set { it.copy(includeSpare = v) } }
            VehicleButtons(s)
        }
        val pressures = stringResource(R.string.set_pressures)
        Section(if (several) "$pressures · ${fmt.vehicle(c)}" else pressures, stringResource(R.string.set_pressures_hint)) {
            val range = 100.0..900.0
            Stepper(stringResource(R.string.set_front), fmt.pressure(c.frontTargetKpa)) { d -> set { it.copy(frontTargetKpa = bump(it.frontTargetKpa, d, range)) } }
            Stepper(stringResource(R.string.set_rear), fmt.pressure(c.rearTargetKpa)) { d -> set { it.copy(rearTargetKpa = bump(it.rearTargetKpa, d, range)) } }
            if (Wheel.SPARE in c.wheels) {
                Stepper(stringResource(R.string.wheel_spare), fmt.pressure(c.spareTargetKpa)) { d -> set { it.copy(spareTargetKpa = bump(it.spareTargetKpa, d, range)) } }
            }
        }
        Section(stringResource(R.string.set_alerts), if (several) stringResource(R.string.set_alerts_shared) else null) {
            Stepper(stringResource(R.string.set_low), fmt.pressure(c.lowOffsetKpa)) { d ->
                set { it.copy(lowOffsetKpa = bump(it.lowOffsetKpa, d, 10.0..it.criticalOffsetKpa - step)) }
            }
            Stepper(stringResource(R.string.set_critical), fmt.pressure(c.criticalOffsetKpa)) { d ->
                set { it.copy(criticalOffsetKpa = bump(it.criticalOffsetKpa, d, it.lowOffsetKpa + step..200.0)) }
            }
            Stepper(stringResource(R.string.set_high), fmt.pressure(c.highOffsetKpa)) { d -> set { it.copy(highOffsetKpa = bump(it.highOffsetKpa, d, 20.0..200.0)) } }
            Stepper(stringResource(R.string.set_leak), fmt.pressure(c.leakKpaPerMin)) { d -> set { it.copy(leakKpaPerMin = bump(it.leakKpaPerMin, d, 5.0..60.0)) } }
            Stepper(stringResource(R.string.set_temp), fmt.temperature(c.highTempC)) { d -> set { it.copy(highTempC = (it.highTempC + d * 5).coerceIn(40.0, 110.0)) } }
            Toggle(R.string.set_sound, null, c.soundAlerts) { v -> set { it.copy(soundAlerts = v) } }
            Toggle(R.string.set_background, R.string.set_background_hint, c.backgroundMonitoring) { v ->
                set { it.copy(backgroundMonitoring = v) }
                MonitorService.sync(context)
            }
        }
        Section(stringResource(R.string.set_units)) {
            Choice(listOf(PressureUnit.BAR to "bar", PressureUnit.PSI to "psi", PressureUnit.KPA to "kPa"), c.pressureUnit) { v -> set { it.copy(pressureUnit = v) } }
            Choice(listOf(TemperatureUnit.C to "°C", TemperatureUnit.F to "°F"), c.temperatureUnit) { v -> set { it.copy(temperatureUnit = v) } }
        }
        Section(stringResource(R.string.set_look)) {
            Choice(
                listOf(
                    ThemeMode.SYSTEM to stringResource(R.string.theme_system), ThemeMode.DARK to stringResource(R.string.theme_dark),
                    ThemeMode.LIGHT to stringResource(R.string.theme_light),
                ), c.theme,
            ) { v -> set { it.copy(theme = v) } }
            Choice(
                listOf(
                    Accent.SKY to stringResource(R.string.accent_sky), Accent.SAGE to stringResource(R.string.accent_sage),
                    Accent.AMBER to stringResource(R.string.accent_amber), Accent.VIOLET to stringResource(R.string.accent_violet),
                    Accent.DYNAMIC to stringResource(R.string.accent_dynamic),
                ), c.accent,
            ) { v -> set { it.copy(accent = v) } }
            if (c.vehicleType == VehicleType.CAR) BodyCover(c.bodyCover) { v -> set { it.copy(bodyCover = v) } }
        }
        // Together, because their buttons look like one group.
        Column {
            UpdateSettings()
            val wide = Modifier.fillMaxWidth().padding(horizontal = 12.dp)
            if (s.demo == null) SoftButton(stringResource(R.string.try_demo), wide, R.drawable.ic_play) { Repo.setDemo(DemoScenario.NORMAL) }
            else SoftButton(stringResource(R.string.demo_exit), wide) { Repo.setDemo(null) }
        }
    }
}

/** Add one, or remove the one on screen. */
@Composable
private fun VehicleButtons(s: AppState) {
    val context = LocalContext.current
    var removing by remember { mutableStateOf(false) }
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        if (s.vehicles.size < Repo.MAX_VEHICLES) {
            val name = stringResource(R.string.vehicle_n, s.vehicles.maxOf { it.id } + 1)
            SoftButton(stringResource(R.string.vehicle_add), Modifier.weight(1f)) { Repo.addVehicle(name) }
        }
        if (s.others.isNotEmpty()) SoftButton(stringResource(R.string.vehicle_remove), Modifier.weight(1f)) { removing = true }
    }
    if (removing) AlertDialog(
        onDismissRequest = { removing = false },
        title = { Text(stringResource(R.string.vehicle_remove_title, LocalFormatter.current.vehicle(s.config))) },
        text = { Text(stringResource(R.string.vehicle_remove_text)) },
        confirmButton = {
            TextButton({
                removing = false
                Repo.removeVehicle()
                MonitorService.sync(context)
            }) { Text(stringResource(R.string.unassign)) }
        },
        dismissButton = { TextButton({ removing = false }) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun Toggle(title: Int, hint: Int?, on: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().toggleable(on, role = Role.Switch, onValueChange = onChange).heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(stringResource(title), fontSize = 16.sp)
            if (hint != null) Text(stringResource(hint), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(
            on, null,
            colors = SwitchDefaults.colors(
                checkedThumbColor = MaterialTheme.colorScheme.primary, checkedTrackColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.28f),
                uncheckedThumbColor = MaterialTheme.colorScheme.onSurfaceVariant, uncheckedTrackColor = softFill, uncheckedBorderColor = Color.Transparent,
            ),
        )
    }
}

/** How much of a lit tire the bodywork hides, next to a car that shows it. The slider runs level with the middle of the car. */
@Composable
private fun BodyCover(percent: Int, onChange: (Int) -> Unit) {
    val label = stringResource(R.string.set_cover)
    val art = LocalArt.current
    val primary = MaterialTheme.colorScheme.primary
    Row(Modifier.fillMaxWidth().padding(top = 8.dp), Arrangement.spacedBy(20.dp), Alignment.CenterVertically) {
        // One line above the slider and one below, as tall as each other.
        Column(Modifier.weight(1f)) {
            Row(Modifier.heightIn(min = 24.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(label, Modifier.weight(1f).padding(end = 8.dp), fontSize = 16.sp, lineHeight = 20.sp)
                Text("$percent%", fontSize = 16.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium, maxLines = 1)
            }
            Slider(
                percent.toFloat(), { onChange((it / 5).roundToInt() * 5) }, Modifier.height(48.dp).semantics { contentDescription = label },
                valueRange = 0f..100f, steps = 19,
                colors = SliderDefaults.colors(
                    thumbColor = primary, activeTrackColor = primary, inactiveTrackColor = softFill,
                    activeTickColor = Color.Transparent, inactiveTickColor = Color.Transparent,
                ),
            )
            Box(Modifier.heightIn(min = 24.dp), Alignment.CenterStart) {
                Text(stringResource(R.string.set_cover_hint), fontSize = 13.sp, lineHeight = 18.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Canvas(Modifier.size(56.dp, 100.dp)) {
            val lit = mapOf(Wheel.FR to Severity.CRITICAL)
            val bounds = RectF(0f, 0f, size.width, size.height)
            drawIntoCanvas {
                VehicleArt.glow(it.nativeCanvas, bounds, VehicleType.CAR, lit, art, 72.dp.toPx())
                VehicleArt.draw(it.nativeCanvas, bounds, VehicleType.CAR, lit, art)
            }
        }
    }
}

@Composable
private fun Stepper(label: String, value: String, onStep: (Int) -> Unit) {
    val less = "${stringResource(R.string.decrease)}: $label"
    val more = "${stringResource(R.string.increase)}: $label"
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f).padding(end = 8.dp), fontSize = 16.sp, lineHeight = 20.sp)
        FilledTonalIconButton({ onStep(-1) }, Modifier.size(48.dp).semantics { contentDescription = less }, shape = CircleShape, colors = stepperColors()) { Text("−", fontSize = 20.sp) }
        Text(value, Modifier.width(88.dp), fontSize = 18.sp, letterSpacing = (-0.3).sp, textAlign = TextAlign.Center, fontWeight = FontWeight.Medium, maxLines = 1)
        FilledTonalIconButton({ onStep(1) }, Modifier.size(48.dp).semantics { contentDescription = more }, shape = CircleShape, colors = stepperColors()) { Text("+", fontSize = 20.sp) }
    }
}

@Composable
private fun stepperColors() = IconButtonDefaults.filledTonalIconButtonColors(
    softFill, MaterialTheme.colorScheme.onSurface,
)
