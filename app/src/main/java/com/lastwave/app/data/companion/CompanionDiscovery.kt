package com.lastwave.app.data.companion

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import java.util.concurrent.ConcurrentHashMap

internal const val COMPANION_MDNS_SERVICE_TYPE = "_lastwave-companion._tcp."

internal data class DiscoveredDesktop(
    val serviceName: String,
    val deviceName: String,
    val platform: String,
    val host: String,
    val port: Int,
    val protocolVersion: Int = HANDOFF_PROTOCOL_VERSION,
) {
    val address: String get() = "$host:$port"
}

internal fun parseDiscoveredDesktop(
    serviceName: String,
    hostAddress: String?,
    port: Int,
    attributes: Map<String, ByteArray?>,
): DiscoveredDesktop? {
    val host = hostAddress?.trim()?.removePrefix("/") ?: return null
    if (!isPrivateIpv4(host)) return null

    fun attr(key: String): String? = attributes[key]
        ?.decodeToString()
        ?.trim()
        ?.takeIf { it.isNotEmpty() }

    val resolvedPort = port.takeIf { it in 1..65535 }
        ?: attr("port")?.toIntOrNull()?.takeIf { it in 1..65535 }
        ?: return null
    val deviceName = attr("deviceName") ?: serviceName.trim().ifEmpty { "LastWave Desktop" }
    val platform = attr("platform") ?: "desktop"
    val protocolVersion = attr("protocolVersion")?.toIntOrNull() ?: HANDOFF_PROTOCOL_VERSION

    return DiscoveredDesktop(
        serviceName = serviceName,
        deviceName = deviceName,
        platform = platform,
        host = host,
        port = resolvedPort,
        protocolVersion = protocolVersion,
    )
}

internal class CompanionDiscovery(private val context: Context) {
    fun discover(): Flow<List<DiscoveredDesktop>> = callbackFlow {
        val nsd = runCatching {
            context.applicationContext.getSystemService(Context.NSD_SERVICE) as? NsdManager
        }.getOrNull()
        if (nsd == null) {
            trySend(emptyList())
            close()
            return@callbackFlow
        }

        val discovered = ConcurrentHashMap<String, DiscoveredDesktop>()
        fun emitSorted() {
            trySend(discovered.values.sortedWith(compareBy<DiscoveredDesktop> { it.deviceName.lowercase() }.thenBy { it.address }))
        }

        val listener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(regType: String) = Unit

            override fun onServiceFound(service: NsdServiceInfo) {
                if (!service.serviceType.contains("_lastwave-companion._tcp")) return
                @Suppress("DEPRECATION")
                runCatching {
                    nsd.resolveService(service, object : NsdManager.ResolveListener {
                        override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) = Unit

                        override fun onServiceResolved(serviceInfo: NsdServiceInfo) {
                            @Suppress("DEPRECATION")
                            val host = serviceInfo.host?.hostAddress
                            val desktop = parseDiscoveredDesktop(
                                serviceName = serviceInfo.serviceName,
                                hostAddress = host,
                                port = serviceInfo.port,
                                attributes = serviceInfo.attributes,
                            ) ?: return
                            discovered[desktop.serviceName] = desktop
                            emitSorted()
                        }
                    })
                }
            }

            override fun onServiceLost(service: NsdServiceInfo) {
                if (discovered.remove(service.serviceName) != null) {
                    emitSorted()
                }
            }

            override fun onDiscoveryStopped(serviceType: String) = Unit

            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                runCatching { nsd.stopServiceDiscovery(this) }
            }

            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {
                runCatching { nsd.stopServiceDiscovery(this) }
            }
        }

        val started = runCatching {
            nsd.discoverServices(COMPANION_MDNS_SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, listener)
            true
        }.getOrDefault(false)

        if (!started) {
            trySend(emptyList())
            close()
            return@callbackFlow
        }

        awaitClose {
            runCatching { nsd.stopServiceDiscovery(listener) }
        }
    }
}
