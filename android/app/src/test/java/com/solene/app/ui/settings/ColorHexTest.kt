package com.solene.app.ui.settings

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ColorHexTest {

    @Test
    fun parsesSixDigitHex() {
        assertEquals(Color(0xFFFF79C6), parseHex("FF79C6"))
        assertEquals(Color(0xFFFF79C6), parseHex("#ff79c6"))
        assertEquals(Color(0xFF000000), parseHex(" 000000 "))
        assertEquals("FF79C6", Color(0xFFFF79C6).toHex())
    }

    @Test
    fun rejectsBadHex() {
        listOf("", "#", "FFF", "FF79C", "FF79C6A", "GG79C6", "+F79C6", "FF 79C", "##FF79C6").forEach {
            assertNull(it, parseHex(it))
        }
    }
}
