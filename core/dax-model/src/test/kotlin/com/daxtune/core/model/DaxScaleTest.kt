package com.daxtune.core.model

import kotlin.test.Test
import kotlin.test.assertEquals

class DaxScaleTest {
    @Test
    fun `raw to dB and back preserves 1_16 dB step`() {
        assertEquals(12.0f, DaxScale.rawToDb(192))
        assertEquals(-36.0f, DaxScale.rawToDb(-576))
        assertEquals(0.0625f, DaxScale.rawToDb(1))
        assertEquals(192, DaxScale.dbToRaw(12.0f))
        assertEquals(-480, DaxScale.dbToRaw(-30.0f))
    }

    @Test
    fun `clamp respects DSP bounds`() {
        assertEquals(576, DaxScale.clampRaw(800, -576, 576))
        assertEquals(-576, DaxScale.clampRaw(-900, -576, 576))
    }
}
