// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 SirOtter0 and INFINILECT contributors.
package org.infinilect.app

import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import kotlinx.coroutines.*
import kotlinx.coroutines.test.*
import org.infinilect.app.discovery.*
import org.infinilect.app.downloads.*
import org.infinilect.app.ui.*
import org.infinilect.core.*
import java.nio.file.Path
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.test.*
import org.junit.Rule

/** Actual shared dialogs/controls at narrow, large-font sizes. Not a physical Android test. */
@OptIn(ExperimentalComposeUiApi::class,ExperimentalCoroutinesApi::class)
class CatalogPublicationUiTest {
    @get:Rule val uiThread = UiThread()
    private val id=PublicationId(SourceId("catalog-fixture"),"101")
    private val book=Publication(id,"Original metadata 世界",PublicationType.DOCUMENT,sourceUrl="https://es.wikisource.org/wiki/Original")
    private fun table(language:String):LocalizedStrings {
        val xml=DocumentBuilderFactory.newInstance().apply {setFeature("http://apache.org/xml/features/disallow-doctype-decl",true)}.newDocumentBuilder()
            .parse(Path.of("src/commonMain/composeResources",if(language=="en")"values" else "values-$language","strings.xml").toFile()).getElementsByTagName("string")
        val values=(0 until xml.length).associate {i->val e=xml.item(i) as org.w3c.dom.Element;e.getAttribute("name") to e.textContent}
        return LocalizedStrings(UiText.entries.associateWith {values.getValue(it.name.lowercase())},localeTag=language)
    }
    private fun nodes(scene:ImageComposeScene):List<SemanticsNode> {
        fun walk(node:SemanticsNode):List<SemanticsNode> = listOf(node)+node.children.flatMap(::walk)
        return scene.semanticsOwners.flatMap {walk(it.unmergedRootSemanticsNode)}
    }
    private fun contains(node:SemanticsNode,label:String):Boolean =
        node.config.getOrNull(SemanticsProperties.Text).orEmpty().any {it.text==label} || node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().contains(label) || node.children.any {contains(it,label)}
    private fun action(scene:ImageComposeScene,label:String)=nodes(scene).last {it.config.contains(SemanticsActions.OnClick) && contains(it,label)}
    private fun text(scene:ImageComposeScene)=nodes(scene).flatMap {it.config.getOrNull(SemanticsProperties.Text).orEmpty()}.map {it.text}

