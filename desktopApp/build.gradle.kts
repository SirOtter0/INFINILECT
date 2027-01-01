// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 SirOtter0 and INFINILECT contributors.
plugins {
    kotlin("jvm")
    kotlin("plugin.compose")
    id("org.jetbrains.compose")
}
kotlin { jvmToolchain(21) }
dependencies {
    implementation(project(":app"))
    implementation(compose.desktop.currentOs)
}
compose.desktop {
    application {
        mainClass = "org.infinilect.app.MainKt"
        nativeDistributions {
            windows.iconFile.set(project.file("icons/book.ico"))
            linux.iconFile.set(project.file("src/main/resources/icons/book.png"))
            macOS.iconFile.set(project.file("icons/book.icns"))
            // Windows executable metadata requires numeric version components.
            // The launchers of both systems take the same number (tools/distribution.py).
            packageVersion = project.version.toString().substringBefore('-')
            // The bundled runtime must support Ktor's Java engine and SQLite JDBC.
            modules("java.net.http", "java.sql", "java.xml", "java.desktop")
        }
    }
}
