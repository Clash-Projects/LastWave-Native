package com.lastwave.app.skincode

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.graphics.Bitmap
import android.os.IBinder
import android.os.RemoteException
import android.os.SharedMemory
import android.os.SystemClock
import android.system.ErrnoException
import android.system.OsConstants
import androidx.annotation.RequiresApi
import androidx.compose.ui.unit.IntSize
import com.lastwave.app.data.skin.SkinAction
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** The app's end of one sandbox: starts it, asks for frames, and kills it when [run] ends for any reason. */
@RequiresApi(27)
internal class SkinCodeClient(private val context: Context, private val size: IntSize) {
    private val wake = Channel<Unit>(Channel.CONFLATED)
    private val connected = CompletableDeferred<ISkinCode?>()

    @Volatile private var code: ISkinCode? = null

    @Volatile private var died = false

    private fun die() {
        died = true
        connected.complete(null)
        wake.trySend(Unit)
    }

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName, binder: IBinder) {
            try {
                binder.linkToDeath({ die() }, 0)
                connected.complete(ISkinCode.Stub.asInterface(binder))
            } catch (_: RemoteException) {
                die()
            }
        }

        override fun onServiceDisconnected(name: ComponentName) = die()

        override fun onBindingDied(name: ComponentName) = die()

        override fun onNullBinding(name: ComponentName) = die()
    }

    /** Passes something on to the code and lets it draw once for it, even while paused. */
    fun send(call: ISkinCode.() -> Unit) {
        try {
            code?.call()
        } catch (_: RemoteException) {
            // Gone, or not keeping up; run() notices both.
        }
        wake.trySend(Unit)
    }

    /**
     * Runs [dex] until cancelled, asking for one frame at a time while [active], at the rate the
     * code wants within [maxFps], and otherwise only after a [send]. Returns true if the code
     * crashed or hung, false if the phone could not start a sandbox at all.
     */
    suspend fun run(
        dex: ByteArray,
        className: String,
        active: () -> Boolean,
        positionMs: () -> Long,
        beat: () -> Float,
        maxFps: () -> Int,
        onStarted: () -> Unit,
        onFrame: (Bitmap, SkinCodeOutput) -> Unit,
    ): Boolean {
        // Made here, not in the sandbox: whoever makes it could shrink it under the reader and crash the app.
        val memory = try {
            SharedMemory.create("skin-frame", SkinCodeFrame.bytes(size))
        } catch (_: ErrnoException) {
            return false
        }
        try {
            val output = memory.mapReadOnly()
            try {
                // NOT_FOREGROUND keeps code that burns the processor from competing with playback.
                val flags = Context.BIND_AUTO_CREATE or Context.BIND_NOT_FOREGROUND
                if (!context.bindService(Intent(context, SkinCodeService::class.java), connection, flags)) return false
                val sandbox = withTimeoutOrNull(START_MS) { connected.await() } ?: return false
                code = sandbox
                // [dex] is the array whose fingerprint the user allowed; it is copied, never read from disk again.
                SharedMemory.create("skin-code", dex.size).use { copy ->
                    val writable = copy.mapReadWrite()
                    writable.put(dex)
                    SharedMemory.unmap(writable)
                    copy.setProtect(OsConstants.PROT_READ)
                    sandbox.start(copy, dex.size, memory, className, size.width, size.height)
                }
                onStarted()
                // Two, so the one on screen is never the one being written.
                val bitmaps = List(2) { Bitmap.createBitmap(size.width, size.height, Bitmap.Config.ARGB_8888) }
                var request = 0
                var frameMs = 1000L / SkinCodeFrame.DEFAULT_FPS
                while (true) {
                    if (request > 0 && !active()) wake.receive()
                    if (died) return true
                    request++
                    sandbox.draw(request, positionMs(), beat())
                    val askedAt = SystemClock.uptimeMillis()
                    do {
                        delay(frameMs)
                        if (died) return true
                        val done = output.getInt(SkinCodeFrame.DONE_AT) == request
                        val limit = if (request == 1) START_MS else HANG_MS
                        if (!done && SystemClock.uptimeMillis() - askedAt > limit) return true
                    } while (!done)
                    val bitmap = bitmaps[request % 2]
                    val answer = withContext(Dispatchers.Default) {
                        bitmap.copyPixelsFromBuffer(SkinCodeFrame.from(output, SkinCodeFrame.PIXELS_AT))
                        SkinCodeFrame.read(output)
                    }
                    frameMs = 1000L / SkinCodeFrame.fps(output.getInt(SkinCodeFrame.FPS_AT), maxFps())
                    onFrame(bitmap, answer)
                }
            } catch (_: RemoteException) {
                return true
            } finally {
                stop()
                SharedMemory.unmap(output)
            }
        } catch (_: ErrnoException) {
            return false
        } catch (_: SecurityException) {
            return false
        } finally {
            memory.close()
        }
    }

    // Unbound first, or Android would start the killed sandbox again for the open binding.
    private fun stop() {
        runCatching { context.unbindService(connection) }
        runCatching { code?.stop() }
        code = null
    }

    private companion object {
        const val START_MS = 10_000L
        const val HANG_MS = 3_000L
    }
}

/** Lets a skin's code run one action per tap the user really made, within a second of it. */
internal class SkinTapGrant {
    private var last = 0
    private var open = false
    private var at = 0L

    fun tap(now: Long): Int {
        open = true
        at = now
        return ++last
    }

    fun redeem(output: SkinCodeOutput, now: Long): SkinAction? {
        val action = output.action ?: return null
        if (!open || output.tap != last || now - at > 1_000) return null
        open = false
        return Allowed.firstOrNull { it.name.equals(action, ignoreCase = true) }
    }

    private companion object {
        // Written out, so an action added to the app later is not open to code by accident.
        val Allowed = listOf(
            SkinAction.PLAY, SkinAction.NEXT, SkinAction.PREVIOUS, SkinAction.SHUFFLE, SkinAction.REPEAT,
            SkinAction.LIKE, SkinAction.LYRICS, SkinAction.QUEUE, SkinAction.COLLAPSE,
        )
    }
}
