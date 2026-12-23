/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.appearance.impl

import app.cash.turbine.TurbineTestContext
import ca.gureet.stonechat.features.appearance.api.FavouritesDisplay
import ca.gureet.stonechat.features.appearance.api.FavouritesSize
import ca.gureet.stonechat.features.appearance.impl.icon.LauncherIcon
import ca.gureet.stonechat.features.appearance.impl.icon.LauncherIconController
import ca.gureet.stonechat.features.appearance.test.FakeFavouritesSettings
import com.google.common.truth.Truth.assertThat
import io.element.android.compound.theme.Theme
import io.element.android.libraries.preferences.test.InMemoryAppPreferencesStore
import io.element.android.tests.testutils.test
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Test

private class FakeLauncherIconController(
    var stored: LauncherIcon = LauncherIcon.Coral,
    var succeeds: Boolean = true,
) : LauncherIconController {
    val chosen = mutableListOf<LauncherIcon>()

    override fun stored(): LauncherIcon = stored

    override fun choose(icon: LauncherIcon): Boolean {
        chosen += icon
        stored = icon
        return succeeds
    }
}

private suspend fun TurbineTestContext<AppearanceState>.awaitState(predicate: (AppearanceState) -> Boolean): AppearanceState {
    while (true) {
        val state = awaitItem()
        if (predicate(state)) return state
    }
}

class AppearancePresenterTest {
    @Test
    fun `with nothing stored the theme is Dark and the icon Coral`() = runTest {
        val presenter = AppearancePresenter(InMemoryAppPreferencesStore(), FakeLauncherIconController(), FakeFavouritesSettings())
        presenter.test {
            val state = awaitItem()
            assertThat(state.theme).isEqualTo(Theme.Dark)
            assertThat(state.launcherIcon).isEqualTo(LauncherIcon.Coral)
            assertThat(state.showThemeDialog).isFalse()
            assertThat(state.themeOptions).containsExactly(Theme.System, Theme.Dark, Theme.Light).inOrder()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `the stored theme and icon are shown`() = runTest {
        val presenter =
            AppearancePresenter(
                InMemoryAppPreferencesStore(theme = Theme.Light.name),
                FakeLauncherIconController(LauncherIcon.Graphite),
                FakeFavouritesSettings()
            )
        presenter.test {
            val state = awaitState { it.theme == Theme.Light }
            assertThat(state.launcherIcon).isEqualTo(LauncherIcon.Graphite)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `choosing a theme closes the dialog and stores the choice in Element's preference`() = runTest {
        val store = InMemoryAppPreferencesStore()
        AppearancePresenter(store, FakeLauncherIconController(), FakeFavouritesSettings()).test {
            awaitItem().eventSink(AppearanceEvent.OpenThemeDialog)
            val open = awaitState { it.showThemeDialog }
            open.eventSink(AppearanceEvent.SetTheme(Theme.Light))
            val light = awaitState { it.theme == Theme.Light && !it.showThemeDialog }
            assertThat(light.theme).isEqualTo(Theme.Light)
            light.eventSink(AppearanceEvent.SetTheme(Theme.System))
            awaitState { it.theme == Theme.System }
            cancelAndIgnoreRemainingEvents()
        }
        assertThat(store.getThemeFlow().first()).isEqualTo(Theme.System.name)
    }

    @Test
    fun `dismissing the dialog keeps the theme`() = runTest {
        val store = InMemoryAppPreferencesStore()
        AppearancePresenter(store, FakeLauncherIconController(), FakeFavouritesSettings()).test {
            awaitItem().eventSink(AppearanceEvent.OpenThemeDialog)
            awaitState { it.showThemeDialog }.eventSink(AppearanceEvent.DismissThemeDialog)
            val closed = awaitState { !it.showThemeDialog }
            assertThat(closed.theme).isEqualTo(Theme.Dark)
            cancelAndIgnoreRemainingEvents()
        }
        assertThat(store.getThemeFlow().first()).isNull()
    }

    @Test
    fun `choosing an icon stores and switches it once`() = runTest {
        val controller = FakeLauncherIconController()
        AppearancePresenter(InMemoryAppPreferencesStore(), controller, FakeFavouritesSettings()).test {
            awaitItem().eventSink(AppearanceEvent.SetLauncherIcon(LauncherIcon.Graphite))
            val graphite = awaitState { it.launcherIcon == LauncherIcon.Graphite }
            assertThat(graphite.iconSwitchFailed).isFalse()
            // Tapping the current icon again does nothing.
            graphite.eventSink(AppearanceEvent.SetLauncherIcon(LauncherIcon.Graphite))
            cancelAndIgnoreRemainingEvents()
        }
        assertThat(controller.chosen).containsExactly(LauncherIcon.Graphite)
    }

    @Test
    fun `choosing a favourites size and number closes the dialog and stores it`() = runTest {
        val favourites = FakeFavouritesSettings()
        AppearancePresenter(InMemoryAppPreferencesStore(), FakeLauncherIconController(), favourites).test {
            val start = awaitItem()
            assertThat(start.favourites).isEqualTo(FavouritesDisplay())
            assertThat(start.favouritesDialog).isNull()
            start.eventSink(AppearanceEvent.OpenFavouritesDialog(FavouritesDialog.Size))
            awaitState { it.favouritesDialog == FavouritesDialog.Size }.eventSink(AppearanceEvent.SetFavouritesSize(FavouritesSize.Large))
            val large = awaitState { it.favourites.size == FavouritesSize.Large && it.favouritesDialog == null }
            large.eventSink(AppearanceEvent.OpenFavouritesDialog(FavouritesDialog.Count))
            awaitState { it.favouritesDialog == FavouritesDialog.Count }.eventSink(AppearanceEvent.SetFavouritesCount(12))
            val twelve = awaitState { it.favourites.count == 12 && it.favouritesDialog == null }
            twelve.eventSink(AppearanceEvent.OpenFavouritesDialog(FavouritesDialog.Count))
            awaitState { it.favouritesDialog == FavouritesDialog.Count }.eventSink(AppearanceEvent.DismissFavouritesDialog)
            awaitState { it.favouritesDialog == null }
            cancelAndIgnoreRemainingEvents()
        }
        assertThat(favourites.display.value).isEqualTo(FavouritesDisplay(FavouritesSize.Large, 12))
    }

    @Test
    fun `a failed switch is shown`() = runTest {
        val controller = FakeLauncherIconController(succeeds = false)
        AppearancePresenter(InMemoryAppPreferencesStore(), controller, FakeFavouritesSettings()).test {
            awaitItem().eventSink(AppearanceEvent.SetLauncherIcon(LauncherIcon.Graphite))
            val failed = awaitState { it.iconSwitchFailed }
            assertThat(failed.launcherIcon).isEqualTo(LauncherIcon.Graphite)
            cancelAndIgnoreRemainingEvents()
        }
    }
}
