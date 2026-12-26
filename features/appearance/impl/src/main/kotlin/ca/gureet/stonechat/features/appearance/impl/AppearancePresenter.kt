/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.appearance.impl

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import ca.gureet.stonechat.designsystem.StonechatThemeMirror
import ca.gureet.stonechat.designsystem.withStonechatDefaultTheme
import ca.gureet.stonechat.features.appearance.api.FavouritesDisplay
import ca.gureet.stonechat.features.appearance.api.FavouritesSettings
import ca.gureet.stonechat.features.appearance.impl.icon.LauncherIconController
import dev.zacsweers.metro.Inject
import io.element.android.compound.theme.mapToTheme
import io.element.android.libraries.architecture.Presenter
import io.element.android.libraries.preferences.api.store.AppPreferencesStore
import kotlinx.coroutines.launch

/**
 * M13a: the Appearance screen. The theme is Element's own stored preference ([AppPreferencesStore.setTheme]); ElementThemeApp
 * applies it at once and writes the start-up mirror. The launcher icon is stored and switched by [LauncherIconController]. The
 * inbox's favourites follow [FavouritesSettings].
 */
@Inject
class AppearancePresenter(
    private val appPreferencesStore: AppPreferencesStore,
    private val launcherIconController: LauncherIconController,
    private val favouritesSettings: FavouritesSettings,
) : Presenter<AppearanceState> {
    @Composable
    override fun present(): AppearanceState {
        val scope = rememberCoroutineScope()
        val theme by remember {
            appPreferencesStore.getThemeFlow().withStonechatDefaultTheme().mapToTheme(allowBlackTheme = false)
        }.collectAsState(initial = StonechatThemeMirror.DEFAULT_THEME)
        var launcherIcon by remember { mutableStateOf(launcherIconController.stored()) }
        var showThemeDialog by remember { mutableStateOf(false) }
        var iconSwitchFailed by remember { mutableStateOf(false) }
        val favourites by favouritesSettings.display.collectAsState(initial = FavouritesDisplay())
        var favouritesDialog by remember { mutableStateOf<FavouritesDialog?>(null) }

        fun handleEvent(event: AppearanceEvent) {
            when (event) {
                AppearanceEvent.OpenThemeDialog -> showThemeDialog = true
                AppearanceEvent.DismissThemeDialog -> showThemeDialog = false
                is AppearanceEvent.SetTheme -> {
                    showThemeDialog = false
                    scope.launch { appPreferencesStore.setTheme(event.theme.name) }
                }
                is AppearanceEvent.SetLauncherIcon -> {
                    if (event.icon != launcherIcon) {
                        launcherIcon = event.icon
                        iconSwitchFailed = !launcherIconController.choose(event.icon)
                    }
                }
                is AppearanceEvent.OpenFavouritesDialog -> favouritesDialog = event.dialog
                AppearanceEvent.DismissFavouritesDialog -> favouritesDialog = null
                is AppearanceEvent.SetFavouritesSize -> {
                    favouritesDialog = null
                    scope.launch { favouritesSettings.setSize(event.size) }
                }
                is AppearanceEvent.SetFavouritesCount -> {
                    favouritesDialog = null
                    scope.launch { favouritesSettings.setCount(event.count) }
                }
            }
        }

        return AppearanceState(
            theme = theme,
            launcherIcon = launcherIcon,
            showThemeDialog = showThemeDialog,
            iconSwitchFailed = iconSwitchFailed,
            favourites = favourites,
            favouritesDialog = favouritesDialog,
            eventSink = ::handleEvent,
        )
    }
}
