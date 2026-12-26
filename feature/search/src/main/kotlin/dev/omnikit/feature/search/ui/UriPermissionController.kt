package dev.omnikit.feature.search.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

interface UriPermissionController {
    fun releaseReadPermission(uriString: String)
}

@Singleton
class AndroidUriPermissionController
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) : UriPermissionController {
        override fun releaseReadPermission(uriString: String) {
            runCatching {
                context.contentResolver.releasePersistableUriPermission(
                    Uri.parse(uriString),
                    Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
            }
        }
    }
