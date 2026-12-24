// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 SirOtter0 and INFINILECT contributors.
package org.infinilect.app

import javax.swing.SwingUtilities
import kotlin.test.*
import org.junit.runner.Description
import org.junit.runners.model.Statement

class UiThreadTest {
    private fun run(body: () -> Unit) = UiThread().apply(object : Statement() { override fun evaluate() = body() }, Description.EMPTY).evaluate()

    @Test fun testBodyRunsOnTheUiThread() {
        var onUiThread = false
        run { onUiThread = SwingUtilities.isEventDispatchThread() }
        assertTrue(onUiThread)
    }
    @Test fun failuresReachJUnitUnwrapped() {
        val failure = AssertionError("expected")
        assertSame(failure, assertFailsWith<AssertionError> { run { throw failure } })
    }
}
