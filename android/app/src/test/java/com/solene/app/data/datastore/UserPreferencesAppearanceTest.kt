package com.solene.app.data.datastore

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import com.materialkolor.PaletteStyle
import com.solene.app.ui.theme.ThemePreset
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class UserPreferencesAppearanceTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun withStore(block: suspend (UserPreferencesRepository, DataStore<Preferences>) -> Unit) = runBlocking {
        val dir = tempFolder.newFolder()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val store = PreferenceDataStoreFactory.create(scope = scope, produceFile = { File(dir, "p.preferences_pb") })
            block(UserPreferencesRepository(store), store)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun defaultsThenRoundTrip() = withStore { repo, _ ->
        assertEquals(Appearance(), repo.userProfile.first().appearance)
        assertEquals(PaletteStyle.Vibrant, Appearance().style)

        val custom = Appearance(ThemeMode.DARK, PaletteStyle.FruitSalad, ThemeContrast.HIGH, pureBlack = true, seed = 0xFFE8467C.toInt())
        repo.updateAppearance { custom }
        assertEquals(custom, repo.userProfile.first().appearance)

        // Back to the wallpaper seed clears the stored colour.
        repo.updateAppearance { it.copy(seed = null) }
        assertEquals(custom.copy(seed = null), repo.userProfile.first().appearance)
    }

    @Test
    fun unknownStoredValuesFallBackToDefaults() = withStore { repo, store ->
        store.edit {
            it[PreferenceKeys.THEME_MODE] = "SEPIA"
            it[PreferenceKeys.PALETTE_STYLE] = "Glitter"
            it[PreferenceKeys.THEME_CONTRAST] = "Reduced"
        }
        assertEquals(Appearance(), repo.userProfile.first().appearance)
    }

    @Test
    fun retiredStylesReadBackAsVibrant() = withStore { repo, store ->
        store.edit { it[PreferenceKeys.PALETTE_STYLE] = PaletteStyle.Rainbow.name }
        assertEquals(PaletteStyle.Vibrant, repo.userProfile.first().appearance.style)
    }

    @Test
    fun presetRoundTripsAndUnknownNamesTurnItOff() = withStore { repo, store ->
        repo.updateAppearance { it.copy(preset = ThemePreset.Dracula) }
        assertEquals(ThemePreset.Dracula, repo.userProfile.first().appearance.preset)

        store.edit { it[PreferenceKeys.THEME_PRESET] = "Monokai" }
        assertEquals(null, repo.userProfile.first().appearance.preset)
    }

    @Test
    fun customPaletteRoundTripsAndBadJsonIsDropped() = withStore { repo, store ->
        val custom = CustomPalette(0xFF1E1E2E.toInt(), 0xFFCBA6F7.toInt(), 0xFFF5C2E7.toInt(), 0xFF94E2D5.toInt())
        repo.updateAppearance { it.copy(preset = ThemePreset.Custom, custom = custom) }
        assertEquals(custom, repo.userProfile.first().appearance.custom)

        store.edit { it[PreferenceKeys.CUSTOM_PALETTE] = "{not json" }
        assertEquals(null, repo.userProfile.first().appearance.custom)
    }

    @Test
    fun shapeColourRoundTrips() = withStore { repo, store ->
        repo.updateAppearance { it.copy(shapeColor = ShapeColor.CUSTOM, shapeCustom = 0xFF50FA7B.toInt()) }
        val stored = repo.userProfile.first().appearance
        assertEquals(ShapeColor.CUSTOM, stored.shapeColor)
        assertEquals(0xFF50FA7B.toInt(), stored.shapeCustom)

        store.edit { it[PreferenceKeys.SHAPE_COLOR] = "Plaid" }
        assertEquals(ShapeColor.MIXED, repo.userProfile.first().appearance.shapeColor)
    }
}
