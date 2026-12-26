// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 SirOtter0 and INFINILECT contributors.
package org.infinilect.app

import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.window.Window
import javax.imageio.ImageIO
import androidx.compose.ui.window.application
import org.infinilect.app.reader.pdf.isPdfWorker
import org.infinilect.app.reader.pdf.runPdfWorker

fun main(arguments: Array<String>) {
    if (isPdfWorker(arguments)) runPdfWorker() else runApplication()
}

// Compose otherwise calls exitProcess immediately after window disposal. A late X11 event
// can then deadlock AWT-XAWT and the libGLX finalizer on the Xlib display lock.
private fun runApplication() = application(exitProcessOnExit = false) {
    val sources = remember { createApplicationSources() }
    val picker = remember { org.infinilect.app.imports.DesktopLocalFilePicker() }
    DisposableEffect(sources) { onDispose { sources.close() } }
    val scope = rememberCoroutineScope()
    val bookIcon = remember {
        val resource = requireNotNull(Thread.currentThread().contextClassLoader.getResource("icons/book.png"))
        BitmapPainter(ImageIO.read(resource).toComposeImageBitmap())
    }
    Window(icon = bookIcon, onCloseRequest = {
        sources.close()
        scope.launch {
            // A quick close must drain the final global preference choice before process exit.
            sources.awaitPreferencesClosed()
            withTimeoutOrNull(3_000) { sources.awaitProgressClosed() }
            exitApplication()
        }
    }, title = "INFINILECT") {
        App(sources,localFilePicker=picker)
    }
}
