package com.solene.app.testutil

import org.junit.Assert.assertEquals
import org.junit.Test

class CsvTest {

    @Test
    fun parsesQuotedCommasDoubledQuotesAndEmptyFields() {
        val csv = listOf(
            "a,b,c,d",
            ",\"hello, world\",\"say \"\"hi\"\"\",",
            ",,mid,end",
        ).joinToString("\n")

        val parsed = parseCsv(csv)

        assertEquals(listOf("a", "b", "c", "d"), parsed.headers)
        assertEquals(2, parsed.rows.size)
        assertEquals(
            mapOf("a" to "", "b" to "hello, world", "c" to "say \"hi\"", "d" to ""),
            parsed.rows[0],
        )
        assertEquals(
            mapOf("a" to "", "b" to "", "c" to "mid", "d" to "end"),
            parsed.rows[1],
        )
    }
}
