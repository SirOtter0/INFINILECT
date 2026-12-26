// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 SirOtter0 and INFINILECT contributors.
package org.infinilect.app

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import org.infinilect.app.ui.*
import org.infinilect.core.*
import kotlin.test.*

class ApplicationPresentationTest {
    @Test fun onlyKnownFormatsAreDisplayedAndTypeDoesNotInventAFormat() {
        val metadata = PublicationSnapshot(PublicationId(SourceId("source"), "book"), "Book", PublicationType.BOOK).displayPublication()
        assertTrue(metadata.resources.isEmpty())
        assertEquals("Format checked when opening", publicationFormat(emptyList()))
        assertEquals("EPUB · TEXT", publicationFormat(listOf(PublicationFormat.EPUB, PublicationFormat.TEXT, PublicationFormat.EPUB)))
    }
    @Test fun progressSummaryIsTheNewestKnownRecordForTheExactPublication() {
        val id = PublicationId(SourceId("source"), "book")
        val record = ReadingProgress(ReadingProgressId(id, "text", PublicationFormat.TEXT), ReadingLocator.Text(5,10), .5, 10)
        val other = record.copy(id = record.id.copy(publicationId = id.copy(sourceId = SourceId("other"))), progression = .9, updatedAtEpochMillis = 20)
        assertEquals(record, publicationProgress(listOf(record,other), id))
        assertEquals(record.copy(progression = .7, updatedAtEpochMillis = 30), publicationProgress(listOf(record, record.copy(progression = .7, updatedAtEpochMillis = 30)), id))
        assertNull(publicationProgress(emptyList(),id))
    }
    @Test fun readerOverrideAndReaderExitRestoreCurrentApplicationAppearance() {
        val light = ReaderAppearance(false, Color.White); val dark = ReaderAppearance(true, Color.Black)
        assertEquals(dark, resolveSystemAppearance(dark, null))
        assertEquals(light, resolveSystemAppearance(dark, light))
        assertEquals(dark, resolveSystemAppearance(light, dark))
        assertEquals(light, resolveSystemAppearance(light, null))
    }
    @Test fun navigationUsesTheSameFourDestinationsInCompactAndWideWindows() {
        assertEquals(listOf(Destination.HOME, Destination.LIBRARY, Destination.HISTORY, Destination.SEARCH, Destination.SETTINGS), applicationDestinations)
        assertFalse(applicationNavigationWide(360f)); assertFalse(applicationNavigationWide(839f)); assertTrue(applicationNavigationWide(840f))
    }
    @Test fun lightAndDarkPalettesProvideReadableTextAndButtonContrast() {
        fun contrast(a: Color,b: Color): Float { val x=a.luminance();val y=b.luminance();return (maxOf(x,y)+.05f)/(minOf(x,y)+.05f) }
        for (dark in listOf(false,true)) {
            val colors=applicationColors(dark)
            assertTrue(contrast(colors.onSurface,colors.surface)>=4.5f)
            assertTrue(contrast(colors.onBackground,colors.background)>=4.5f)
            assertTrue(contrast(colors.onPrimary,colors.primary)>=4.5f)
            assertTrue(contrast(colors.error,colors.surface)>=4.5f)
        }
    }
    @Test fun readingPanelAndSavedPlaceKeepContrastInBothThemes() {
        fun contrast(a: Color,b: Color): Float { val x=a.luminance();val y=b.luminance();return (maxOf(x,y)+.05f)/(minOf(x,y)+.05f) }
        val panel=applicationColors(true) // The panel is dark in both themes.
        assertTrue(contrast(panel.onSurface,ReadingPalette.slate)>=4.5f); assertTrue(contrast(panel.primary,ReadingPalette.slate)>=4.5f)
        // Graphical indicator: WCAG 3:1; the percentage is always available as text or state.
        assertTrue(contrast(ReadingPalette.place,ReadingPalette.slate)>=3f); assertTrue(contrast(ReadingPalette.place,ReadingPalette.strip)>=3f)
        assertTrue(contrast(ReadingPalette.place,panel.surface)>=3f)
        val light=applicationColors(false)
        for (paper in listOf(light.surface,light.background)) assertTrue(contrast(ReadingPalette.placeOnPaper,paper)>=3f)
        for (ink in coverInks) assertTrue(contrast(Color.White,ink.cloth)>=4.5f)
    }
    /** Any artwork may light a stage, so white text must pass over the light of every colour,
     * between its cells, and for the translucent white of an author line. */
    @Test fun coverLightKeepsWhiteTextLegibleForAnyArtwork() {
        fun contrast(a: Color,b: Color): Float { val x=a.luminance();val y=b.luminance();return (maxOf(x,y)+.05f)/(minOf(x,y)+.05f) }
        val steps=listOf(0f,.25f,.5f,.75f,1f)
        val colors=steps.flatMap { r -> steps.flatMap { g -> steps.map { b -> Color(r,g,b) } } }
        for (first in colors) for (second in listOf(Color.White,Color.Black,Color(1f,.9f,.6f),Color(0f,.3f,.7f))) {
            val light=stageColors(List(LIGHT_ROWS*LIGHT_COLUMNS) { if(it%2==0) first else second })
            for (cell in light+lerp(light[0],light[1],.5f)) {
                assertTrue(contrast(Color.White,cell)>=4.5f,"$first with $second")
                assertTrue(contrast(Color.White.copy(alpha=.86f).compositeOver(cell),cell)>=4.5f,"$first with $second")
                assertTrue(contrast(ReadingPalette.place,cell)>=3f,"$first with $second")
            }
        }
    }
    /** Dimming pale paper alone gives brown; it must lean on the colour the cover is known by. */
    @Test fun paleArtworkOnABlueCoverIsLitBlueRatherThanBrown() {
        val moon=Color(1f,.91f,.72f); val sky=Color(.1f,.3f,.65f)
        val light=stageColors(List(LIGHT_ROWS*LIGHT_COLUMNS) { if(it<20) moon else sky })
        assertTrue(light.first().blue>light.first().red,"${light.first()}")
        assertTrue(light.last().blue>light.last().red)
    }
    @Test fun openBookFoldNeverConfusesStartedWithUntouchedOrNearlyWithFinished() {
        assertEquals(0f,readingFold(0f,200f,4f)); assertEquals(200f,readingFold(1f,200f,4f)); assertEquals(100f,readingFold(.5f,200f,4f))
        assertEquals(4f,readingFold(.001f,200f,4f)); assertEquals(196f,readingFold(.999f,200f,4f))
        assertEquals(0f,readingFold(Float.NaN,200f,4f)); assertEquals(200f,readingFold(3f,200f,4f)); assertEquals(0f,readingFold(-1f,200f,4f))
        assertEquals(3f,readingFold(.5f,6f,4f)) // Too narrow for two slivers: plain proportion.
    }
}
