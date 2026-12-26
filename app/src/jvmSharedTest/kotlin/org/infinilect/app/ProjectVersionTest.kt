// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 SirOtter0 and INFINILECT contributors.
package org.infinilect.app

import kotlin.test.*
import org.infinilect.app.network.PROJECT_USER_AGENT
import org.infinilect.app.updates.INSTALLED_DESKTOP_VERSION

/** The version is written by hand in two constants. A stale one makes Desktop offer the
 * release that is already installed. */
class ProjectVersionTest {
    private val built=checkNotNull(System.getProperty("infinilect.version")) {"app/build.gradle.kts passes the project version to the tests"}

    @Test fun desktopReportsTheVersionBeingBuilt() = assertEquals(built,INSTALLED_DESKTOP_VERSION)

    @Test fun catalogsReceiveTheVersionBeingBuilt() = assertEquals("INFINILECT/$built",PROJECT_USER_AGENT.substringBefore(" "))
}
