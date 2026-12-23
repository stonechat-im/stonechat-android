/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.impl.newchat

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldDecorator
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import ca.gureet.stonechat.features.networks.impl.R
import ca.gureet.stonechat.features.networks.impl.ui.stonechatTestTag
import io.element.android.compound.theme.ElementTheme
import io.element.android.compound.tokens.generated.CompoundIcons
import io.element.android.libraries.designsystem.components.ProgressDialog
import io.element.android.libraries.designsystem.components.async.AsyncActionView
import io.element.android.libraries.designsystem.components.avatar.Avatar
import io.element.android.libraries.designsystem.components.avatar.AvatarType
import io.element.android.libraries.designsystem.components.button.BackButton
import io.element.android.libraries.designsystem.preview.ElementPreview
import io.element.android.libraries.designsystem.preview.PreviewsDayNight
import io.element.android.libraries.designsystem.theme.components.CircularProgressIndicator
import io.element.android.libraries.designsystem.theme.components.Icon
import io.element.android.libraries.designsystem.theme.components.IconButton
import io.element.android.libraries.designsystem.theme.components.Scaffold
import io.element.android.libraries.designsystem.theme.components.Text
import io.element.android.libraries.designsystem.theme.components.TextButton
import io.element.android.libraries.designsystem.theme.components.TopAppBar
import io.element.android.libraries.designsystem.utils.lazyColumnContentPadding
import io.element.android.libraries.designsystem.utils.scaffoldScrollableContentInsets
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.ui.strings.CommonStrings

/** Test tags used by the smoke flows. */
object NewChatTestTags {
    const val SCREEN = "stonechat-newchat"
    const val SEARCH = "stonechat-newchat-search"
    const val CHIP = "stonechat-newchat-chip"
    const val MATRIX_CHIP = "stonechat-newchat-matrix"
    const val SUGGESTION = "stonechat-newchat-suggestion"
    const val PERSON = "stonechat-newchat-person"
}

// Sizes from the mockup `NewChat`: a 48 dp search pill, 32 dp chips in a 44 dp touch target, 64 dp rows with 44 dp pictures.
private val SEARCH_HEIGHT = 48.dp
private val CHIP_HEIGHT = 32.dp
private val CHIP_TOUCH_HEIGHT = 44.dp
private val ROW_HEIGHT = 64.dp
private val PICTURE_SIZE = 44.dp
private val SIDE = 16.dp

/** M17: the mockup `NewChat`: the search field, "Send with" and its chips, then the people of the selected network. */
@Composable
fun NewChatView(
    state: NewChatState,
    onBackClick: () -> Unit,
    onMatrixClick: () -> Unit,
    onRoomReady: (RoomId) -> Unit,
    onNothingToOffer: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val latestOnNothingToOffer by rememberUpdatedState(onNothingToOffer)
    LaunchedEffect(state.nothingToOffer) {
        if (state.nothingToOffer) latestOnNothingToOffer()
    }
    Scaffold(
        modifier = modifier.stonechatTestTag(NewChatTestTags.SCREEN),
        topBar = {
            TopAppBar(
                titleStr = stringResource(R.string.screen_stonechat_newchat_title),
                navigationIcon = { BackButton(onClick = onBackClick) },
            )
        },
        contentWindowInsets = scaffoldScrollableContentInsets,
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .padding(paddingValues)
                .consumeWindowInsets(paddingValues),
        ) {
            SearchField(state)
            Chips(state, onMatrixClick)
            val network = state.selected?.networkName.orEmpty()
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentPadding = lazyColumnContentPadding,
            ) {
                when (val suggestion = state.suggestion) {
                    null -> Unit
                    is Suggestion.Chat -> item(key = "suggestion") {
                        ActionRow(
                            icon = CompoundIcons.Plus(),
                            title = stringResource(R.string.screen_stonechat_newchat_chat_with, suggestion.target.identifier),
                            subtitle = stringResource(R.string.screen_stonechat_newchat_chat_with_body, network),
                            onClick = { state.eventSink(NewChatEvent.Start(suggestion.target.identifier, suggestion.target.identifier)) },
                            modifier = Modifier.stonechatTestTag(NewChatTestTags.SUGGESTION),
                        )
                    }
                    Suggestion.NeedsCountryCode -> item(key = "country-code") {
                        ActionRow(
                            icon = CompoundIcons.Info(),
                            title = stringResource(R.string.screen_stonechat_newchat_country_code_title),
                            subtitle = stringResource(R.string.screen_stonechat_newchat_country_code_body, network),
                            onClick = null,
                        )
                    }
                }
                when (val people = state.people) {
                    People.Loading -> item(key = "loading") {
                        Box(modifier = Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator()
                        }
                    }
                    is People.Failed -> item(key = "failed") {
                        Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                            Note(failureText(people.failure, network, who = ""))
                            TextButton(
                                text = stringResource(R.string.screen_stonechat_action_try_again),
                                onClick = { state.eventSink(NewChatEvent.Retry) },
                            )
                        }
                    }
                    is People.Nobody -> nobodyText(people.reason)?.let { text ->
                        item(key = "nobody") { Note(stringResource(text, network)) }
                    }
                    is People.Found -> {
                        item(key = "header") {
                            SectionHeader(
                                stringResource(
                                    when (people.source) {
                                        PeopleSource.CONTACTS -> R.string.screen_stonechat_newchat_contacts_header
                                        PeopleSource.SEARCH -> R.string.screen_stonechat_newchat_people_header
                                    },
                                    network,
                                )
                            )
                        }
                        items(people.rows, key = { it.identifier }) { row ->
                            PersonRowView(row = row, onClick = { state.eventSink(NewChatEvent.Start(row.identifier, row.title)) })
                        }
                    }
                }
            }
        }
    }

    val network = state.selected?.networkName.orEmpty()
    AsyncActionView(
        async = state.startAction,
        progressDialog = {
            // The bridge can take minutes to answer. Cancel and Back both end the wait.
            ProgressDialog(
                text = stringResource(CommonStrings.common_starting_chat),
                properties = DialogProperties(dismissOnClickOutside = false),
                showCancelButton = true,
                onDismissRequest = { state.eventSink(NewChatEvent.CancelStart) },
            )
        },
        onSuccess = onRoomReady,
        errorMessage = { error ->
            val failed = error as? NewChatException
            failureText(failed?.failure ?: NewChatFailure.Refused(null), network, failed?.who.orEmpty())
        },
        onErrorDismiss = { state.eventSink(NewChatEvent.DismissError) },
    )
}

