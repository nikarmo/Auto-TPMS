package io.github.nikarmo.autotpms.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.nikarmo.autotpms.BuildConfig
import io.github.nikarmo.autotpms.R
import io.github.nikarmo.autotpms.data.AppUpdateInfo
import io.github.nikarmo.autotpms.data.AppUpdateState
import io.github.nikarmo.autotpms.data.AppUpdater
import io.github.nikarmo.autotpms.data.UpdateStep

@Composable
private fun statusText(state: AppUpdateState): String? = when (state.step) {
    UpdateStep.IDLE -> null
    UpdateStep.CHECKING -> stringResource(R.string.update_checking)
    UpdateStep.UP_TO_DATE -> stringResource(R.string.update_latest)
    UpdateStep.OFFLINE -> stringResource(R.string.update_offline)
    UpdateStep.CHECK_FAILED -> stringResource(R.string.update_page_down)
    UpdateStep.DOWNLOADING -> stringResource(R.string.update_downloading, state.percent)
    UpdateStep.NEEDS_PERMISSION -> stringResource(R.string.update_allow)
    UpdateStep.CONFIRM -> stringResource(R.string.update_confirm)
    UpdateStep.FAILED -> stringResource(R.string.update_failed)
}

/** Shown on the monitor until the new version is installed or postponed. */
@Composable
fun UpdateNotice() {
    val state by AppUpdater.state.collectAsStateWithLifecycle()
    val available = state.available
    if (available == null || !state.showNotice) return
    val context = LocalContext.current
    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(softFill).padding(horizontal = 6.dp, vertical = 4.dp)) {
        Section(stringResource(R.string.update_new, available.versionName), statusText(state)) {
            if (state.mayLeaveAndroidAuto) AndroidAutoHelp(available)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SoftButton(stringResource(R.string.update_now), accent = true, enabled = !state.busy) { AppUpdater.install(context) }
                SoftButton(stringResource(R.string.update_later), enabled = !state.busy) { AppUpdater.dismiss(context) }
            }
        }
    }
}

/** Installed version and a manual check, at the end of the settings. */
@Composable
fun UpdateSettings() {
    val state by AppUpdater.state.collectAsStateWithLifecycle()
    val available = state.available
    val context = LocalContext.current
    val hint = listOfNotNull(
        stringResource(R.string.update_installed, BuildConfig.VERSION_NAME),
        available?.let { stringResource(R.string.update_available, it.versionName) },
        statusText(state),
    ).joinToString("\n")
    Section(stringResource(R.string.updates), hint) {
        if (available != null) {
            if (state.mayLeaveAndroidAuto) AndroidAutoHelp(available)
            SoftButton(stringResource(R.string.update_now), Modifier.fillMaxWidth(), accent = true, enabled = !state.busy) { AppUpdater.install(context) }
        } else {
            SoftButton(stringResource(R.string.update_check), Modifier.fillMaxWidth(), enabled = !state.busy) { AppUpdater.check(context) }
        }
    }
}

/** Two ways to install the new version so that Android Auto keeps showing the app. */
@Composable
private fun AndroidAutoHelp(update: AppUpdateInfo) {
    val context = LocalContext.current
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.update_aa_warning), fontSize = 13.sp, lineHeight = 18.sp, color = Color(LocalArt.current.warning))
        Text(stringResource(R.string.update_aa_phone), fontSize = 13.sp, lineHeight = 18.sp)
        SoftButton(stringResource(R.string.update_aa_download), Modifier.fillMaxWidth()) {
            // The browser saves it in Downloads, where AAEnabler can open it.
            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(update.apkUrl))) }
        }
        Text(stringResource(R.string.update_aa_computer), fontSize = 13.sp, lineHeight = 18.sp)
        SelectionContainer {
            Text(
                "adb install -r -i com.android.vending ${update.apkUrl.substringAfterLast('/')}",
                fontSize = 12.sp, lineHeight = 17.sp, fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
