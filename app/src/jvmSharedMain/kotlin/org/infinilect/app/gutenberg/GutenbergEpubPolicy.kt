// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 SirOtter0 and INFINILECT contributors.
package org.infinilect.app.gutenberg

import org.infinilect.app.discovery.*
import org.infinilect.app.epub.requireEpub
import org.infinilect.core.*

private val ownAddress = Regex("https?://(?:www\\.)?gutenberg\\.org/(?:ebooks/)?([0-9]{1,10})/?")

/** Follows the structural validation of every opening and download, also without a connection.
 * Project Gutenberg warns that its catalog can be wrong and that the notice inside the book
 * prevails: a file that names another work, or another legal status, is not used. */
internal fun validateGutenbergEpub(document: EpubDocument, publication: Publication) {
    val number = ownAddress.matchEntire(document.metadata.identifier.trim())?.groupValues?.get(1)
    requireEpub(number == null || number == publication.id.localId)
    if (document.metadata.rights.any { gutenbergRights(it.text) != CatalogRightsState.US_PUBLIC_DOMAIN })
        throw CatalogSourceException(CatalogErrorKind.NOT_AUTHORIZED)
}
