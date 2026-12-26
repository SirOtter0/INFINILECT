// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 SirOtter0 and INFINILECT contributors.
package org.infinilect.app.covers

import java.nio.file.Files
import kotlinx.coroutines.runBlocking
import org.infinilect.app.cache.DiskResourceCache
import org.infinilect.app.network.createSources
import org.infinilect.core.*
import kotlin.test.*

class DesktopCoverSlotsTest {
    @Test fun aMaximizedWindowHasRoomForItsCovers() = runBlocking {
        val directory = Files.createTempDirectory("infinilect-cover-slots")
        val sources = createSources(DiskResourceCache(directory.resolve("cache")), directory.resolve("progress"),
            textDirectory = directory.resolve("text"), epubDirectory = directory.resolve("epub"))
        try {
            val covers = assertNotNull(sources.covers)
            repeat(100) { covers.acquire(PublicationId(SourceId("original"), "book-$it")) }
            assertEquals(96, covers.retainedEntries())
        } finally { sources.close(); directory.toFile().deleteRecursively() }
    }
}