@Composable
private fun SearchField(state: NewChatState) {
    val focusManager = LocalFocusManager.current
    val hint = stringResource(
        when (state.hint) {
            SearchHint.SEARCH -> CommonStrings.action_search
            SearchHint.NAME_OR_NUMBER -> R.string.screen_stonechat_newchat_hint_name_or_number
            SearchHint.NUMBER -> R.string.screen_stonechat_newchat_hint_number
            SearchHint.NAME_OR_USERNAME -> R.string.screen_stonechat_newchat_hint_name_or_username
            SearchHint.USERNAME_OR_EMAIL -> R.string.screen_stonechat_newchat_hint_username_or_email
        }
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = SIDE, vertical = 4.dp)
            .heightIn(min = SEARCH_HEIGHT)
            .clip(CircleShape)
            .background(ElementTheme.colors.bgSubtleSecondary)
            .padding(start = SIDE, end = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            modifier = Modifier.size(20.dp),
            imageVector = CompoundIcons.Search(),
            contentDescription = null,
            tint = ElementTheme.colors.iconSecondary,
        )
        Spacer(modifier = Modifier.width(12.dp))
        BasicTextField(
            state = state.queryState,
            modifier = Modifier
                .weight(1f)
                .semantics { contentDescription = hint }
                .stonechatTestTag(NewChatTestTags.SEARCH),
            textStyle = ElementTheme.typography.fontBodyLgRegular.copy(color = ElementTheme.colors.textPrimary),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search, autoCorrectEnabled = false),
            onKeyboardAction = { focusManager.clearFocus() },
            lineLimits = TextFieldLineLimits.SingleLine,
            cursorBrush = SolidColor(ElementTheme.colors.textActionAccent),
            decorator = TextFieldDecorator { innerTextField ->
                if (state.queryState.text.isEmpty()) {
                    Text(
                        text = hint,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = ElementTheme.typography.fontBodyLgRegular,
                        color = ElementTheme.colors.textSecondary,
                    )
                }
                innerTextField()
            },
        )
        if (state.queryState.text.isNotEmpty()) {
            IconButton(onClick = { state.eventSink(NewChatEvent.ClearQuery) }) {
                Icon(
                    imageVector = CompoundIcons.Close(),
                    contentDescription = stringResource(CommonStrings.a11y_clear_search_field),
                    tint = ElementTheme.colors.iconSecondary,
                )
            }
        }
    }
}

@Composable
private fun Chips(state: NewChatState, onMatrixClick: () -> Unit) {
    Text(
        text = stringResource(R.string.screen_stonechat_newchat_send_with),
        modifier = Modifier.padding(start = SIDE, end = SIDE, top = 12.dp),
        style = ElementTheme.typography.fontBodySmRegular,
        color = ElementTheme.colors.textSecondary,
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = SIDE),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        state.accounts.forEach { account ->
            val name = account.accountName?.let {
                stringResource(R.string.screen_stonechat_newchat_account_chip, account.networkName, it)
            } ?: account.networkName
            Chip(
                text = name,
                selected = account.key == state.selectedKey,
                onClick = { state.eventSink(NewChatEvent.SelectAccount(account.key)) },
                modifier = Modifier.stonechatTestTag(NewChatTestTags.CHIP),
            )
        }
        Chip(
            text = stringResource(R.string.screen_stonechat_newchat_matrix),
            selected = false,
            onClick = onMatrixClick,
            modifier = Modifier.stonechatTestTag(NewChatTestTags.MATRIX_CHIP),
        )
    }
}