    @Test fun pendingMetadataAndExplicitBrowserActionReactToThreeLanguagesWithoutRefetching()=runTest {
        val dispatcher=StandardTestDispatcher(testScheduler);val gate=CompletableDeferred<Unit>();var calls=0;var reads=0
        val source=object:CatalogPublicationSource {override suspend fun catalogInfo(id:PublicationId):CatalogPublicationInfo {
            calls++;gate.await();return CatalogPublicationInfo(CatalogPageKind.UNKNOWN,CatalogEpubState.POTENTIAL,officialUrl=book.sourceUrl,authorized=true,metadata=book.copy(authors=listOf("Original resolved creator")))
        }}
        val tables=listOf("en","es","ca").associateWith(::table);var language by mutableStateOf("en");var dark by mutableStateOf(false)
        val opened=mutableListOf<String>();val browser=object:UriHandler {override fun openUri(uri:String){opened+=uri}}
        val scene=ImageComposeScene(320,720,Density(1f,1.8f),coroutineContext=dispatcher)
        var frame=0L;fun draw(){repeat(8){runCurrent();scene.render(++frame*16_666_667L).close()};runCurrent()}
        try {
            scene.setContent {CompositionLocalProvider(LocalAppStrings provides tables.getValue(language),LocalUriHandler provides browser) {
                ApplicationTheme(if(dark) ApplicationThemeMode.DARK else ApplicationThemeMode.LIGHT) {
                    PublicationDetails(book,"Wikisource (es)",close={},catalog=source) {PublicationReadAction(null){reads++}}
                }
            }}
            draw();assertTrue(action(scene,tables.getValue("en")[UiText.UI_START_READING]).config.contains(SemanticsProperties.Disabled))
            assertTrue(tables.getValue("en")[UiText.WIKI_CATALOG_CHECKING] in text(scene));assertEquals(1,calls);assertTrue(opened.isEmpty())
            gate.complete(Unit);draw()
            for(code in listOf("en","es","ca")) {
                language=code;dark=!dark;draw();val strings=tables.getValue(code)
                assertTrue(strings[UiText.WIKI_KIND_UNKNOWN] in text(scene));assertFalse(strings[UiText.WIKI_KIND_WORK] in text(scene))
                assertTrue(strings[UiText.WIKI_EPUB_POTENTIAL] in text(scene));assertTrue("Original resolved creator" in text(scene))
                assertFalse(action(scene,strings[UiText.UI_START_READING]).config.contains(SemanticsProperties.Disabled))
                // Large localized explanations can place the link below the viewport.
                // Exercise the real scroll action; keep the 48px accessibility assertion.
                repeat(3) {
                    if(action(scene,strings[UiText.WIKI_OFFICIAL_PAGE]).boundsInRoot.height<48f) {
                        val scroll=nodes(scene).first{it.config.contains(SemanticsActions.ScrollBy)}
                        assertTrue(scroll.config[SemanticsActions.ScrollBy].action!!.invoke(0f,120f));draw()
                    }
                }
                val official=action(scene,strings[UiText.WIKI_OFFICIAL_PAGE]);assertTrue(official.boundsInRoot.height>=48f)
                assertTrue(opened.size==if(code=="en")0 else if(code=="es")1 else 2)
                assertTrue(official.config[SemanticsActions.OnClick].action!!.invoke())
                assertEquals(book.sourceUrl,opened.last());assertEquals(1,calls)
            }
            assertEquals(0,reads)
        }finally{gate.complete(Unit);scene.close();runCurrent()}
    }

    @Test fun lateNonCooperativeMetadataCannotEnableActionsForAnotherPage()=runTest {
        val dispatcher=StandardTestDispatcher(testScheduler);val gate=CompletableDeferred<Unit>();var current by mutableStateOf(book)
        val second=book.copy(id=PublicationId(id.sourceId,"202"),title="Other original metadata")
        val source=object:CatalogPublicationSource {override suspend fun catalogInfo(id:PublicationId):CatalogPublicationInfo {
            if(id.localId=="101")withContext(NonCancellable){gate.await()}
            return if(id.localId=="101")CatalogPublicationInfo(CatalogPageKind.WORK,CatalogEpubState.POTENTIAL,authorized=true)
                else CatalogPublicationInfo(CatalogPageKind.AUTHOR,CatalogEpubState.WEB_ONLY)
        }}
        val strings=table("ca");val scene=ImageComposeScene(360,640,Density(1f,1.5f),coroutineContext=dispatcher)
        var frame=0L;fun draw(){repeat(8){runCurrent();scene.render(++frame*16_666_667L).close()};runCurrent()}
        try {
            scene.setContent {CompositionLocalProvider(LocalAppStrings provides strings) {ApplicationTheme(ApplicationThemeMode.DARK) {
                PublicationDetails(current,"Wikisource (ca)",close={},catalog=source) {PublicationReadAction(null){error("Catalog-only page is not readable")}}
            }}}
            draw();current=second;draw()
            assertTrue(strings[UiText.WIKI_KIND_AUTHOR] in text(scene))
            assertTrue(action(scene,strings[UiText.UI_START_READING]).config.contains(SemanticsProperties.Disabled))
            gate.complete(Unit);draw()
            assertTrue(strings[UiText.WIKI_KIND_AUTHOR] in text(scene));assertFalse(strings[UiText.WIKI_KIND_WORK] in text(scene))
            assertTrue(action(scene,strings[UiText.UI_START_READING]).config.contains(SemanticsProperties.Disabled))
        }finally{gate.complete(Unit);scene.close();runCurrent()}
    }

