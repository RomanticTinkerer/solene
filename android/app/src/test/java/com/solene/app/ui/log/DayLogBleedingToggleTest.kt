package com.solene.app.ui.log

import com.solene.app.domain.model.BleedingIntensity
import com.solene.app.domain.model.PeriodProduct
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class DayLogBleedingToggleTest {

    private val fresh = DayLogUiState(date = LocalDate.of(2026, 10, 1))

    @Test
    fun togglingBleedingOffClearsProductsExcludeAndUnsavedChanges() {
        val withBleeding = fresh.withToggledBleeding(BleedingIntensity.LIGHT)
        val withProduct = withBleeding.copy(
            periodProducts = setOf(PeriodProduct.PAD),
            bleedingExcluded = true,
        )
        assertTrue(withProduct.hasUnsavedChangesFrom(fresh))

        val cleared = withProduct.withToggledBleeding(BleedingIntensity.LIGHT)
        assertNull(cleared.bleeding)
        assertTrue(cleared.periodProducts.isEmpty())
        assertFalse(cleared.bleedingExcluded)
        assertFalse(cleared.hasUnsavedChangesFrom(fresh))

        val reselected = cleared.withToggledBleeding(BleedingIntensity.MEDIUM)
        assertEquals(BleedingIntensity.MEDIUM, reselected.bleeding)
        assertTrue(reselected.periodProducts.isEmpty())
        assertFalse(reselected.bleedingExcluded)
    }

    @Test
    fun switchingBleedingLevelKeepsProductsAndExclude() {
        val withProduct = fresh.withToggledBleeding(BleedingIntensity.LIGHT).copy(
            periodProducts = setOf(PeriodProduct.CUP),
            bleedingExcluded = true,
        )

        val switched = withProduct.withToggledBleeding(BleedingIntensity.HEAVY)
        assertEquals(BleedingIntensity.HEAVY, switched.bleeding)
        assertEquals(setOf(PeriodProduct.CUP), switched.periodProducts)
        assertTrue(switched.bleedingExcluded)
    }
}
