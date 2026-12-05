// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 SirOtter0 and INFINILECT contributors.
package org.infinilect.app.reader.epub

import org.infinilect.app.fixturePath

import java.nio.file.Path
import kotlin.test.*
import org.infinilect.app.progress.desktopProgressDirectory

class DesktopEpubSettingsDirectoryTest {
    private data class Case(val os: String, val home: String, val environment: Map<String, String>, val expected: String)
    @Test fun settingsUsePersistentDataPolicySeparatelyFromCacheAndProgress() {
        for ((os, home, environment, expected) in listOf(
            Case("Linux", fixturePath("user"), mapOf("XDG_DATA_HOME" to fixturePath("data")), fixturePath("data/org.infinilect.app")),
            Case("Mac OS X", fixturePath("user"), emptyMap(), fixturePath("user/Library/Application Support/org.infinilect.app")),
            Case("Windows", fixturePath("user"), mapOf("LOCALAPPDATA" to fixturePath("local")), fixturePath("local/org.infinilect.app")),
        )) {
            val progress = assertNotNull(desktopProgressDirectory(os, home, environment))
            val settings = progress.parent.resolve(EPUB_SETTINGS_DIRECTORY_NAME)
            assertEquals(Path.of(expected).resolve(EPUB_SETTINGS_DIRECTORY_NAME), settings)
            assertTrue(settings.isAbsolute); assertNotEquals(progress, settings)
        }
    }
    @Test fun relativeEnvironmentCannotTurnPreferencesIntoCwdStorage() {
        val directory = assertNotNull(desktopProgressDirectory("Linux", fixturePath("user"), mapOf("XDG_DATA_HOME" to "relative"))).parent.resolve(EPUB_SETTINGS_DIRECTORY_NAME)
        assertEquals(Path.of(fixturePath("user/.local/share/org.infinilect.app/epub-reader-preferences-v1")), directory)
        assertNull(desktopProgressDirectory("Linux", "relative", emptyMap()))
    }
}
