package com.example.pulsemusic.core.database

import org.junit.Assert.assertEquals
import org.junit.Test

class ConvertersTest {

    private val converters = Converters()

    @Test
    fun `fromStringList and toStringList preserve string items`() {
        val input = listOf("rock", "electronic", "indie")
        val json = converters.fromStringList(input)
        val restored = converters.toStringList(json)

        assertEquals(input, restored)
    }

    @Test
    fun `fromStringList and toStringList handle null and empty values`() {
        assertEquals("[]", converters.fromStringList(null))
        assertEquals("[]", converters.fromStringList(emptyList()))
        assertEquals(emptyList<String>(), converters.toStringList(null))
        assertEquals(emptyList<String>(), converters.toStringList("[]"))
    }
}