@Composable
private fun Chip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .height(CHIP_TOUCH_HEIGHT)
            .selectable(selected = selected, role = Role.Tab, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .height(CHIP_HEIGHT)
                .background(
                    color = if (selected) ElementTheme.colors.bgActionPrimaryRest else ElementTheme.colors.bgSubtleSecondary,
                    shape = RoundedCornerShape(CHIP_HEIGHT / 2),
                )
                .padding(horizontal = SIDE),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = text,
                maxLines = 1,
                style = if (selected) ElementTheme.typography.fontBodyMdMedium else ElementTheme.typography.fontBodyMdRegular,
                color = if (selected) ElementTheme.colors.textOnSolidPrimary else ElementTheme.colors.textPrimary,
            )
        }
    }
}

@Composable
private fun SectionHeader(text: String) {
    Text(
        text = text,
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = SIDE, end = SIDE, top = 12.dp, bottom = 4.dp)
            .semantics { heading() },
        style = ElementTheme.typography.fontBodySmRegular,
        color = ElementTheme.colors.textSecondary,
    )
}

@Composable
private fun PersonRowView(row: PersonRow, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = ROW_HEIGHT)
            .clickable(onClick = onClick)
            .stonechatTestTag(NewChatTestTags.PERSON)
            .padding(horizontal = SIDE, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Avatar(avatarData = row.avatar, avatarType = AvatarType.User, forcedAvatarSize = PICTURE_SIZE)
        Column {
            Text(
                text = row.title,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = ElementTheme.typography.fontBodyLgMedium,
                color = ElementTheme.colors.textPrimary,
            )
            row.subtitle?.let {
                Text(
                    text = it,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = ElementTheme.typography.fontBodyMdRegular,
                    color = ElementTheme.colors.textSecondary,
                )
            }
        }
    }
}

/** The row for what is typed: a new number to chat with, or what is wrong with it. */
@Composable
private fun ActionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = ROW_HEIGHT)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = SIDE, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(PICTURE_SIZE)
                .background(ElementTheme.colors.bgSubtleSecondary, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(imageVector = icon, contentDescription = null, tint = ElementTheme.colors.iconAccentPrimary)
        }
        Column {
            Text(text = title, style = ElementTheme.typography.fontBodyLgMedium, color = ElementTheme.colors.textPrimary)
            Text(text = subtitle, style = ElementTheme.typography.fontBodyMdRegular, color = ElementTheme.colors.textSecondary)
        }
    }
}

@Composable
private fun Note(text: String) {
    Text(
        text = text,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 32.dp, vertical = 32.dp),
        textAlign = TextAlign.Center,
        style = ElementTheme.typography.fontBodyMdRegular,
        color = ElementTheme.colors.textSecondary,
    )
}

private fun nobodyText(reason: NobodyReason): Int? = when (reason) {
    NobodyReason.NO_CONTACTS -> R.string.screen_stonechat_newchat_no_contacts
    NobodyReason.NO_MATCH -> R.string.screen_stonechat_newchat_no_match
    NobodyReason.TYPE_TO_SEARCH -> R.string.screen_stonechat_newchat_type_to_search
    NobodyReason.TYPE_A_NUMBER -> R.string.screen_stonechat_newchat_type_a_number
    NobodyReason.TYPE_AN_ADDRESS -> R.string.screen_stonechat_newchat_type_an_address
    NobodyReason.ONLY_SUGGESTION -> null
}

@Composable
private fun failureText(failure: NewChatFailure, network: String, who: String): String = when (failure) {
    NewChatFailure.NotOnNetwork -> stringResource(R.string.screen_stonechat_newchat_error_not_on_network, who, network)
    NewChatFailure.Disconnected -> stringResource(R.string.screen_stonechat_newchat_error_disconnected, network)
    NewChatFailure.Unreachable -> stringResource(R.string.screen_stonechat_newchat_error_unreachable, network)
    NewChatFailure.TimedOut -> stringResource(R.string.screen_stonechat_newchat_error_timed_out, network)
    NewChatFailure.CreatedNotOpened -> stringResource(R.string.screen_stonechat_newchat_error_not_opened)
    NewChatFailure.Unsupported -> stringResource(R.string.screen_stonechat_newchat_error_unsupported, network)
    is NewChatFailure.Refused -> failure.message
        ?.let { stringResource(R.string.screen_stonechat_newchat_error_refused, network, it) }
        ?: stringResource(R.string.screen_stonechat_error_unknown)
}

@PreviewsDayNight
@Composable
internal fun NewChatViewPreview(@PreviewParameter(NewChatStateProvider::class) state: NewChatState) = ElementPreview {
    NewChatView(state = state, onBackClick = {}, onMatrixClick = {}, onRoomReady = {}, onNothingToOffer = {})
}
