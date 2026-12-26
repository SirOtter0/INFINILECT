// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 SirOtter0 and INFINILECT contributors.
package org.infinilect.app.cache

import org.infinilect.app.fixturePath

import java.nio.file.Paths
import kotlin.test.*

class DesktopCacheDirectoryTest {
    @Test fun linuxUsesAbsoluteXdgApplicationNamespace() {
        assertEquals(Paths.get(fixturePath("private/cache/org.infinilect.app/resource-cache-v1")),
            desktopCacheDirectory("Linux", fixturePath("users/me"), mapOf("XDG_CACHE_HOME" to fixturePath("private/cache"))))
    }
    @Test fun relativeXdgFallsBackToHomeNotWorkingTree() {
        assertEquals(Paths.get(fixturePath("users/me/.cache/org.infinilect.app/resource-cache-v1")),
            desktopCacheDirectory("Linux", fixturePath("users/me"), mapOf("XDG_CACHE_HOME" to "repo/cache")))
        assertNull(desktopCacheDirectory("Linux", "relative-home", emptyMap()))
    }
    @Test fun macUsesPerUserLibraryCaches() {
        assertEquals(Paths.get(fixturePath("users/me/Library/Caches/org.infinilect.app/resource-cache-v1")),
            desktopCacheDirectory("Mac OS X", fixturePath("users/me"), emptyMap()))
    }
    @Test fun windowsSelectsLocalAppDataAndNeverRelativePath() {
        // Exercise the Windows policy using absolute paths on the test host.
        assertEquals(Paths.get(fixturePath("local/org.infinilect.app/resource-cache-v1")),
            desktopCacheDirectory("Windows 11", fixturePath("users/me"), mapOf("LOCALAPPDATA" to fixturePath("local"))))
        assertEquals(Paths.get(fixturePath("users/me/AppData/Local/org.infinilect.app/resource-cache-v1")),
            desktopCacheDirectory("Windows 11", fixturePath("users/me"), mapOf("LOCALAPPDATA" to "relative")))
    }
}
