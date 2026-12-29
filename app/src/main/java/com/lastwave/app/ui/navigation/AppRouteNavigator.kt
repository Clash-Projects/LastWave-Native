package com.lastwave.app.ui.navigation

import com.lastwave.app.ui.shell.MainTab
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Singleton navigation coordinator allowing external components (notifications,
 * system intents, shortcuts) to trigger navigation to app destinations.
 */
@Singleton
class AppRouteNavigator @Inject constructor() {
    private val _pendingRoute = MutableStateFlow<String?>(null)
    val pendingRoute: StateFlow<String?> = _pendingRoute.asStateFlow()

    /** Asks Home to come back with this tab showing. */
    internal val tabRequests = MutableSharedFlow<MainTab>(extraBufferCapacity = 1)

    fun navigateTo(route: String) {
        if (route.isNotBlank()) {
            _pendingRoute.value = route
        }
    }

    fun consumeRoute(): String? {
        val route = _pendingRoute.value
        _pendingRoute.value = null
        return route
    }
}
