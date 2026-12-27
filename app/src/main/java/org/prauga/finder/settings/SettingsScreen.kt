// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.finder.settings

import android.Manifest
import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.prauga.pvot.designsystem.components.PvotCard
import com.prauga.pvot.designsystem.components.PvotDialog
import com.prauga.pvot.designsystem.components.PvotDialogAction
import com.prauga.pvot.designsystem.components.PvotDialogActionStyle
import com.prauga.pvot.designsystem.components.PvotSegmentedControl
import com.prauga.pvot.designsystem.components.PvotSubScreen
import com.prauga.pvot.designsystem.components.list.PvotListGroup
import com.prauga.pvot.designsystem.components.list.PvotListRow
import com.prauga.pvot.designsystem.components.list.PvotPreferenceRow
import com.prauga.pvot.designsystem.components.list.PvotSwitchRow
import com.prauga.pvot.designsystem.theme.PvotSpacing
import kotlin.time.Duration.Companion.milliseconds
import org.prauga.finder.BuildConfig
import org.prauga.finder.R
import org.prauga.finder.adapterLabel
import org.prauga.finder.bluetooth.AdapterState
import org.prauga.finder.bluetooth.BluetoothPermissions
import org.prauga.finder.common.hasPermissions
import org.prauga.finder.common.rememberPermissionRequest
import org.prauga.finder.peers.NameDialog

private const val FORGET_SHORT_MILLIS = 10_000L
private const val FORGET_MEDIUM_MILLIS = 30_000L
private const val FORGET_LONG_MILLIS = 60_000L
private val timeoutOptions = listOf(FORGET_SHORT_MILLIS, FORGET_MEDIUM_MILLIS, FORGET_LONG_MILLIS)
private val LOCATION =
    arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
private val NOTIFICATIONS = arrayOf(Manifest.permission.POST_NOTIFICATIONS)
private const val PRIVACY_URL = "https://github.com/PVOT-OSS/PvotSeek/blob/main/PrivacyPolicy.md"
private const val SOURCE_URL = "https://github.com/PVOT-OSS/PvotSeek"
private const val LICENCE_URL = "https://www.gnu.org/licenses/agpl-3.0.html"

@Composable
fun SettingsScreen(
    state: SettingsUiState,
    onEvent: (SettingsEvent) -> Unit,
    onOpenBoards: () -> Unit,
    onOpenDiagnostics: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var disclosureThen by remember { mutableStateOf<(() -> Unit)?>(null) }
    var renaming by rememberSaveable { mutableStateOf(false) }
    var resetting by rememberSaveable { mutableStateOf(false) }
    var enableReportsAfterLocation by rememberSaveable { mutableStateOf(false) }
    val access =
        rememberAccess(onEvent) { granted ->
            if (granted && enableReportsAfterLocation) onEvent(SettingsEvent.SetReportsOnline(true))
            enableReportsAfterLocation = false
        }

    PvotSubScreen(stringResource(R.string.settings), onBack, modifier) {
        item {
            AccessGroup(state.bluetooth, state.nearbyAllowed, access) {
                disclosureThen = access.askLocation
            }
        }
        item { FindingGroup(state.findable, onEvent) }
        item { ForgetAfterCard(state.timeoutMillis, onEvent) }
        item {
            OnlineGroup(
                state = state,
                onReportsOnline = { on ->
                    if (on && !access.location) {
                        enableReportsAfterLocation = true
                        disclosureThen = access.askLocation
                    } else {
                        onEvent(SettingsEvent.SetReportsOnline(on))
                    }
                },
                onOpenBoards = onOpenBoards,
            )
        }
        item { ThisPhoneGroup(state.phoneName, { renaming = true }, { resetting = true }) }
        item { AboutGroup(onOpenDiagnostics) }
    }

    LocationDisclosure(
        visible = disclosureThen != null,
        onContinue = {
            val next = disclosureThen
            disclosureThen = null
            next?.invoke()
        },
        onDismiss = {
            disclosureThen = null
            enableReportsAfterLocation = false
        },
    )
    ThisPhoneDialogs(
        phoneName = state.phoneName,
        renaming = renaming,
        resetting = resetting,
        onEvent = onEvent,
        onCloseRename = { renaming = false },
        onCloseReset = { resetting = false },
    )
}

