package it.uvd.app.core

import kotlin.test.Test
import kotlin.test.assertEquals

class SecurityTest {
    @Test fun requiredSpaceIsAtLeast100MbOr120PercentOfEstimate() {
        assertEquals(MIN_FREE_BYTES, requiredFreeBytes(null))
        assertEquals(MIN_FREE_BYTES, requiredFreeBytes(10_000_000))
        assertEquals(1_200_000_000L, requiredFreeBytes(1_000_000_000))
    }
}
