/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.appearance.impl

import androidx.compose.ui.tooling.preview.PreviewParameterProvider
import ca.gureet.stonechat.features.appearance.api.FavouritesDisplay
import ca.gureet.stonechat.features.appearance.api.FavouritesSize
import ca.gureet.stonechat.features.appearance.impl.icon.LauncherIcon
import io.element.android.compound.theme.Theme

/** Preview states. Add new ones at the end. */
class AppearanceStateProvider : PreviewParameterProvider<AppearanceState> {
    override val values: Sequence<AppearanceState>
        get() = sequenceOf(
            // 0: the defaults (Dark, Coral).
            anAppearanceState(),
            // 1: Light and Graphite.
            anAppearanceState(theme = Theme.Light, launcherIcon = LauncherIcon.Graphite),
            // 2: System default, with the Theme dialog open.
            anAppearanceState(theme = Theme.System, showThemeDialog = true),
            // 3: an icon switch that failed.
            anAppearanceState(launcherIcon = LauncherIcon.Graphite, iconSwitchFailed = true),
            // 4: large favourites, sixteen shown, with the Size dialog open.
            anAppearanceState(favourites = FavouritesDisplay(FavouritesSize.Large, 16), favouritesDialog = FavouritesDialog.Size),
            // 5: the Number shown dialog open.
            anAppearanceState(favouritesDialog = FavouritesDialog.Count),
        )
}

fun anAppearanceState(
    theme: Theme = Theme.Dark,
    launcherIcon: LauncherIcon = LauncherIcon.Coral,
    showThemeDialog: Boolean = false,
    iconSwitchFailed: Boolean = false,
    favourites: FavouritesDisplay = FavouritesDisplay(),
    favouritesDialog: FavouritesDialog? = null,
    eventSink: (AppearanceEvent) -> Unit = {},
) = AppearanceState(
    theme = theme,
    launcherIcon = launcherIcon,
    showThemeDialog = showThemeDialog,
    iconSwitchFailed = iconSwitchFailed,
    favourites = favourites,
    favouritesDialog = favouritesDialog,
    eventSink = eventSink,
)