    @Test fun explicitCompatibilityCheckShowsConsentAndNeverRunsDuringComposition()=runTest {
        val dispatcher=StandardTestDispatcher(testScheduler);val gate=CompletableDeferred<Unit>();var checks=0
        val source=object:CatalogPublicationSource {
            override val canCheckEpub=true
            override suspend fun catalogInfo(id:PublicationId)=CatalogPublicationInfo(CatalogPageKind.TEXT,CatalogEpubState.POTENTIAL,authorized=true)
            override suspend fun checkEpub(id:PublicationId):CatalogPublicationInfo {checks++;gate.await();return CatalogPublicationInfo(CatalogPageKind.TEXT,CatalogEpubState.VALIDATED,authorized=true)}
        }
        val strings=table("es");val scene=ImageComposeScene(360,720,Density(1f,1.5f),coroutineContext=dispatcher)
        var frame=0L;fun draw(){repeat(8){runCurrent();scene.render(++frame*16_666_667L).close()};runCurrent()}
        try {
            scene.setContent {CompositionLocalProvider(LocalAppStrings provides strings) {ApplicationTheme(ApplicationThemeMode.DARK) {
                PublicationDetails(book,"Wikisource (es)",close={},catalog=source){PublicationReadAction(null){}}
            }}}
            draw();assertEquals(0,checks);assertTrue(strings[UiText.WIKI_CHECK_CONSENT] in text(scene))
            assertFalse(strings[UiText.UI_FORMAT_CHECKED_WHEN_OPENING] in text(scene))
            action(scene,strings[UiText.WIKI_CHECK_EPUB]).config[SemanticsActions.OnClick].action!!.invoke();draw()
            assertEquals(1,checks);assertTrue(strings[UiText.WIKI_CHECKING_EPUB] in text(scene))
            assertTrue(action(scene,strings[UiText.UI_START_READING]).config.contains(SemanticsProperties.Disabled))
            gate.complete(Unit);draw();assertTrue(strings[UiText.WIKI_EPUB_VALIDATED] in text(scene));assertTrue(strings[UiText.WIKI_RIGHTS_VERIFIED] in text(scene))
            assertFalse(action(scene,strings[UiText.UI_START_READING]).config.contains(SemanticsProperties.Disabled));assertEquals(1,checks)
        }finally{gate.complete(Unit);scene.close();runCurrent()}
    }

    @Test fun reviewingRightsCannotImplicitlyStartAnExportWhenANewGrantAppears()=runTest {
        val dispatcher=StandardTestDispatcher(testScheduler);var metadata=0;var checks=0
        val source=object:CatalogPublicationSource {
            override val canCheckEpub=true
            override suspend fun catalogInfo(id:PublicationId)=CatalogPublicationInfo(CatalogPageKind.TEXT,CatalogEpubState.POTENTIAL,authorized=metadata++>0)
            override suspend fun checkEpub(id:PublicationId):CatalogPublicationInfo {checks++;return CatalogPublicationInfo(CatalogPageKind.TEXT,CatalogEpubState.VALIDATED,authorized=true)}
        }
        val strings=table("es");val scene=ImageComposeScene(360,720,Density(1f,1.5f),coroutineContext=dispatcher)
        var frame=0L;fun draw(){repeat(8){runCurrent();scene.render(++frame*16_666_667L).close()};runCurrent()}
        try {
            scene.setContent {CompositionLocalProvider(LocalAppStrings provides strings) {ApplicationTheme(ApplicationThemeMode.DARK) {
                PublicationDetails(book,"Wikisource (es)",close={},catalog=source){PublicationReadAction(null){}}
            }}}
            draw();assertEquals(0,checks)
            action(scene,strings[UiText.WIKI_RECHECK_RIGHTS]).config[SemanticsActions.OnClick].action!!.invoke();draw()
            assertEquals(0,checks);assertEquals(2,metadata)
            assertTrue(strings[UiText.WIKI_RIGHTS_VERIFIED] in text(scene))
            assertTrue(strings[UiText.WIKI_CHECK_CONSENT] in text(scene))
        }finally{scene.close();runCurrent()}
    }

