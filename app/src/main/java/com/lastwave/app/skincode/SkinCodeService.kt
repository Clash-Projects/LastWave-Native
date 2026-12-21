package com.lastwave.app.skincode

import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Process
import android.os.SharedMemory
import android.os.SystemClock
import android.util.Log
import androidx.annotation.RequiresApi
import com.lastwave.skin.api.SkinCode
import com.lastwave.skin.api.SkinEvent
import com.lastwave.skin.api.SkinFrame
import com.lastwave.skin.api.SkinHost
import dalvik.system.InMemoryDexClassLoader
import java.nio.ByteBuffer

/**
 * Runs a skin's code in its own isolated process: a throwaway uid without the app's files,
 * permissions or network. Nothing here is a safety check on that code, which owns this
 * process once loaded; the app trusts only what [SkinCodeClient] validates on its side.
 */
@RequiresApi(27)
class SkinCodeService : Service() {

    private lateinit var handler: Handler
    private var runner: SkinCodeRunner? = null

    override fun onCreate() {
        super.onCreate()
        // Ends quietly: the default handler would show the user a crash dialog for the app.
        Thread.setDefaultUncaughtExceptionHandler { _, error -> fail(error) }
        handler = Handler(HandlerThread("skin-code").apply { start() }.looper)
    }

    // Were the manifest ever changed to run this beside the app's data, no code may load.
    override fun onBind(intent: Intent): IBinder? = binder.takeIf { isIsolatedUid(Process.myUid()) }

    override fun onUnbind(intent: Intent): Boolean {
        Process.killProcess(Process.myPid())
        return false
    }

    private val binder = object : ISkinCode.Stub() {
        override fun start(dex: SharedMemory, dexSize: Int, output: SharedMemory, className: String, width: Int, height: Int) = post {
            if (runner != null) return@post
            val bytes = ByteArray(dexSize)
            val mapped = dex.mapReadOnly()
            mapped.get(bytes)
            SharedMemory.unmap(mapped)
            dex.close()
            runner = SkinCodeRunner(bytes, output.mapReadWrite(), className, width, height)
        }

        override fun song(title: String, artist: String, album: String, durationMs: Long) = event(SkinEvent.SONG) {
            this.title = title
            this.artist = artist
            this.album = album
            this.durationMs = durationMs
        }

        override fun playing(playing: Boolean) = post { runner?.playing(playing) }

        override fun touch(touch: Int, x: Float, y: Float, tap: Int) = post { runner?.touch(touch, x, y, tap) }

        override fun setting(id: String, value: String) = event(SkinEvent.SETTING) {
            this.id = id
            this.value = value
        }

        override fun key(key: Int) = post { runner?.key(key) }

        override fun draw(request: Int, positionMs: Long, beat: Float) = post { runner?.draw(request, positionMs, beat) }

        // On a binder thread, so code that hangs cannot hold it up.
        override fun stop() = Process.killProcess(Process.myPid())
    }

    private fun event(type: Int, fill: SkinEvent.() -> Unit) = post { runner?.event(SkinEvent(type).apply(fill)) }

    private fun post(work: () -> Unit) {
        handler.post {
            try {
                work()
            } catch (error: Throwable) {
                fail(error)
            }
        }
    }

    private fun fail(error: Throwable) {
        Log.w("SkinCode", "the skin's code failed", error)
        Process.killProcess(Process.myPid())
    }
}

@RequiresApi(27)
private class SkinCodeRunner(
    dex: ByteArray,
    private val output: ByteBuffer,
    className: String,
    private val width: Int,
    private val height: Int,
) : SkinHost {
    private val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    private val texts = LinkedHashMap<String, String>()
    private var tap = 0
    private var action: String? = null
    @Volatile private var fps = 0
    private val frame = SkinFrame()
    private val startedAt = SystemClock.uptimeMillis()

    private val code = InMemoryDexClassLoader(ByteBuffer.wrap(dex), ApiLoader(SkinCode::class.java.classLoader!!))
        .loadClass(className).getDeclaredConstructor().newInstance() as SkinCode

    init {
        code.onStart(this)
    }

    override fun width() = width

    override fun height() = height

    override fun setText(name: String?, value: String?) = synchronized(texts) {
        when {
            name == null || !SkinCodeFrame.Name.matches(name) -> Unit
            value == null -> texts.remove(name)
            name in texts || texts.size < SkinCodeFrame.MAX_TEXTS -> texts[name] = value.take(SkinCodeFrame.MAX_TEXT)
        }
        Unit
    }

    override fun runAction(action: String?) = synchronized(texts) { this.action = action }

    override fun version() = 2

    override fun setFrameRate(fps: Int) {
        this.fps = fps.coerceIn(1, SkinCodeFrame.MAX_FPS)
    }

    fun event(event: SkinEvent) = code.onEvent(event)

    fun playing(playing: Boolean) {
        frame.playing = playing
        event(SkinEvent(if (playing) SkinEvent.PLAY else SkinEvent.PAUSE))
    }

    fun touch(touch: Int, x: Float, y: Float, tap: Int) {
        if (tap != 0) synchronized(texts) { this.tap = tap }
        event(
            SkinEvent(SkinEvent.TOUCH).also {
                it.touch = touch
                it.x = x
                it.y = y
                it.tap = tap != 0
            },
        )
    }

    fun key(packed: Int) {
        val (key, pressed) = SkinCodeFrame.unkey(packed) ?: return
        event(
            SkinEvent(SkinEvent.KEY).also {
                it.key = key
                it.pressed = pressed
            },
        )
    }

    fun draw(request: Int, positionMs: Long, beat: Float) {
        if (beat != frame.beat) event(SkinEvent(SkinEvent.BEAT).also { it.beat = beat })
        frame.beat = beat
        frame.positionMs = positionMs
        frame.timeMs = SystemClock.uptimeMillis() - startedAt
        bitmap.eraseColor(0)
        // A new canvas each time drops any clip or transform the last frame left behind.
        code.onDraw(Canvas(bitmap), frame)
        bitmap.copyPixelsToBuffer(SkinCodeFrame.from(output, SkinCodeFrame.PIXELS_AT))
        synchronized(texts) {
            SkinCodeFrame.write(output, SkinCodeOutput(texts, tap, action))
            action = null
        }
        output.putInt(SkinCodeFrame.FPS_AT, fps)
        // Last: from here on the app reads the frame.
        output.putInt(SkinCodeFrame.DONE_AT, request)
    }
}

/**
 * Android's own classes and the skin API. This keeps skins to the stable API; it is not the
 * security boundary, since reflection can get around a class loader. The isolated process is.
 */
private class ApiLoader(private val app: ClassLoader) : ClassLoader(Context::class.java.classLoader) {
    override fun findClass(name: String): Class<*> =
        if (name.startsWith("com.lastwave.skin.api.")) app.loadClass(name) else throw ClassNotFoundException(name)
}
