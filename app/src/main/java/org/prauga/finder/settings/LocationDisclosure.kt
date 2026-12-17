// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.finder.settings

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.prauga.pvot.designsystem.components.PvotDialog
import com.prauga.pvot.designsystem.components.PvotDialogAction
import com.prauga.pvot.designsystem.components.PvotDialogActionStyle
import org.prauga.finder.R

/** Shown before Android's location prompt: what is shared, with whom, and when. */
@Composable
fun LocationDisclosure(
    visible: Boolean,
    onContinue: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    PvotDialog(
        visible = visible,
        onDismissRequest = onDismiss,
        title = stringResource(R.string.location_disclosure_title),
        modifier = modifier,
        message = stringResource(R.string.location_disclosure_text),
    ) {
        PvotDialogAction(
            stringResource(R.string.location_disclosure_continue),
            onContinue,
            Modifier.fillMaxWidth(),
            style = PvotDialogActionStyle.Primary,
        )
        PvotDialogAction(stringResource(R.string.not_now), onDismiss, Modifier.fillMaxWidth())
    }
}
