package com.github.handewo.neon

import org.junit.Assert.assertEquals
import org.junit.Test

class HistoryStyleTest {

    private val entry = HistoryEntry(
        text = "x",
        fontSize = 60,
        fontColor = 0,
        speed = 200L,
        bgColor = 0,
        cutout = false,
        shadow = 30f,
        orientation = 0,
        verticalMode = false,
        maxLine = 3
    )

    @Test
    fun aHorizontalEntryIsDrawnOnOneLine() {
        assertEquals(1, HistoryStyle.lines(entry))
    }

    @Test
    fun aVerticalEntryIsDrawnOnAsManyLinesAsItShows() {
        assertEquals(2, HistoryStyle.lines(entry.copy(verticalMode = true, maxLine = 2)))
    }

    @Test
    fun butNeverOnMoreLinesThanTheListShows() {
        assertEquals(HistoryStyle.MAX_LINES, HistoryStyle.lines(entry.copy(verticalMode = true, maxLine = 30)))
    }

    @Test
    fun andOnAtLeastOne() {
        assertEquals(1, HistoryStyle.lines(entry.copy(verticalMode = true, maxLine = 0)))
    }

    @Test
    fun theGlowShrinksWithTheText() {
        // Chosen for a text 240 px tall, and drawn at a quarter of that.
        assertEquals(7.5f, HistoryStyle.glowRadius(entry, listTextSizePx = 60f, entryTextSizePx = 240f), 0.001f)
    }

    @Test
    fun theGlowKeepsItsSizeWhenTheListDrawsTheRealFontSize() {
        assertEquals(30f, HistoryStyle.glowRadius(entry, listTextSizePx = 240f, entryTextSizePx = 240f), 0.001f)
    }

    @Test
    fun thereIsNoGlowWithoutAShadowOrAKnownFontSize() {
        assertEquals(0f, HistoryStyle.glowRadius(entry.copy(shadow = 0f), 60f, 240f), 0f)
        assertEquals(0f, HistoryStyle.glowRadius(entry, 60f, entryTextSizePx = 0f), 0f)
    }
}