    private fun TestScope.details(strings:LocalizedStrings,answer:suspend()->CatalogPublicationInfo,check:(ImageComposeScene,()->Unit)->Unit) {
        val dispatcher=StandardTestDispatcher(testScheduler);val scene=ImageComposeScene(320,2400,Density(1f,1.8f),coroutineContext=dispatcher)
        val source=object:CatalogPublicationSource {override suspend fun catalogInfo(id:PublicationId)=answer()}
        var frame=0L;val draw={repeat(8){runCurrent();scene.render(++frame*16_666_667L).close()};runCurrent()}
        try {
            scene.setContent {CompositionLocalProvider(LocalAppStrings provides strings) {ApplicationTheme(ApplicationThemeMode.LIGHT) {
                PublicationDetails(book,"Project Gutenberg",close={},catalog=source){PublicationReadAction(null){}}
            }}}
            draw();check(scene,draw)
        }finally{scene.close();runCurrent()}
    }
    @Test fun aBookCatalogSeparatesItsFileItsUsStatusAndTheReadersCountry()=runTest {
        val page="https://www.gutenberg.org/ebooks/84"
        for(strings in listOf("en","es","ca").map(::table)) {
            fun known(epub:CatalogEpubState,rights:CatalogRightsState)=CatalogPublicationInfo(null,epub,officialUrl=page,authorized=epub==CatalogEpubState.ADVERTISED && rights==CatalogRightsState.US_PUBLIC_DOMAIN,rightsState=rights,subjects=listOf("Gothic fiction","Science fiction"))
            fun readable(scene:ImageComposeScene)=!action(scene,strings[UiText.UI_START_READING]).config.contains(SemanticsProperties.Disabled)
            details(strings,{known(CatalogEpubState.ADVERTISED,CatalogRightsState.US_PUBLIC_DOMAIN)}) {scene,_->
                val shown=text(scene);assertEquals(1,shown.count {it==strings[UiText.CATALOG_EPUB_ADVERTISED]});assertEquals(1,shown.count {it==strings[UiText.CATALOG_RIGHTS_US_PUBLIC_DOMAIN]})
                assertTrue("EPUB" in shown);assertTrue("Gothic fiction; Science fiction" in shown);assertTrue(readable(scene))
                assertTrue(strings[UiText.WIKI_OFFICIAL_PAGE] in shown);assertFalse(strings[UiText.WIKI_CHECK_EPUB] in shown);assertFalse(strings[UiText.WIKI_KIND_UNKNOWN] in shown)
            }
            details(strings,{known(CatalogEpubState.ADVERTISED,CatalogRightsState.COPYRIGHTED)}) {scene,_->
                assertTrue(strings[UiText.CATALOG_RIGHTS_COPYRIGHTED] in text(scene));assertFalse(readable(scene))
            }
            // Rights are only looked up for a file that can be used: nothing is claimed about them here.
            for(epub in listOf(CatalogEpubState.TOO_LARGE,CatalogEpubState.WEB_ONLY,CatalogEpubState.UNAVAILABLE)) details(strings,{known(epub,CatalogRightsState.UNKNOWN)}) {scene,_->
                assertTrue(strings[epub.label()] in text(scene));assertFalse(strings[UiText.WIKI_RIGHTS_UNKNOWN] in text(scene),"$epub");assertFalse(readable(scene))
                assertTrue(strings[UiText.WIKI_OFFICIAL_PAGE] in text(scene))
                if(epub==CatalogEpubState.TOO_LARGE) {assertEquals(1,text(scene).count {it==strings[epub.label()]});assertTrue("EPUB" in text(scene))}
            }
        }
    }
    @Test fun aCatalogThatCannotAnswerSaysWhyAndCanBeAskedAgain()=runTest {
        for(strings in listOf("en","es","ca").map(::table)) {
            var busy=true;val reason=strings.status(catalogFailureMessage("Project Gutenberg",CatalogErrorKind.HTTP_RATE_LIMITED));assertTrue("Project Gutenberg" in reason)
            details(strings,{if(busy)throw CatalogSourceException(CatalogErrorKind.HTTP_RATE_LIMITED) else CatalogPublicationInfo(null,CatalogEpubState.ADVERTISED,authorized=true,rightsState=CatalogRightsState.US_PUBLIC_DOMAIN)}) {scene,draw->
                assertEquals(1,text(scene).count {it==reason});assertFalse(strings[UiText.WIKI_CATALOG_ERROR] in text(scene))
                busy=false;assertTrue(action(scene,strings[UiText.RETRY]).config[SemanticsActions.OnClick].action!!.invoke());draw()
                assertFalse(reason in text(scene));assertTrue(strings[UiText.CATALOG_EPUB_ADVERTISED] in text(scene))
            }
        }
    }

