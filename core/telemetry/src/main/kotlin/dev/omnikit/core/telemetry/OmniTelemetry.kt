package dev.omnikit.core.telemetry

import android.content.Context
import com.posthog.PostHog
import com.posthog.android.PostHogAndroid
import com.posthog.android.PostHogAndroidConfig
import dagger.hilt.android.qualifiers.ApplicationContext
import io.sentry.Sentry
import io.sentry.android.core.SentryAndroid
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Consent-aware telemetry wrapper for Sentry crash reports and anonymous PostHog analytics.
 * Never logs personal data, file names, or URLs.
 */
@Singleton
class OmniTelemetry
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) {
        @Volatile
        private var crashReportsEnabled: Boolean = true

        @Volatile
        private var analyticsEnabled: Boolean = true

        @Volatile
        private var sentryInitialized: Boolean = false

        @Volatile
        private var postHogInitialized: Boolean = false

        fun configure(
            sentryDsn: String,
            postHogApiKey: String,
            postHogHost: String = "https://us.i.posthog.com",
            crashReports: Boolean,
            analytics: Boolean,
        ) {
            crashReportsEnabled = crashReports
            analyticsEnabled = analytics

            if (crashReports && sentryDsn.isNotBlank() && !sentryInitialized) {
                SentryAndroid.init(context) { options ->
                    options.dsn = sentryDsn
                    options.isSendDefaultPii = false
                }
                sentryInitialized = true
            } else if (!crashReports && sentryInitialized) {
                Sentry.close()
                sentryInitialized = false
            }

            if (analytics && postHogApiKey.isNotBlank() && !postHogInitialized) {
                val config =
                    PostHogAndroidConfig(projectToken = postHogApiKey, host = postHogHost).apply {
                        captureApplicationLifecycleEvents = false
                        captureScreenViews = false
                    }
                PostHogAndroid.setup(context, config)
                postHogInitialized = true
            } else if (postHogInitialized) {
                if (analytics) PostHog.optIn() else PostHog.optOut()
            }
        }

        fun trackEvent(
            name: String,
            properties: Map<String, Any> = emptyMap(),
        ) {
            if (!analyticsEnabled || !postHogInitialized) return
            PostHog.capture(event = name, properties = properties)
        }

        fun recordError(throwable: Throwable) {
            if (!crashReportsEnabled || !sentryInitialized) return
            Sentry.captureException(throwable)
        }
    }
