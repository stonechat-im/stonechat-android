/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.inbox.impl.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.tooling.preview.PreviewParameterProvider
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ca.gureet.stonechat.features.appearance.api.FavouritesSize
import ca.gureet.stonechat.features.inbox.impl.R
import ca.gureet.stonechat.features.inbox.impl.model.InboxRow
import ca.gureet.stonechat.features.inbox.impl.previewFavourites
import ca.gureet.stonechat.features.inbox.impl.ui.StonechatInboxTestTag
import ca.gureet.stonechat.features.inbox.impl.ui.stonechatInboxTestTag
import io.element.android.compound.theme.ElementTheme
import io.element.android.libraries.core.extensions.toSafeLength
import io.element.android.libraries.designsystem.atomic.atoms.UnreadIndicatorAtom
import io.element.android.libraries.designsystem.components.avatar.Avatar
import io.element.android.libraries.designsystem.components.avatar.AvatarType
import io.element.android.libraries.designsystem.preview.ElementPreview
import io.element.android.libraries.designsystem.preview.PreviewsDayNight
import io.element.android.libraries.designsystem.theme.components.Text
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.ui.strings.CommonStrings
import kotlinx.collections.immutable.ImmutableList

// The space between two avatars at the least, so their names have room.
private val CELL_GAP = 16.dp

// With the screen's 16 dp margin in mind: half a CELL_GAP is inside the cell.
private val GRID_SIDE_PADDING = 8.dp

// A window wide enough for cells of the biggest avatar and this much around it gets more to a row.
private val WIDE_CELL_GAP = 32.dp

// A narrow window (split screen) keeps four to a row (audit A01-19), and a size with more than four only has them
// while its cells are this wide.
private val MIN_CELL_WIDTH = 56.dp
private const val NARROW_PER_ROW = 4

// The avatar size the badge's and dot's offsets were drawn for (M8a).
private val REFERENCE_AVATAR_SIZE = 60.dp

// From this size on the name is drawn one step bigger.
private val BIG_AVATAR_SIZE = 80.dp

// The widest a cell's content (and tap target) gets beyond its avatar, when a row has few favourites.
private val CELL_CONTENT_EXTRA = 48.dp

// The dot is 10 dp with a 2 dp ring in the canvas colour; the border is drawn inside the size.
private val DOT_RING = 2.dp
private val DOT_SIZE = 10.dp + DOT_RING * 2

internal data class FavouritesLayout(val columns: Int, val cellWidth: Dp, val avatarSize: Dp)

/**
 * How [count] favourites are laid out in [available], the grid's width inside its side padding.
 *
 * [size] sets the biggest avatar and how many go to a row; [FavouritesSize.Automatic] takes the big avatar and three or
 * four to a row, whichever gives fuller rows. Favourites that all fit in one row share its whole width; with more rows
 * every row has the same columns, so a chat stays in its column.
 */
internal fun favouritesLayout(size: FavouritesSize, count: Int, available: Dp): FavouritesLayout {
    val maxAvatar = when (size) {
        FavouritesSize.Small -> 56.dp
        FavouritesSize.Medium -> 72.dp
        FavouritesSize.Automatic, FavouritesSize.Large -> 96.dp
    }
    val preferred = when (size) {
        FavouritesSize.Automatic -> if (count == 5 || count == 6 || count == 9) 3 else 4
        FavouritesSize.Small -> 5
        FavouritesSize.Medium -> 4
        FavouritesSize.Large -> 3
    }
    val wide = maxOf(preferred, (available / (maxAvatar + WIDE_CELL_GAP)).toInt())
    val perRow = minOf(wide, maxOf(NARROW_PER_ROW, (available / MIN_CELL_WIDTH).toInt()))
    val columns = count.coerceIn(1, perRow)
    val cellWidth = available / columns
    return FavouritesLayout(columns = columns, cellWidth = cellWidth, avatarSize = minOf(maxAvatar, cellWidth - CELL_GAP))
}

/**
 * How far the badge and the dot move in from the corners of an [avatarSize] avatar. The corner of the avatar's square gets
 * further from its circle as it grows, by (1 - 1/√2) of each extra dp of radius, so they would float off a big one.
 */
internal fun favouriteCornerInset(avatarSize: Dp): Dp = (avatarSize - REFERENCE_AVATAR_SIZE) * 0.146f

/**
 * M8a: the favourites grid, directly on the background. Each has an avatar, the network badge (M7's, at the avatar's
 * bottom right), an unread dot at the top right while the chat is highlighted, and a label, medium and bright when
 * unread, regular and secondary when read. The avatars' size and number to a row follow [favouritesLayout]. Tap opens
 * the chat, long press opens the row's sheet.
 */