    private class RetainedBackend(val publication:Publication):DownloadBackend {
        override fun capability(id:PublicationId)=DownloadCapability.AUTHORIZED_SOURCE
        override suspend fun load()=snapshot()
        override suspend fun snapshot()=DownloadSnapshot(listOf(DownloadEntry(publication,PublicationFormat.EPUB,DownloadStatus.DOWNLOADED,publication.resources.single())))
        override suspend fun offers(id:PublicationId):List<DownloadOffer> = error("Metadata failure cannot start a new download")
        override suspend fun pending(offer:DownloadOffer):DownloadEntry=error("No writes")
        override suspend fun download(entry:DownloadEntry,started:suspend(DownloadEntry)->Unit,progress:suspend(DownloadProgress)->Unit):DownloadEntry=error("No transfer")
        override suspend fun settle(id:PublicationId,status:DownloadStatus,failure:DownloadFailure?):DownloadEntry?=null
        override suspend fun remove(id:PublicationId)=Unit
        override suspend fun acquire(id:PublicationId):OfflineReadingCopy?=null
        override suspend fun quota(bytes:Long)=Unit
        override suspend fun close()=Unit
    }
    @Test fun metadataFailureKeepsRetainedReadingAndDeletionAvailableWithoutExposingErrors()=runTest {
        val dispatcher=StandardTestDispatcher(testScheduler);val publication=book.copy(resources=listOf(PublicationResource(id,"original",PublicationFormat.EPUB,"application/epub+zip")))
        val manager=OfflineDownloads(RetainedBackend(publication),dispatcher)
        val source=object:CatalogPublicationSource {override suspend fun catalogInfo(id:PublicationId):CatalogPublicationInfo=error("private/path and credential must not display")}
        val strings=table("es");val scene=ImageComposeScene(320,720,Density(1f,1.5f),coroutineContext=dispatcher)
        var frame=0L;fun draw(){repeat(8){runCurrent();scene.render(++frame*16_666_667L).close()};runCurrent()}
        try {
            scene.setContent {CompositionLocalProvider(LocalAppStrings provides strings) {ApplicationTheme(ApplicationThemeMode.LIGHT) {
                PublicationDetails(book,"Wikisource (es)",close={},catalog=source,downloads=manager) {PublicationReadAction(null){}}
            }}}
            draw();assertTrue(strings[UiText.WIKI_CATALOG_ERROR] in text(scene));assertFalse(text(scene).any {it.contains("credential")})
            assertFalse(action(scene,strings[UiText.UI_START_READING]).config.contains(SemanticsProperties.Disabled))
            val retained=action(scene,strings[UiText.DL_AVAILABLE]);assertFalse(retained.config.contains(SemanticsProperties.Disabled))
            assertTrue(retained.config[SemanticsActions.OnClick].action!!.invoke());draw()
            assertTrue(strings[UiText.DL_DELETE] in text(scene));assertTrue(strings[UiText.DL_DELETE_NOTICE] in text(scene))
        }finally{scene.close();manager.close();runCurrent();manager.awaitClosed()}
    }
}
