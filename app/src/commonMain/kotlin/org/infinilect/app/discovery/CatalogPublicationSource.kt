// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 SirOtter0 and INFINILECT contributors.
package org.infinilect.app.discovery

import org.infinilect.core.PublicationId
import org.infinilect.core.Publication
import org.infinilect.core.PublicationFormat

/** Describes the individual page, independently of a source's reader capability.
 * Namespace/title alone must not upgrade UNKNOWN to a complete WORK. */
internal enum class CatalogPageKind { WORK, TEXT, CHAPTER, AUTHOR, INDEX, VERSIONS, DISAMBIGUATION, UNKNOWN }
/** ADVERTISED: the catalog publishes an EPUB file, still unopened. TOO_LARGE: that file cannot be opened here. */
internal enum class CatalogEpubState { POTENTIAL, EXPORTABLE, VALIDATED, WEB_ONLY, UNAVAILABLE, INCOMPATIBLE, TEMPORARY_ERROR, ADVERTISED, TOO_LARGE }
/** US_PUBLIC_DOMAIN and COPYRIGHTED are the source's own statements about one work. Neither says anything about other countries. */
internal enum class CatalogRightsState { VERIFIED, INSUFFICIENT, UNKNOWN, RESTRICTED, PENDING, US_PUBLIC_DOMAIN, COPYRIGHTED }
internal data class CatalogPublicationInfo(
    /** Null when the catalog lists books rather than pages that need a classification. */
    val kind: CatalogPageKind?,
    val epubState: CatalogEpubState,
    val description: String? = null,
    /** Adapter-validated canonical HTTPS page; never an acquisition/resource URL. */
    val officialUrl: String? = null,
    /** Separate positive rights evidence. Technical validity alone never grants this. */
    val authorized: Boolean = false,
    /** Optional freshly resolved bibliographic snapshot for this exact page ID. */
    val metadata: Publication? = null,
    val rightsState: CatalogRightsState = if(authorized) CatalogRightsState.VERIFIED else CatalogRightsState.UNKNOWN,
    val rightsRule: String? = null,
    /** As the catalog states them, when its result lists do not carry them. */
    val subjects: List<String> = emptyList(),
) {
    val mayRead get() = authorized && rightsState in ACQUIRABLE_RIGHTS && epubState in setOf(CatalogEpubState.POTENTIAL, CatalogEpubState.EXPORTABLE, CatalogEpubState.VALIDATED, CatalogEpubState.ADVERTISED)
    val mayDownload get() = mayRead
    /** Format of a file the catalog lists as such, whether or not it can be used here. */
    val publishedFormat get() = PublicationFormat.EPUB.takeIf { epubState in setOf(CatalogEpubState.ADVERTISED, CatalogEpubState.TOO_LARGE) }
    /** False where no rights were looked up, because there is no file to use. */
    val statesRights get() = epubState != CatalogEpubState.WEB_ONLY && (kind != null || epubState == CatalogEpubState.ADVERTISED)
}

internal val ACQUIRABLE_RIGHTS = setOf(CatalogRightsState.VERIFIED, CatalogRightsState.US_PUBLIC_DOMAIN)

/** Metadata lookup never exports. The separate explicit user check may acquire
 * an authorized file temporarily, with the existing preparer and safety limits. */
internal interface CatalogPublicationSource {
    suspend fun catalogInfo(id: PublicationId): CatalogPublicationInfo
    /** Explicit metadata refresh only: it must never acquire an EPUB. */
    suspend fun refreshCatalogInfo(id: PublicationId): CatalogPublicationInfo = catalogInfo(id)
    val canCheckEpub: Boolean get() = false
    /** Explicit user action; may temporarily acquire an authorized export. */
    suspend fun checkEpub(id: PublicationId): CatalogPublicationInfo = catalogInfo(id)
}
