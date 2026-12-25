package io.github.nikarmo.autotpms.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.nikarmo.autotpms.R
import io.github.nikarmo.autotpms.data.AppState

enum class Tab(val label: Int, val icon: Int) {
    MONITOR(R.string.tab_monitor, R.drawable.ic_gauge),
    SENSORS(R.string.tab_sensors, R.drawable.ic_sensor),
    HISTORY(R.string.tab_history, R.drawable.ic_history),
    SETTINGS(R.string.tab_settings, R.drawable.ic_settings),
}

@Composable
fun Root(s: AppState, now: Long, initialTab: Tab = Tab.MONITOR) {
    var tab by rememberSaveable { mutableStateOf(initialTab) }
    TpmsTheme(s.config) {
        Surface(color = MaterialTheme.colorScheme.background) {
            Box(Modifier.fillMaxSize()) {
                key(tab) { // each tab starts at its own top
                    when (tab) {
                        Tab.MONITOR -> MonitorPage(s, now) { tab = Tab.SENSORS }
                        Tab.SENSORS -> SensorsPage(s, now)
                        Tab.HISTORY -> HistoryPage(s)
                        Tab.SETTINGS -> SettingsPage(s)
                    }
                }
                TabBar(tab, isDark(s.config), Modifier.align(Alignment.BottomCenter)) { tab = it }
            }
        }
    }
}

/** Floating glass pill over a fade, after One UI 9.5. */
@Composable
private fun TabBar(tab: Tab, dark: Boolean, modifier: Modifier, onSelect: (Tab) -> Unit) {
    val background = MaterialTheme.colorScheme.background
    Box(
        modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(background.copy(alpha = 0f), background)))
            .navigationBarsPadding().padding(top = 28.dp, bottom = 14.dp, start = 16.dp, end = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        val glass = if (dark) Color(0xE6262B36) else Color(0xEBFFFFFF)
        val edge = if (dark) listOf(Color(0x40FFFFFF), Color(0x0DFFFFFF)) else listOf(Color.White, Color(0x14000000))
        Row(
            Modifier.widthIn(max = 460.dp).fillMaxWidth().shadow(14.dp, CircleShape).clip(CircleShape).background(glass)
                .border(1.dp, Brush.verticalGradient(edge), CircleShape).padding(5.dp).selectableGroup(),
        ) {
            Tab.entries.forEach { t ->
                val on = t == tab
                val color = if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                Column(
                    Modifier.weight(1f).clip(CircleShape)
                        .background(if (on) MaterialTheme.colorScheme.primary.copy(alpha = 0.16f) else Color.Transparent)
                        .selectable(on, role = Role.Tab) { onSelect(t) }.padding(vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icon(painterResource(t.icon), null, Modifier.size(24.dp), tint = color)
                    Text(stringResource(t.label), color = color, fontSize = 11.sp, lineHeight = 14.sp, maxLines = 1, fontWeight = if (on) FontWeight.Bold else FontWeight.Medium)
                }
            }
        }
    }
}
