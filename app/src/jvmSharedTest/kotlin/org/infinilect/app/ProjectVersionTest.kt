// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 SirOtter0 and INFINILECT contributors.
package org.infinilect.app

import kotlin.test.*
import org.infinilect.app.network.PROJECT_USER_AGENT
import org.infinilect.app.updates.DESKTOP_BUILD
import org.infinilect.app.updates.ReleaseVersion

/** Both host suites check the build that supplies update metadata and catalog requests. */
class ProjectVersionTest {
    private val built=checkNotNull(System.getProperty("infinilect.version")) {"app/build.gradle.kts passes the project version to the tests"}

    @Test fun desktopReportsTheVersionBeingBuilt() = assertEquals(built, DESKTOP_BUILD.versionName)

    @Test fun catalogsReceiveTheVersionBeingBuilt() = assertEquals("INFINILECT/$built",PROJECT_USER_AGENT.substringBefore(" "))

    @Test fun aDevelopmentBuildSitsBetweenTheMaintenanceReleasesAndItsOwn() {
        val installed = checkNotNull(ReleaseVersion.parse(DESKTOP_BUILD.versionName, installed = true))
        assertTrue(installed.snapshot); assertNull(ReleaseVersion.parse(DESKTOP_BUILD.versionName), "Never offered as an update")
        for (older in listOf("v0.1.0", "v0.1.1", "v0.1.9")) assertTrue(installed > checkNotNull(ReleaseVersion.parse(older)), older)
        for (newer in listOf("v0.2.0-beta.1", "v0.2.0")) assertTrue(installed < checkNotNull(ReleaseVersion.parse(newer)), newer)
        assertFalse(DESKTOP_BUILD.android)
        // v0.1.1 keeps code 3. Codes 4 to 9 stay free for another maintenance release.
        assertEquals(10L, DESKTOP_BUILD.versionCode)
    }
}
