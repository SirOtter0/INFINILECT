package org.infinilect.app

import java.nio.file.Paths

/** A synthetic absolute path in the test host's filesystem syntax. */
internal fun fixturePath(relative: String): String =
    Paths.get(System.getProperty("java.io.tmpdir")).toAbsolutePath().resolve(relative).toString()
