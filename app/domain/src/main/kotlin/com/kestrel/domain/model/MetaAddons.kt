// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.domain.model

/**
 * Identity of the virtual "provider" that owns titles coming from the streaming-service catalogs
 * (Stremio catalog addons). No installed plugin owns those titles, so details are served by the
 * metadata addons and playback is resolved through the providers the user installed.
 */
object MetaAddons {
    const val PROVIDER_ID: String = "meta-addons"
    const val PROVIDER_NAME: String = "Catalog"
}
