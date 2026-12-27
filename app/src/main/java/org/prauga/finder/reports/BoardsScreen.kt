// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.finder.reports

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.prauga.pvot.designsystem.components.PvotCard
import com.prauga.pvot.designsystem.components.PvotSubScreen
import com.prauga.pvot.designsystem.components.button.PvotButton
import com.prauga.pvot.designsystem.components.button.PvotIconButton
import com.prauga.pvot.designsystem.components.list.PvotListGroup
import com.prauga.pvot.designsystem.components.list.PvotListRow
import com.prauga.pvot.designsystem.components.textfield.PvotTextField
import com.prauga.pvot.designsystem.theme.PvotSpacing
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList
import org.prauga.finder.R

/** The notice boards this phone posts to and reads from; none until the user adds one. */
@Composable
fun BoardsScreen(settings: ReportSettings, onBack: () -> Unit, modifier: Modifier = Modifier) {
    val boards by settings.boards.collectAsStateWithLifecycle()
    val chosen = remember(boards) { boards.toImmutableList() }
    val suggestions = remember(boards) { (SUGGESTED_BOARDS - boards.toSet()).toImmutableList() }

    PvotSubScreen(stringResource(R.string.boards), onBack, modifier) {
        item {
            Text(
                stringResource(R.string.boards_intro),
                modifier = Modifier.padding(horizontal = PvotSpacing.XS),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (chosen.isNotEmpty()) {
            item {
                BoardGroup(
                    title = null,
                    boards = chosen,
                    icon = R.drawable.ic_delete,
                    actionLabel = { stringResource(R.string.boards_remove) },
                    onAction = settings::removeBoard,
                )
            }
        }
        if (suggestions.isNotEmpty()) {
            item {
                BoardGroup(
                    title = stringResource(R.string.boards_suggested),
                    boards = suggestions,
                    icon = R.drawable.ic_plus,
                    actionLabel = { stringResource(R.string.boards_add_named, it) },
                    onAction = { settings.addBoard(it) },
                )
            }
        }
        item { AddBoardCard(settings::addBoard) }
    }
}

@Composable
private fun BoardGroup(
    title: String?,
    boards: ImmutableList<String>,
    @DrawableRes icon: Int,
    actionLabel: @Composable (String) -> String,
    onAction: (String) -> Unit,
) {
    PvotListGroup(title = title) {
        boards.forEach { board ->
            item {
                PvotListRow(
                    title = board,
                    trailing = {
                        PvotIconButton(
                            painterResource(icon),
                            actionLabel(board),
                            { onAction(board) },
                        )
                    },
                )
            }
        }
    }
}

/** [onAdd] returns false when the address is not a board address. */
@Composable
private fun AddBoardCard(onAdd: (String) -> Boolean) {
    var text by rememberSaveable { mutableStateOf("") }
    var invalid by rememberSaveable { mutableStateOf(false) }
    val add = {
        if (onAdd(text)) text = "" else invalid = true
    }
    PvotCard(Modifier.fillMaxWidth()) {
        Column(
            Modifier.padding(PvotSpacing.L),
            verticalArrangement = Arrangement.spacedBy(PvotSpacing.M),
        ) {
            PvotTextField(
                value = text,
                onValueChange = {
                    text = it
                    invalid = false
                },
                modifier = Modifier.fillMaxWidth(),
                label = stringResource(R.string.boards_address),
                placeholder = "wss://",
                supportingText = if (invalid) stringResource(R.string.boards_invalid) else null,
                isError = invalid,
                singleLine = true,
                keyboardOptions =
                    KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { if (text.isNotBlank()) add() }),
            )
            PvotButton(
                stringResource(R.string.boards_add),
                add,
                Modifier.fillMaxWidth(),
                enabled = text.isNotBlank(),
            )
        }
    }
}

/** Public boards that stored and returned reports in testing; never added without the user. */
private val SUGGESTED_BOARDS = listOf("wss://relay.primal.net", "wss://relay.damus.io")
