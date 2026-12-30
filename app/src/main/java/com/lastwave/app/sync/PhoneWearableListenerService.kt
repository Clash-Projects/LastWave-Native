package com.lastwave.app.sync

import android.util.Log
import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.WearableListenerService
import com.lastwave.app.data.sdui.SduiMetrics
import dagger.Lazy
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject

@AndroidEntryPoint
class PhoneWearableListenerService : WearableListenerService() {
    @Inject lateinit var bridgeProvider: Lazy<PhoneWearableBridge>
    @Inject lateinit var usage: Lazy<SduiMetrics>

    override fun onMessageReceived(event: MessageEvent) {
        if (!event.path.startsWith("/lastwave/") || event.data.size > 90_000) return
        runCatching { usage.get().usedWith(SduiMetrics.WATCH) }
        // Play services keeps this worker alive until the request finishes, including
        // commands received while the phone UI is closed.
        runBlocking {
            withTimeoutOrNull(12_000) {
                try {
                    WearPhoneRequests(bridgeProvider.get()).receive(event.sourceNodeId, event.path, event.data)
                } catch (error: Exception) {
                    currentCoroutineContext().ensureActive()
                    Log.w("PhoneWearableListener", "Wear request failed: ${event.path}", error)
                }
            }
        }
    }
}
