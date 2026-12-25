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
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.nikarmo.autotpms.R
import io.github.nikarmo.autotpms.core.Sample
import io.github.nikarmo.autotpms.core.Severity
import io.github.nikarmo.autotpms.draw.TrendArt
import java.text.DateFormat
import java.util.Date
import kotlin.math.abs
import kotlin.math.min

/** Scrolling page with a tall One UI style heading that leaves content within thumb reach. */
@Composable
fun Page(
    title: String, onTitle: Modifier? = null, beside: (@Composable RowScope.() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        Modifier.fillMaxSize().nightPage().verticalScroll(rememberScrollState())
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(Modifier.widthIn(max = 840.dp).fillMaxWidth().padding(horizontal = 14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            // Always as tall, whatever the title, so that the vehicle does not move between the pages.
            val height = with(LocalDensity.current) { 32.sp.toDp() } * 1.25f
            Row(
                Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 20.dp, bottom = 8.dp).height(height),
                Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
            ) {
                Row(Modifier.weight(1f).wrapContentWidth(Alignment.Start).then(onTitle ?: Modifier), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        title, Modifier.weight(1f, fill = false), style = MaterialTheme.typography.headlineLarge, maxLines = 1,
                        overflow = TextOverflow.Ellipsis, autoSize = TextAutoSize.StepBased(18.sp, 32.sp, 1.sp),
                    )
                    if (onTitle != null) Icon(painterResource(R.drawable.ic_expand), null, Modifier.padding(start = 4.dp, end = 6.dp).size(28.dp))
                }
                if (beside != null) Row(Modifier.widthIn(max = 180.dp).wrapContentHeight(unbounded = true)) { beside() }
            }
            content()
            // Clear of the tab bar.
            Spacer(Modifier.height(132.dp).navigationBarsPadding())
        }
    }
}

/** Between the items of a section and between the pills of a choice, so that choices in a row look like one grid. */
private val GAP = 10.dp

/** Room around a group, the same for all, so that every title keeps the same distance from what is above it. */
fun Modifier.group() = fillMaxWidth().padding(horizontal = 12.dp).padding(top = 10.dp, bottom = GAP)

/** A titled group that sits straight on the page. [action] goes opposite the title. */
@Composable
fun Section(
    title: String, hint: String? = null, action: (@Composable () -> Unit)? = null, content: @Composable ColumnScope.() -> Unit,
) {
    Column(Modifier.group(), verticalArrangement = Arrangement.spacedBy(GAP)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                if (hint != null) Text(hint, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp, lineHeight = 18.sp)
            }
            // Lines the label of a text button up with the edge of the content.
            if (action != null) Box(Modifier.offset(x = 12.dp)) { action() }
        }
        content()
    }
}

/** Rows parted by hairlines. */
@Composable
fun <T> Rows(items: List<T>, row: @Composable (T) -> Unit) {
    Column {
        items.forEachIndexed { i, item ->
            if (i > 0) HorizontalDivider(color = softFill)
            Box(Modifier.padding(vertical = 8.dp)) { row(item) }
        }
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
        Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(softFill)
            .padding(start = 18.dp, end = 8.dp, top = 8.dp, bottom = 8.dp).heightIn(min = 40.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, Modifier.weight(1f), fontSize = 14.sp)
        if (action != null) TextButton(onAction) { Text(action) }
    }
}

@Composable
fun SoftButton(text: String, modifier: Modifier = Modifier, icon: Int? = null, accent: Boolean = false, enabled: Boolean = true, onClick: () -> Unit) {
    val primary = MaterialTheme.colorScheme.primary
    FilledTonalButton(
        onClick, modifier.heightIn(min = 48.dp), enabled = enabled, shape = CircleShape,
        colors = if (accent) ButtonDefaults.filledTonalButtonColors(primary.copy(alpha = 0.18f), primary)
        else ButtonDefaults.filledTonalButtonColors(softFill, MaterialTheme.colorScheme.onSurface),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
    ) {
        if (icon != null) {
            Icon(painterResource(icon), null, Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(text, textAlign = TextAlign.Center, fontSize = 14.sp)
    }
}

/** Pill-shaped single choice in equal columns, as many as the longest label leaves room for. */
@Composable
fun <T> Choice(options: List<Pair<T, String>>, selected: T?, onSelect: (T) -> Unit) {
    val inset = 6.dp
    val bold = LocalTextStyle.current.merge(
        TextStyle(fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, lineBreak = LineBreak.Heading),
    )
    val measurer = rememberTextMeasurer()
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val widest = with(LocalDensity.current) { options.maxOf { measurer.measure(it.second, bold).size.width }.toDp() } + inset * 2
        // Four go two by two rather than three and one. Longer labels than half the width wrap.
        val most = min(options.size, if (options.size == 4) 2 else 3)
        val columns = ((maxWidth + GAP) / (widest + GAP)).toInt().coerceIn(min(2, most), most)
        Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(GAP)) {
            options.chunked(columns).forEach { row ->
                Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(GAP)) {
                    row.forEach { (value, label) ->
                        val on = value == selected
                        Box(
                            Modifier.weight(1f).fillMaxHeight().clip(CircleShape)
                                .background(if (on) MaterialTheme.colorScheme.primary.copy(alpha = 0.2f) else softFill)
                                .selectable(on, role = Role.RadioButton) { onSelect(value) }
                                .heightIn(min = 44.dp).padding(horizontal = inset, vertical = 4.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                label, style = if (on) bold else bold.copy(fontWeight = FontWeight.Medium),
                                color = if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

/** Pressure trend. Tap, or hold and drag, to read a single point. */
@Composable
fun Trend(
    window: TrendArt.Window?, range: ClosedFloatingPointRange<Double>, target: Double, name: String,
    modifier: Modifier = Modifier, showLatest: Boolean = true,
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
        Row(Modifier.fillMaxWidth().padding(bottom = 4.dp).heightIn(min = 34.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            if (selected == null) Text(if (showLatest) fmt.pressureValue(shown.kpa) else "", fontSize = 26.sp, lineHeight = 30.sp, letterSpacing = (-0.6).sp, fontWeight = FontWeight.Medium, maxLines = 1)
            else Text("${fmt.pressureValue(shown.kpa)} · ${fmt.temperature(shown.tempC)} · $time", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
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
