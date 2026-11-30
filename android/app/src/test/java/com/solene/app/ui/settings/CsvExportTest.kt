package com.solene.app.ui.settings

import org.junit.Assert.assertEquals
import org.junit.Test

class CsvExportTest {

    @Test
    fun csvExportPinsFullHeaderAndColumnOrder() {
        val header = buildCsvExport(emptyList(), emptyList()).lineSequence().first()
        assertEquals(
            "date,cycle_day,bleeding,bleeding_excluded,temperature,temperature_excluded,mucus,cervix,mood,pain,desire,note,tags,sex,ovulation_test,pregnancy_test,symptoms,medication,period_products,exercise",
            header,
        )
    }
}
