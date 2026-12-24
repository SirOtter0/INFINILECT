// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 SirOtter0 and INFINILECT contributors.
package org.infinilect.app

import java.lang.reflect.InvocationTargetException
import javax.swing.SwingUtilities
import org.junit.rules.TestRule
import org.junit.runner.Description
import org.junit.runners.model.Statement

/** Runs each test on the UI thread, where a desktop window composes and lays out.
 *
 * Compose also updates its layout bookkeeping from timers on that thread, without locks. A scene
 * driven from any other thread can collide with them and fail at random with "LayoutNode not
 * found in RectList". Every test class that creates an ImageComposeScene needs this rule. */
class UiThread : TestRule {
    override fun apply(base: Statement, description: Description) = object : Statement() {
        override fun evaluate() {
            try { SwingUtilities.invokeAndWait { base.evaluate() } }
            catch (e: InvocationTargetException) { throw e.targetException }
        }
    }
}