/** Which optional permissions are granted, kept current on every resume, and how to ask. */
private class Access(
    val location: Boolean,
    val notifications: Boolean,
    val askNearby: () -> Unit,
    val askNotifications: () -> Unit,
    val askLocation: () -> Unit,
)

@Composable
private fun rememberAccess(
    onEvent: (SettingsEvent) -> Unit,
    onLocationResult: (Boolean) -> Unit,
): Access {
    val context = LocalContext.current
    var locationAllowed by remember { mutableStateOf(context.hasPermissions(LOCATION)) }
    var notificationsAllowed by remember {
        mutableStateOf(NotificationManagerCompat.from(context).areNotificationsEnabled())
    }
    LifecycleResumeEffect(Unit) {
        locationAllowed = context.hasPermissions(LOCATION)
        notificationsAllowed = NotificationManagerCompat.from(context).areNotificationsEnabled()
        onEvent(SettingsEvent.PermissionsChanged)
        onPauseOrDispose {}
    }
    val askNearby =
        rememberPermissionRequest(BluetoothPermissions.REQUIRED) {
            onEvent(SettingsEvent.PermissionsChanged)
        }
    val askNotifications =
        rememberPermissionRequest(NOTIFICATIONS) {
            notificationsAllowed = NotificationManagerCompat.from(context).areNotificationsEnabled()
        }
    val askLocation =
        rememberPermissionRequest(LOCATION) { granted ->
            locationAllowed = context.hasPermissions(LOCATION)
            onLocationResult(granted)
        }
    return Access(locationAllowed, notificationsAllowed, askNearby, askNotifications, askLocation)
}

@Composable
private fun AccessGroup(
    bluetooth: AdapterState,
    nearbyAllowed: Boolean,
    access: Access,
    onAskLocation: () -> Unit,
) {
    val activity = LocalActivity.current
    PvotListGroup(title = stringResource(R.string.settings_access)) {
        item {
            PvotPreferenceRow(
                title = stringResource(R.string.bluetooth),
                value = adapterLabel(bluetooth),
                showChevron = bluetooth == AdapterState.OFF,
                enabled = bluetooth != AdapterState.UNAVAILABLE,
                onClick = { activity?.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) },
            )
        }
        item {
            AccessRow(
                title = stringResource(R.string.permission_nearby),
                granted = nearbyAllowed,
                summary = stringResource(R.string.permission_summary),
                onAsk = access.askNearby,
            )
        }
        item {
            AccessRow(
                title = stringResource(R.string.notifications),
                granted = access.notifications,
                summary = stringResource(R.string.notifications_summary),
                onAsk = access.askNotifications,
            )
        }
        item {
            AccessRow(
                title = stringResource(R.string.location),
                granted = access.location,
                summary = stringResource(R.string.location_summary),
                optional = true,
                onAsk = onAskLocation,
            )
        }
    }
}

@Composable
private fun FindingGroup(findable: Boolean, onEvent: (SettingsEvent) -> Unit) {
    PvotListGroup(title = stringResource(R.string.settings_finding)) {
        item {
            PvotSwitchRow(
                title = stringResource(R.string.home_findable),
                checked = findable,
                onCheckedChange = { onEvent(SettingsEvent.SetFindable(it)) },
                summary = stringResource(R.string.settings_findable_summary),
            )
        }
    }
}

