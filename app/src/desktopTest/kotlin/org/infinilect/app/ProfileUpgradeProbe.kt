// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 SirOtter0 and INFINILECT contributors.
package org.infinilect.app

import java.nio.file.Path
import kotlinx.coroutines.runBlocking
import org.infinilect.app.collections.*
import org.infinilect.app.downloads.*
import org.infinilect.app.imports.*
import org.infinilect.app.progress.*
import org.infinilect.app.reader.epub.*
import org.infinilect.app.ui.*
import org.infinilect.core.*

/**
 * Invoked in separate processes by tools/test_profile_upgrade.py. Production
 * classes must come from the specified portable JARs, never build/classes/main.
 * Uses synthetic publications only, with no network or access to a real profile.
 */
object ProfileUpgradeProbe {
    private fun <T> value(result: LocalStoreResult<T>): T {
        check(result is LocalStoreResult.Success) { "Collection operation failed: $result" }
        return result.value
    }

    @JvmStatic fun main(args: Array<String>) = runBlocking {
        val (phase, version, directory) = args
        check(phase in setOf("seed", "upgrade", "reopen", "restore"))
        val seed = phase == "seed"
        val sandbox = Path.of(directory).toRealPath()
        val progressPath = checkNotNull(desktopProgressDirectory())
        val profile = sandbox.resolve("data/org.infinilect.app")
        check(progressPath == profile.resolve(PROGRESS_DIRECTORY_NAME))
        for ((type, name) in listOf(SqlCollectionsStore::class.java to "app-desktop", Publication::class.java to "core-jvm")) {
            val jar = Path.of(type.protectionDomain.codeSource.location.toURI())
            check(jar.fileName.toString().startsWith("$name-$version-") && jar.toString().endsWith(".jar"))
            println("$phase loaded ${jar.fileName}")
        }

        val preferences = ApplicationPreferences(ApplicationThemeMode.DARK,
            LocalProfile("Prova", "ES", "ca", true), readingLanguage = "es")
        val epub = EpubReaderPreferences(EpubReaderSettings(translationTarget = "es"), 123)
        val appearance = FileApplicationAppearanceStore(profile.resolve(APPLICATION_APPEARANCE_DIRECTORY))
        val reader = FileEpubReaderSettingsStore(profile.resolve(EPUB_SETTINGS_DIRECTORY_NAME))
        val progress = FileReadingProgressStore(progressPath)
        val db = SqlCollectionsStore({ desktopCollectionsDriver(desktopCollectionsFile(progressPath)) })
        val source = OfflineFixtureSource()
        val formats = listOf(PublicationFormat.TEXT, PublicationFormat.EPUB, PublicationFormat.CBZ, PublicationFormat.PDF)
        val books = formats.map { source.add(it) }
        val text = books.first()
        val snapshot = PublicationSnapshot.from(text)
        val owner = OfflineFixtureOwner(sandbox.resolve("work"), source)
        val downloads = FileOfflineDownloads(profile.resolve(OFFLINE_DIRECTORY), listOf(source), owner.validator)
        val imports = FileLocalPublicationSource(profile.resolve(IMPORT_DIRECTORY_NAME), owner.text, owner.epub, owner.pages)
        fun position(offset: Long) = ReadingProgress(
            ReadingProgressId(text.id, text.resources.single().key, PublicationFormat.TEXT),
            ReadingLocator.Text(offset, 50), offset / 50.0, 100 + offset)
        try {
            if (seed) {
                check(appearance.savePreferences(preferences) && reader.save(epub))
                value(db.library.put(snapshot, 1))
                value(db.history.recordOpened(snapshot, 2))
                val tag = value(db.library.createTag("Ciència 📚"))
                value(db.library.organize(setOf(text.id), LibraryOrganizationChange(LibraryReadingState.PAUSED, true, setOf(tag.id))))
                check(progress.save(position(7)))
                imports.import(LocalFileSelection("prova.txt") { source.loadResource(text.resources.single()) })
                check(downloads.load().entries.isEmpty())
                for (p in books) {
                    val pending = downloads.pending(downloads.offers(p.id).single())
                    check(downloads.download(pending, {}, {}).status == DownloadStatus.DOWNLOADED)
                }
            }

            source.online = false
            val calls = source.opens to source.metadataCalls
            check(appearance.loadPreferences() == preferences && reader.load() == epub)
            check(value(db.history.listRecent()) == listOf(HistoryEntry(snapshot, 2)))
            val tag = value(db.library.tags()).single()
            check(tag.name == "Ciència 📚")
            check(value(db.library.list()).single() == LibraryEntry(
                snapshot, 1, 2, LibraryReadingState.PAUSED, stateIsExplicit = true, favorite = true, tags = listOf(tag)))
            val expected = position(if (phase == "reopen") 19 else 7)
            check(progress.get(expected.id) == expected)
            val imported = imports.search("*", null).publications.single()
            val payload = imports.loadResource(imported.resources.single()).readBytes(65536)
            check(payload.contentEquals(source.data.getValue(text.id).second))
            val saved = downloads.load()
            check(!saved.damagedRecords && saved.entries.size == books.size)
            for (p in books) {
                val entry = saved.entries.single { it.id == p.id }
                check(entry.status == DownloadStatus.DOWNLOADED && entry.resource == p.resources.single())
                val copy = checkNotNull(downloads.acquire(p.id)) // also verifies the recorded SHA-256
                try {
                    val bytes = copy.loader.load(copy.publication.resources.single()).readBytes(1024 * 1024)
                    check(copy.publication.id == p.id && bytes.size.toLong() == entry.size)
                    if (seed) check(bytes.contentEquals(source.data.getValue(p.id).second))
                    println("retained ${entry.format} ${checkNotNull(entry.sha256)}")
                } finally { copy.close() }
            }
            check(calls == (source.opens to source.metadataCalls))
            if (phase == "upgrade") check(progress.save(position(19)))
        } finally {
            imports.close()
            downloads.close()
            owner.close()
            db.close()
        }
        println("$phase OK: profile, languages, EPUB settings, library, history, tag, favorite, state, progress, import, four offline formats")
    }
}
