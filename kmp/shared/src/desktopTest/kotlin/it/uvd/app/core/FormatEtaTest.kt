package it.uvd.app.core

import kotlin.test.Test
import kotlin.test.assertEquals

class FormatEtaTest {
    @Test fun `time estimate wording`() {
        assertEquals("meno di un minuto", formatEta(0.0))
        assertEquals("meno di un minuto", formatEta(59.9))
        assertEquals("circa 1 min", formatEta(60.0))
        assertEquals("circa 3 min", formatEta(121.0)) // rounded up
        assertEquals("circa 59 min", formatEta(3500.0))
        assertEquals("circa 1 h 0 min", formatEta(3600.0))
        assertEquals("circa 1 h 15 min", formatEta(4500.0))
    }

    @Test fun `speed average starts from the first sample then blends`() {
        assertEquals(10.0, blendSpeed(null, 10.0))
        assertEquals(15.0, blendSpeed(10.0, 20.0))
    }
}
