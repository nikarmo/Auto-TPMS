package io.github.nikarmo.autotpms.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.nikarmo.autotpms.R
import io.github.nikarmo.autotpms.core.Severity
import io.github.nikarmo.autotpms.data.AppState
import io.github.nikarmo.autotpms.data.Repo

/** Title of a page about one vehicle. With more than one it names the vehicle and leads to the others. */
@Composable
fun VehiclePage(s: AppState, title: String? = null, content: @Composable ColumnScope.() -> Unit) {
    var choosing by remember { mutableStateOf(false) }
    val name = LocalFormatter.current.vehicle(s.config)
    val several = s.others.isNotEmpty()
    val choose = Modifier.clip(CircleShape).clickable(onClickLabel = stringResource(R.string.vehicle_choose), role = Role.Button) { choosing = true }
    Page(
        title ?: name,
        onTitle = if (several && title == null) choose else null,
        beside = if (several && title != null) {
            {
                Row(choose.background(softFill).padding(start = 14.dp, end = 8.dp, top = 7.dp, bottom = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(name, Modifier.weight(1f, fill = false), fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Icon(painterResource(R.drawable.ic_expand), null, Modifier.size(18.dp))
                }
            }
        } else null,
        content = content,
    )
    if (choosing) VehicleSheet(s) { choosing = false }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun VehicleSheet(s: AppState, onClose: () -> Unit) {
    ModalBottomSheet(
        onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp), containerColor = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        VehicleList(s, Repo.clock()) {
            Repo.selectVehicle(it)
            onClose()
        }
    }
}

/** Every vehicle with its worst fault, or when it was last heard. */
@Composable
fun VehicleList(s: AppState, now: Long, onSelect: (Int) -> Unit) {
    val fmt = LocalFormatter.current
    Column(Modifier.padding(start = 12.dp, end = 12.dp, bottom = 28.dp).selectableGroup()) {
        Text(stringResource(R.string.vehicles), Modifier.padding(start = 12.dp, bottom = 10.dp), style = MaterialTheme.typography.titleMedium)
        s.vehicles.forEach { v ->
            val on = v.id == s.vehicleId
            val state = fmt.status(v, now)
            val primary = MaterialTheme.colorScheme.primary
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(if (on) primary.copy(alpha = 0.16f) else Color.Transparent)
                    .selectable(on, role = Role.RadioButton) { onSelect(v.id) }.padding(horizontal = 12.dp, vertical = 11.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(painterResource(R.drawable.ic_vehicle), null, Modifier.size(26.dp), tint = if (on) primary else MaterialTheme.colorScheme.onSurfaceVariant)
                Column(Modifier.weight(1f)) {
                    Text(fmt.vehicle(v.config), fontSize = 17.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        state.title, fontSize = 13.sp, lineHeight = 18.sp,
                        color = if (state.severity >= Severity.WARNING) Color(LocalArt.current.of(state.severity)) else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (on) Icon(painterResource(R.drawable.ic_check), null, Modifier.size(22.dp), tint = primary)
            }
        }
    }
}

/** The sensors of another vehicle come in while this one is silent. */
@Composable
fun OtherVehicleNotice(s: AppState, now: Long) {
    val heard = s.heardInstead(now) ?: return
    Notice(stringResource(R.string.heard_other, LocalFormatter.current.vehicle(heard.config)), stringResource(R.string.vehicle_switch)) { Repo.selectVehicle(heard.id) }
}
