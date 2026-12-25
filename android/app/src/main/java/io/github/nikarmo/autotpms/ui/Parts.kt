package io.github.nikarmo.autotpms.ui

import android.graphics.RectF
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.nikarmo.autotpms.R
import io.github.nikarmo.autotpms.core.Sample
import io.github.nikarmo.autotpms.core.Severity
import io.github.nikarmo.autotpms.draw.TrendArt
import java.text.DateFormat
import java.util.Date
import kotlin.math.abs

/** Scrolling page with a tall One UI style heading that leaves content within thumb reach. */
@Composable
fun Page(title: String, subtitle: String? = null, content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(Modifier.widthIn(max = 840.dp).fillMaxWidth().padding(horizontal = 14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.padding(start = 12.dp, end = 12.dp, top = 44.dp, bottom = 10.dp)) {
                Text(title, style = MaterialTheme.typography.headlineLarge)
                if (subtitle != null) Text(subtitle, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 15.sp)
            }
            content()
            Spacer(Modifier.height(116.dp).navigationBarsPadding())
        }
    }
}

@Composable
fun Section(title: String? = null, hint: String? = null, content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(MaterialTheme.colorScheme.surfaceContainer).padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        if (title != null) Column {
            Text(title, style = MaterialTheme.typography.titleMedium)
            if (hint != null) Text(hint, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp, lineHeight = 18.sp)
        }
        content()
    }
}

/** Status is always icon + words + colour. */
@Composable
fun StatusLine(severity: Severity, text: String, modifier: Modifier = Modifier, size: Int = 13) {
    val color = Color(LocalArt.current.of(severity))
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        val icon = when (severity) {
            Severity.OK -> R.drawable.ic_check
            Severity.UNKNOWN -> R.drawable.ic_sensor
            else -> R.drawable.ic_warning
        }
        Icon(painterResource(icon), null, Modifier.size((size + 3).dp), tint = color)
        Text(text, color = color, fontSize = size.sp, lineHeight = (size + 3).sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
fun Notice(text: String, action: String?, onAction: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f))
            .padding(start = 18.dp, end = 8.dp, top = 8.dp, bottom = 8.dp).heightIn(min = 40.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, Modifier.weight(1f), fontSize = 14.sp)
        if (action != null) TextButton(onAction) { Text(action) }
    }
}

@Composable
fun SoftButton(text: String, modifier: Modifier = Modifier, icon: Int? = null, onClick: () -> Unit) {
    FilledTonalButton(
        onClick, modifier.heightIn(min = 48.dp), shape = CircleShape,
        colors = ButtonDefaults.filledTonalButtonColors(MaterialTheme.colorScheme.surfaceContainerHigh, MaterialTheme.colorScheme.onSurface),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
    ) {
        if (icon != null) {
            Icon(painterResource(icon), null, Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(text, textAlign = TextAlign.Center, fontSize = 14.sp)
    }
}

/** Pill-shaped single choice. Wraps when the labels do not fit. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun <T> Choice(options: List<Pair<T, String>>, selected: T?, onSelect: (T) -> Unit) {
    FlowRow(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { (value, label) ->
            val on = value == selected
            Box(
                Modifier.clip(CircleShape)
                    .background(if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh)
                    .selectable(on, role = Role.RadioButton) { onSelect(value) }
                    .heightIn(min = 44.dp).padding(horizontal = 17.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    label, fontSize = 14.sp, fontWeight = FontWeight.Medium,
                    color = if (on) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                )
            }
        }
    }
}

/** Pressure trend. Tap, or hold and drag, to read a single point. */
@Composable
fun Trend(
    window: TrendArt.Window?, range: ClosedFloatingPointRange<Double>, target: Double, name: String,
    modifier: Modifier = Modifier,
) {
    val fmt = LocalFormatter.current
    val art = LocalArt.current
    if (window == null) {
        Box(modifier, contentAlignment = Alignment.Center) {
            Text(stringResource(R.string.no_history), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
        }
        return
    }
    var selected by remember { mutableStateOf<Sample?>(null) }
    val current by rememberUpdatedState(window)
    val shown = selected ?: window.samples.last()
    val time = DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(shown.time))
    val description = "$name: ${fmt.pressure(shown.kpa)}, $time"
    Column(modifier) {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
            Text(
                if (selected == null) fmt.pressure(shown.kpa) else "${fmt.pressureValue(shown.kpa)} · ${fmt.temperature(shown.tempC)} · $time",
                fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1,
            )
            // Names the dashed reference line.
            if (selected == null) Text("┄ ${fmt.pressure(target)}", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
        Canvas(
            Modifier.fillMaxSize().semantics { contentDescription = description }
                .pointerInput(Unit) {
                    fun pick(x: Float) {
                        val t = current.from + (x / size.width * (current.to - current.from)).toLong()
                        selected = current.samples.minBy { abs(it.time - t) }
                    }
                    detectTapGestures { if (selected == null) pick(it.x) else selected = null }
                }
                .pointerInput(Unit) {
                    detectDragGesturesAfterLongPress(onDragEnd = { selected = null }, onDragCancel = { selected = null }) { change, _ ->
                        val t = current.from + (change.position.x / size.width * (current.to - current.from)).toLong()
                        selected = current.samples.minBy { abs(it.time - t) }
                    }
                }
        ) {
            drawIntoCanvas {
                TrendArt.draw(it.nativeCanvas, RectF(0f, 0f, size.width, size.height), window, range, target, art, density, selected)
            }
        }
    }
}
