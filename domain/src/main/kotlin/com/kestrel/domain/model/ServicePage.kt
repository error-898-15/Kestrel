// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.domain.model

/**
 * One page of the endless catalog of a streaming service (Netflix, Prime Video, ...).
 *
 * The feed has no genre / category rows: movies and series of the service are simply listed by
 * popularity, page after page.
 *
 * @property hasMore  true while the source can still deliver another page.
 * @property failed   true when the request itself failed (offline, blocked, ...). A failed page is
 *                    not the end of the feed, the same page can be asked for again.
 */
data class ServicePage(
    val items: List<MediaSummary>,
    val hasMore: Boolean,
    val failed: Boolean = false
)