@Composable
internal fun FavouritesGrid(
    favourites: ImmutableList<InboxRow>,
    size: FavouritesSize,
    onClick: (RoomId) -> Unit,
    onLongClick: (RoomId) -> Unit,
    modifier: Modifier = Modifier,
) {
    BoxWithConstraints(
        modifier = modifier
            .stonechatInboxTestTag(StonechatInboxTestTag.FAVOURITES)
            .fillMaxWidth()
            .padding(horizontal = GRID_SIDE_PADDING, vertical = 8.dp),
    ) {
        // The constraints are those inside the padding, so this is the width the cells share.
        val layout = favouritesLayout(size, favourites.size, maxWidth)
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            favourites.chunked(layout.columns).forEach { line ->
                Row(modifier = Modifier.fillMaxWidth()) {
                    line.forEach { row ->
                        Box(
                            modifier = Modifier.width(layout.cellWidth),
                            contentAlignment = Alignment.TopCenter,
                        ) {
                            FavouriteCell(
                                row = row,
                                width = minOf(layout.cellWidth, layout.avatarSize + CELL_CONTENT_EXTRA),
                                avatarSize = layout.avatarSize,
                                onClick = onClick,
                                onLongClick = onLongClick,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FavouriteCell(
    row: InboxRow,
    width: Dp,
    avatarSize: Dp,
    onClick: (RoomId) -> Unit,
    onLongClick: (RoomId) -> Unit,
) {
    val isUnread = row.unread.isHighlighted
    val cornerInset = favouriteCornerInset(avatarSize)
    val isBig = avatarSize >= BIG_AVATAR_SIZE
    Column(
        modifier = Modifier
            .stonechatInboxTestTag(StonechatInboxTestTag.FAVOURITE)
            .width(width)
            .combinedClickable(
                onClick = { onClick(row.roomId) },
                onLongClickLabel = stringResource(R.string.stonechat_inbox_long_click_label),
                onLongClick = { onLongClick(row.roomId) },
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(modifier = Modifier.size(avatarSize)) {
            Avatar(
                avatarData = row.avatarData,
                avatarType = AvatarType.Room(heroes = row.heroes, isTombstoned = row.isTombstoned),
                forcedAvatarSize = avatarSize,
            )
            if (isUnread) {
                UnreadIndicatorAtom(
                    count = 0,
                    dotIndicatorSize = DOT_SIZE,
                    color = ElementTheme.colors.textActionAccent,
                    border = BorderStroke(DOT_RING, ElementTheme.colors.bgCanvasDefault),
                    contentDescription = stringResource(CommonStrings.a11y_notifications_new_messages),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .offset(x = -cornerInset, y = cornerInset),
                )
            }
            row.network?.let { network ->
                NetworkBadge(
                    network = network,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .offset(x = 2.dp - cornerInset, y = 2.dp - cornerInset),
                )
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            // Audit A01-19: a room name from outside is cut to a safe length before it is laid out, as the rows do.
            text = row.name?.toSafeLength(ellipsize = true) ?: stringResource(CommonStrings.common_no_room_name),
            fontStyle = FontStyle.Italic.takeIf { row.name == null },
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            style = when {
                isBig && isUnread -> ElementTheme.typography.fontBodyMdMedium
                isBig -> ElementTheme.typography.fontBodyMdRegular
                isUnread -> ElementTheme.typography.fontBodySmMedium
                else -> ElementTheme.typography.fontBodySmRegular
            },
            color = if (isUnread) ElementTheme.colors.textPrimary else ElementTheme.colors.textSecondary,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

internal class FavouritesGridProvider : PreviewParameterProvider<Int> {
    override val values: Sequence<Int> = sequenceOf(1, 4, 8, 2, 3, 6, 16)
}

/**
 * Automatic size. 0: one favourite, 1: four, 2: eight, 3: two, 4: three, 5: six, 6: sixteen. Unread ones (with the dot) and
 * badges are among them.
 */
@PreviewsDayNight
@Composable
internal fun FavouritesGridPreview(@PreviewParameter(FavouritesGridProvider::class) count: Int) = ElementPreview {
    FavouritesGrid(favourites = previewFavourites(count), size = FavouritesSize.Automatic, onClick = {}, onLongClick = {})
}

internal class FavouritesSizeProvider : PreviewParameterProvider<FavouritesSize> {
    override val values: Sequence<FavouritesSize> = sequenceOf(FavouritesSize.Small, FavouritesSize.Medium, FavouritesSize.Large)
}

/** Eight favourites in each chosen size. 0: small, 1: medium, 2: large. */
@PreviewsDayNight
@Composable
internal fun FavouritesGridSizePreview(@PreviewParameter(FavouritesSizeProvider::class) size: FavouritesSize) = ElementPreview {
    FavouritesGrid(favourites = previewFavourites(8), size = size, onClick = {}, onLongClick = {})
}

/** Follow-up to audit A01-19: eight favourites in a window 240 dp wide (a split screen), where the cells share the width. */
@PreviewsDayNight
@Composable
internal fun FavouritesGridNarrowPreview() = ElementPreview {
    Box(modifier = Modifier.width(240.dp)) {
        FavouritesGrid(favourites = previewFavourites(8), size = FavouritesSize.Automatic, onClick = {}, onLongClick = {})
    }
}
