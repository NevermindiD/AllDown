package it.uvd.app.system

import kotlin.test.Test
import kotlin.test.assertEquals

class LinuxThemeTest {
    @Test fun readsGetAndMonitorLines() {
        assertEquals(true, parseColorScheme("'prefer-dark'\n"))
        assertEquals(true, parseColorScheme("color-scheme: 'prefer-dark'"))
        assertEquals(false, parseColorScheme("'default'"))
        assertEquals(false, parseColorScheme("color-scheme: 'prefer-light'"))
        assertEquals(null, parseColorScheme("No such key"))
        assertEquals(null, parseColorScheme(""))
    }
}
