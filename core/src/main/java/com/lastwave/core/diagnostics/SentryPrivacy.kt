package com.lastwave.core.diagnostics

import io.sentry.SentryBaseEvent
import io.sentry.SentryOptions

/**
 * Keeps credentials out of everything sent to Sentry. Last.fm, ListenBrainz and other
 * clients put keys and session tokens in request URLs, and those URLs can surface in
 * logged errors, exception messages, breadcrumbs and span data.
 */
object SentryPrivacy {
    private val SECRET_PARAM = Regex(
        """(?i)\b(api_key|api_sig|sk|session_key|token|access_token|refresh_token|key|secret|password|signature|auth)=([^&\s"'#]+)""",
    )
    private val BEARER = Regex("""(?i)\b(bearer|token)\s+[A-Za-z0-9._~+/=-]{12,}""")

    fun scrub(text: String?): String? = text
        ?.replace(SECRET_PARAM, "$1=[Filtered]")
        ?.replace(BEARER, "$1 [Filtered]")

    /** Registers the filters on every outgoing event, transaction, breadcrumb and log. */
    fun install(options: SentryOptions) {
        options.setBeforeSend { event, _ ->
            scrubBase(event)
            event.message?.let { message ->
                message.formatted = scrub(message.formatted)
                message.message = scrub(message.message)
            }
            event.exceptions?.forEach { it.value = scrub(it.value) }
            event
        }
        options.setBeforeSendTransaction { transaction, _ ->
            scrubBase(transaction)
            transaction.spans.forEach { span -> span.data?.let(::scrubMap) }
            transaction
        }
        options.setBeforeBreadcrumb { breadcrumb, _ ->
            breadcrumb.message = scrub(breadcrumb.message)
            scrubMap(breadcrumb.data)
            breadcrumb
        }
        options.logs.setBeforeSend { log ->
            log.body = scrub(log.body) ?: ""
            log
        }
    }

    private fun scrubBase(event: SentryBaseEvent) {
        event.request?.let { request ->
            request.url = scrub(request.url)
            request.queryString = scrub(request.queryString)
        }
        event.breadcrumbs?.forEach { crumb ->
            crumb.message = scrub(crumb.message)
            scrubMap(crumb.data)
        }
    }

    private fun scrubMap(data: MutableMap<String, Any?>) {
        runCatching {
            for (entry in data.entries) {
                val value = entry.value as? String ?: continue
                val clean = scrub(value)
                if (clean != value) entry.setValue(clean)
            }
        }
    }
}
