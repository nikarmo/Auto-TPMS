package io.github.nikarmo.autotpms.ui

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.nikarmo.autotpms.R
import io.github.nikarmo.autotpms.core.TireState
import io.github.nikarmo.autotpms.data.AppState
import io.github.nikarmo.autotpms.data.Repo
import io.github.nikarmo.autotpms.draw.TrendArt
import java.io.IOException
import java.text.DateFormat
import java.time.Instant
import java.util.Date
import java.util.Locale

/** Canonical units and ISO time, so that spreadsheets do not have to guess. */
fun toCsv(tires: List<TireState>): String = buildString {
    append("time,wheel,pressure_kpa,temperature_c\n")
    tires.flatMap { t -> t.history.map { t.wheel to it } }.sortedBy { it.second.time }.forEach { (w, s) ->
        append(String.format(Locale.ROOT, "%s,%s,%.1f,%.1f\n", Instant.ofEpochMilli(s.time), w, s.kpa, s.tempC))
    }
}

@Composable
fun HistoryPage(s: AppState) {
    val fmt = LocalFormatter.current
    val context = LocalContext.current
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val message = try {
            val out = context.contentResolver.openOutputStream(uri) ?: throw IOException("No stream")
            out.use { it.write(toCsv(Repo.state.value.activeTires).toByteArray()) }
            R.string.exported
        } catch (e: IOException) {
            R.string.export_failed
        }
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
    }
    Page(stringResource(R.string.tab_history)) {
        if (s.demo != null) Notice(stringResource(R.string.demo_active), stringResource(R.string.demo_exit)) { Repo.setDemo(null) }
        Section(stringResource(R.string.trend)) {
            // One small chart per wheel, laid out like the vehicle and sharing one scale.
            val windows = s.activeTires.associate { it.wheel to TrendArt.window(it.history) }
            val range = TrendArt.range(windows.values.filterNotNull(), s.config.wheels.map(s.config::targetKpa))
            s.config.wheels.chunked(2).forEach { pair ->
                Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                    pair.forEach { w ->
                        Column(Modifier.weight(1f)) {
                            Text(fmt.wheel(w), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Trend(windows[w], range, s.config.targetKpa(w), fmt.wheel(w), Modifier.fillMaxWidth().height(140.dp))
                        }
                    }
                }
            }
            if (s.activeTires.any { it.history.isNotEmpty() }) {
                SoftButton(stringResource(R.string.export_csv), Modifier.fillMaxWidth(), R.drawable.ic_share) { export.launch("autotpms.csv") }
            }
        }
        Section(stringResource(R.string.history_alerts)) {
            val time = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)
            s.alerts.forEach { a ->
                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        StatusLine(a.code.severity, "${fmt.wheel(a.wheel)}: ${fmt.code(a.code)}", size = 14)
                        Text(time.format(Date(a.time)), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text("${fmt.pressure(a.kpa)}\n${fmt.temperature(a.tempC)}", fontSize = 13.sp, lineHeight = 18.sp)
                }
            }
            if (s.alerts.isEmpty()) Text(stringResource(R.string.history_none), color = MaterialTheme.colorScheme.onSurfaceVariant)
            else SoftButton(stringResource(R.string.clear), Modifier.fillMaxWidth()) { Repo.clearAlerts() }
        }
    }
}
