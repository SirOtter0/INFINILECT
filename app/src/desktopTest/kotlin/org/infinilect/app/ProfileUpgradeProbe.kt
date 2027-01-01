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
import org.infinilect.app.reader.page.*
import org.infinilect.app.reader.pdf.smallPdf
import org.infinilect.app.updates.*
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
        val pages = FilePageReaderSettingsStore(profile.resolve(PAGE_SETTINGS_DIRECTORY_NAME))
        val layout = PageReaderPreferences(PageReaderSettings(PageReadingMode.PAGED_RTL, PageLayout.DOUBLE, PageFit.WIDTH), 145)
        val updates = GitHubUpdates(sandbox.resolve("cache"), object : UpdateInstaller {
            override val installationSupported = false
            override val installed = InstalledUpdateBuild(version, if (version == "0.1.0") 2L else DESKTOP_BUILD.versionCode, android = false)
            override suspend fun inspect(file: Path): ApkIdentity = error("Unexpected APK inspection")
            override suspend fun handoff(file: Path): InstallHandoff = error("Unexpected installation")
            override suspend fun automaticAllowed() = false
            override fun requestPermission() = error("Unexpected permission request")
            override fun openOfficialPage() = error("Unexpected navigation")
        }, preferencesDirectory = profile.resolve("updates-v1"))
        val options = UpdatePreferences(UpdateChannel.BETA, true, 200, 190, UpdateStage.CURRENT, "v0.1.0")
        val progress = FileReadingProgressStore(progressPath)
        val db = SqlCollectionsStore({ desktopCollectionsDriver(desktopCollectionsFile(progressPath)) })
        val source = OfflineFixtureSource()
        val text = source.add(PublicationFormat.TEXT)
        val book = source.add(PublicationFormat.EPUB)
        val comic = source.add(PublicationFormat.CBZ)
        val pdf = source.add(PublicationFormat.PDF, bytes = smallPdf(count = 4))
        val books = listOf(text, book, comic, pdf)
        val snapshot = PublicationSnapshot.from(text)
        val owner = OfflineFixtureOwner(sandbox.resolve("work"), source, realPdf = true)
        val downloads = FileOfflineDownloads(profile.resolve(OFFLINE_DIRECTORY), listOf(source), owner.validator)
        val imports = FileLocalPublicationSource(profile.resolve(IMPORT_DIRECTORY_NAME), owner.text, owner.epub, owner.pages, pdf = owner.pdf)
        fun positions(advanced: Boolean): List<ReadingProgress> {
            val content = source.data.getValue(text.id).second.decodeToString()
            val length = content.codePointCount(0, content.length).toLong()
            val offset = if (advanced) 19L else 7L
            val page = if (advanced) 2 else 1
            val time = if (advanced) 200L else 100L
            fun id(p: Publication) = ReadingProgressId(p.id, p.resources.single().key, p.resources.single().format)
            // CBZ uses the logical page sequence, not the archive's resource key.
            return listOf(
                ReadingProgress(id(text), ReadingLocator.Text(offset, length), offset.toDouble() / length, time),
                ReadingProgress(id(book), ReadingLocator.Epub(EpubEntryPath("OPS/chapter.xhtml"),
                    listOf(0), page * 3L, page * .25), page * .25, time),
                ReadingProgress(ReadingProgressId(comic.id, "page-sequence", PublicationFormat.PAGES),
                    ReadingLocator.Page("cbz-page-000$page", page, .5), (page + .5) / 10, time),
                ReadingProgress(id(pdf), ReadingLocator.Page("pdf-page-$page", page, 0.0), page / 3.0, time),
            )
        }
        try {
            if (seed) {
                check(appearance.savePreferences(preferences) && reader.save(epub))
                value(db.library.put(snapshot, 1))
                value(db.history.recordOpened(snapshot, 2))
                val tag = value(db.library.createTag("Ciència 📚"))
                value(db.library.organize(setOf(text.id), LibraryOrganizationChange(LibraryReadingState.PAUSED, true, setOf(tag.id))))
                for (entry in positions(false)) check(progress.save(entry))
                check(pages.save(layout))
                updates.savePreferences(options)
                for ((publication, extension) in books.zip(listOf("txt", "epub", "cbz", "pdf"))) {
                    imports.import(LocalFileSelection("prova.$extension") { source.loadResource(publication.resources.single()) })
                }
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
            for (expected in positions(phase == "reopen")) {
                check(progress.get(expected.id) == expected) { "Position mismatch in $phase for ${expected.id.format}" }
            }
            check(pages.load() == layout && updates.loadPreferences() == options)
            val imported = imports.search("*", null).publications
            check(imported.size == books.size)
            val importedBytes = books.associate { publication ->
                val format = publication.resources.single().format
                val item = imported.single { it.resources.single().format == format }
                format to imports.loadResource(item.resources.single()).readBytes(1024 * 1024)
            }
            val saved = downloads.load()
            check(!saved.damagedRecords && saved.entries.size == books.size)
            for (p in books) {
                val entry = saved.entries.single { it.id == p.id }
                check(entry.status == DownloadStatus.DOWNLOADED && entry.resource == p.resources.single())
                val copy = checkNotNull(downloads.acquire(p.id)) // also verifies the recorded SHA-256
                try {
                    val bytes = copy.loader.load(copy.publication.resources.single()).readBytes(1024 * 1024)
                    check(copy.publication.id == p.id && bytes.size.toLong() == entry.size)
                    check(bytes.contentEquals(importedBytes.getValue(entry.format)))
                    if (seed) check(bytes.contentEquals(source.data.getValue(p.id).second))
                    println("retained ${entry.format} ${checkNotNull(entry.sha256)}")
                } finally { copy.close() }
            }
            check(calls == (source.opens to source.metadataCalls))
            if (phase == "upgrade") for (entry in positions(true)) check(progress.save(entry))
        } finally {
            updates.close()
            imports.close()
            downloads.close()
            owner.close()
            db.close()
        }
        println("$phase OK: profile, languages, EPUB, pages, updater, library, history, tag, favorite, state, four imports, four locators and offline formats")
    }
}
