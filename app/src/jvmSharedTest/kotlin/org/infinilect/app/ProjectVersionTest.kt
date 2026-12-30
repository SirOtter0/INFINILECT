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

    @Test fun maintenanceBuildIsNewerThanTheFirstRelease() {
        val installed = checkNotNull(ReleaseVersion.parse(DESKTOP_BUILD.versionName, installed = true))
        assertTrue(installed > checkNotNull(ReleaseVersion.parse("v0.1.0")))
        assertEquals(ReleaseVersion.parse("v0.1.1"), installed)
        assertFalse(DESKTOP_BUILD.android)
        assertEquals(3L, DESKTOP_BUILD.versionCode)
    }
}
