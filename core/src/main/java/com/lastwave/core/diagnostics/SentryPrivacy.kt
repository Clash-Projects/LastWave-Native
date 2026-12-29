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
            if (event.getTag("playback.recovered") == "true") return@setBeforeSend null
            event.serverName = null
            scrubBase(event)
            event.message?.let { message ->
                message.formatted = scrub(message.formatted)
                message.message = scrub(message.message)
                message.params = message.params?.mapNotNull(::scrub)
            }
            event.exceptions?.forEach { exception ->
                exception.value = scrub(exception.value)
                exception.stacktrace?.frames?.forEach { it.vars = null }
            }
            event.threads?.forEach { thread ->
                thread.name = scrub(thread.name)
                thread.stacktrace?.frames?.forEach { it.vars = null }
            }
            event.extras = event.extras?.mapValues { (_, value) ->
                (value as? String)?.let(::scrub) ?: value
            }
            event
        }
        options.setBeforeSendTransaction { transaction, _ ->
            transaction.serverName = null
            scrubBase(transaction)
            transaction.spans.forEach { span -> span.data?.let(::scrubMap) }
            transaction
        }
        options.setBeforeBreadcrumb { breadcrumb, _ ->
            breadcrumb.message = scrub(breadcrumb.message)
            breadcrumb.data.keys.removeAll { it == "http.query" || it == "http.fragment" }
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
            crumb.data.keys.removeAll { it == "http.query" || it == "http.fragment" }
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