@Composable
private fun ForgetAfterCard(timeoutMillis: Long, onEvent: (SettingsEvent) -> Unit) {
    PvotCard(Modifier.fillMaxWidth()) {
        Column(
            Modifier.padding(PvotSpacing.L),
            verticalArrangement = Arrangement.spacedBy(PvotSpacing.M),
        ) {
            Text(
                stringResource(R.string.forget_after),
                style = MaterialTheme.typography.titleSmall,
            )
            PvotSegmentedControl(
                options =
                    timeoutOptions.map {
                        stringResource(R.string.seconds_short, it.milliseconds.inWholeSeconds)
                    },
                selectedIndex = timeoutOptions.indexOf(timeoutMillis).coerceAtLeast(0),
                onSelect = { onEvent(SettingsEvent.SetTimeout(timeoutOptions[it])) },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun OnlineGroup(
    state: SettingsUiState,
    onReportsOnline: (Boolean) -> Unit,
    onOpenBoards: () -> Unit,
) {
    PvotListGroup(title = stringResource(R.string.section_online)) {
        item {
            PvotSwitchRow(
                title = stringResource(R.string.report_online),
                checked = state.reportsOnline,
                onCheckedChange = onReportsOnline,
                summary =
                    when {
                        !state.reportsOnline -> stringResource(R.string.report_online_off)
                        !state.findable -> stringResource(R.string.report_online_needs_findable)
                        state.boards == 0 -> stringResource(R.string.report_online_needs_boards)
                        else -> stringResource(R.string.report_online_on)
                    },
            )
        }
        item {
            PvotPreferenceRow(
                title = stringResource(R.string.boards),
                value =
                    if (state.boards == 0) stringResource(R.string.boards_none)
                    else pluralStringResource(R.plurals.boards_count, state.boards, state.boards),
                onClick = onOpenBoards,
            )
        }
    }
}

@Composable
private fun ThisPhoneGroup(phoneName: String, onRename: () -> Unit, onReset: () -> Unit) {
    PvotListGroup(title = stringResource(R.string.section_this_phone)) {
        item {
            PvotPreferenceRow(
                title = stringResource(R.string.name),
                value = phoneName,
                summary = stringResource(R.string.name_summary),
                onClick = onRename,
            )
        }
        item {
            PvotPreferenceRow(
                title = stringResource(R.string.reset),
                summary = stringResource(R.string.reset_summary),
                showChevron = false,
                onClick = onReset,
            )
        }
    }
}

@Composable
private fun AboutGroup(onOpenDiagnostics: () -> Unit) {
    val uriHandler = LocalUriHandler.current
    PvotListGroup(title = stringResource(R.string.settings_about)) {
        item {
            PvotPreferenceRow(
                title = stringResource(R.string.diagnostics),
                onClick = onOpenDiagnostics,
            )
        }
        item {
            PvotPreferenceRow(
                title = stringResource(R.string.privacy_policy),
                onClick = { uriHandler.openUri(PRIVACY_URL) },
            )
        }
        item {
            PvotPreferenceRow(
                title = stringResource(R.string.source_code),
                summary = stringResource(R.string.licence_summary),
                onClick = { uriHandler.openUri(SOURCE_URL) },
            )
        }
        item {
            PvotPreferenceRow(
                title = stringResource(R.string.licence),
                value = stringResource(R.string.licence_name),
                onClick = { uriHandler.openUri(LICENCE_URL) },
            )
        }
        item {
            PvotListRow(
                title = stringResource(R.string.app_version),
                supportingText = BuildConfig.VERSION_NAME,
            )
        }
    }
}

@Composable
private fun ThisPhoneDialogs(
    phoneName: String,
    renaming: Boolean,
    resetting: Boolean,
    onEvent: (SettingsEvent) -> Unit,
    onCloseRename: () -> Unit,
    onCloseReset: () -> Unit,
) {
    NameDialog(
        visible = renaming,
        title = stringResource(R.string.rename_this_phone),
        initial = phoneName,
        onDismiss = onCloseRename,
        onSave = {
            onCloseRename()
            onEvent(SettingsEvent.Rename(it))
        },
    )
    ResetDialog(
        visible = resetting,
        onReset = {
            onCloseReset()
            onEvent(SettingsEvent.Reset)
        },
        onDismiss = onCloseReset,
    )
}

@Composable
private fun ResetDialog(visible: Boolean, onReset: () -> Unit, onDismiss: () -> Unit) {
    PvotDialog(
        visible = visible,
        onDismissRequest = onDismiss,
        title = stringResource(R.string.reset_title),
        message = stringResource(R.string.reset_message),
        destructive = true,
    ) {
        PvotDialogAction(
            stringResource(R.string.reset),
            onReset,
            Modifier.fillMaxWidth(),
            style = PvotDialogActionStyle.Destructive,
        )
        PvotDialogAction(stringResource(R.string.cancel), onDismiss, Modifier.fillMaxWidth())
    }
}

@Composable
private fun AccessRow(
    title: String,
    granted: Boolean,
    summary: String,
    onAsk: () -> Unit,
    optional: Boolean = false,
) {
    PvotPreferenceRow(
        title = title,
        value =
            stringResource(
                when {
                    granted -> R.string.permission_granted
                    optional -> R.string.location_optional
                    else -> R.string.permission_needed
                }
            ),
        summary = if (granted) null else summary,
        showChevron = !granted,
        onClick = { if (!granted) onAsk() },
    )
}
