package com.lastwave.app.playback.usb

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withTimeoutOrNull
import androidx.datastore.preferences.core.stringPreferencesKey

private const val USB_EXCLUSIVE_PREFS_NAME = "usb_exclusive_prefs"

internal val Context.usbExclusiveDataStore: DataStore<Preferences> by preferencesDataStore(
    name = USB_EXCLUSIVE_PREFS_NAME,
)

enum class UsbBitPerfectDriver(
    val id: String,
    val title: String,
    val subtitle: String,
) {
    USB_DEVFS(
        id = "usbdevfs",
        title = "Direct USB (usbdevfs)",
        subtitle = "Default • Direct USB DAC stream; falls back to Android if unavailable",
    ),
    ANDROID_MIXER(
        id = "android_mixer",
        title = "Android Bit-Perfect Mixer",
        subtitle = "Android 14+ platform mixer bypass • keeps system USB driver & calls intact",
    ),
    ;

    companion object {
        fun fromId(id: String?): UsbBitPerfectDriver =
            entries.firstOrNull { it.id == id } ?: USB_DEVFS
    }
}

/**
 * Preferences for Bit-Perfect USB driver selection and `usbdevfs` buffering.
 *
 * Defaults to [UsbBitPerfectDriver.USB_DEVFS] (with automatic Android fallback)
 * while Bit-Perfect Mode itself controls whether DSP bypass is active.
 */
object UsbExclusivePrefs {
    const val DEFAULT_BUFFER_MS = 80
    const val MIN_BUFFER_MS = 40
    const val MAX_BUFFER_MS = 480
    const val BUFFER_STEP_MS = 40

    private val KEY_ENABLED = booleanPreferencesKey("usb_exclusive_enabled")
    private val KEY_DRIVER = stringPreferencesKey("usb_bit_perfect_driver")

    private val KEY_BUFFER_MS = intPreferencesKey("iso_buffer_ms")

    internal fun normalizeBufferMs(value: Int): Int =
        (value.coerceIn(MIN_BUFFER_MS, MAX_BUFFER_MS) + BUFFER_STEP_MS / 2) /
            BUFFER_STEP_MS * BUFFER_STEP_MS

    fun bufferDurationFlow(context: Context): Flow<Int> =
        context.applicationContext.usbExclusiveDataStore.data
            .catch { emit(emptyPreferences()) }
            .map { normalizeBufferMs(it[KEY_BUFFER_MS] ?: DEFAULT_BUFFER_MS) }
            .distinctUntilChanged()

    suspend fun setBufferDuration(context: Context, bufferMs: Int) {
        context.applicationContext.usbExclusiveDataStore.edit {
            it[KEY_BUFFER_MS] = normalizeBufferMs(bufferMs)
        }
    }

    fun driverFlow(context: Context): Flow<UsbBitPerfectDriver> =
        context.applicationContext.usbExclusiveDataStore.data
            .catch { emit(emptyPreferences()) }
            .map { prefs -> UsbBitPerfectDriver.fromId(prefs[KEY_DRIVER]) }
            .distinctUntilChanged()

    suspend fun setDriver(context: Context, driver: UsbBitPerfectDriver) {
        context.applicationContext.usbExclusiveDataStore.edit { prefs ->
            prefs[KEY_DRIVER] = driver.id
            prefs[KEY_ENABLED] = driver == UsbBitPerfectDriver.USB_DEVFS
        }
    }

    fun enabledFlow(context: Context): Flow<Boolean> =
        driverFlow(context)
            .map { it == UsbBitPerfectDriver.USB_DEVFS }
            .distinctUntilChanged()

    suspend fun setEnabled(context: Context, enabled: Boolean) {
        setDriver(
            context,
            if (enabled) UsbBitPerfectDriver.USB_DEVFS else UsbBitPerfectDriver.ANDROID_MIXER,
        )
    }

    /**
     * Synchronous-friendly read for threads that cannot collect a Flow
     * (e.g. the renderer factory thread). Returns `true` (`usbdevfs` default) on timeout/error.
     */
    suspend fun isEnabledNow(context: Context, timeoutMs: Long = 500L): Boolean =
        withTimeoutOrNull(timeoutMs) { enabledFlow(context).first() } ?: true
}
