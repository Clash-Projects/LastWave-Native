package com.lastwave.app.ui.skin

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.SurfaceTexture
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLExt
import android.opengl.EGLSurface
import android.opengl.GLES30
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.view.TextureView
import com.lastwave.app.diagnostics.AppLog

/** One picture to draw: the size the shader is told, in screen pixels, and its uniforms. */
internal class SkinGlFrame(val width: Float, val height: Float, val values: Map<String, FloatArray>)

/**
 * Draws a translated skin shader with GLES, for Android without AGSL. The thread and every GL object
 * live exactly as long as the view's surface, and it draws only when [show] hands it a frame.
 * [onFailed] runs on the UI thread when the shader can't go on.
 */
@SuppressLint("ViewConstructor")
internal class SkinGlView(
    context: Context,
    private val fragment: String,
    private val uniforms: Map<String, SkinUniform>,
    private val onFailed: (String) -> Unit,
) : TextureView(context), TextureView.SurfaceTextureListener {

    private var renderer: SkinGlRenderer? = null
    private var latest: SkinGlFrame? = null

    init {
        isOpaque = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        surfaceTextureListener = this
    }

    fun show(frame: SkinGlFrame) {
        latest = frame
        renderer?.show(frame)
    }

    override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) {
        if (live >= MAX_LIVE) {
            AppLog.w(TAG, "more than $MAX_LIVE shaders on one page; this one is not drawn")
            return
        }
        live++
        limitSize(surface, width, height)
        renderer = SkinGlRenderer(surface, fragment, uniforms, onFailed)
        latest?.let { renderer?.show(it) }
    }

    override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) {
        limitSize(surface, width, height)
        latest?.let { renderer?.show(it) }
    }

    // False keeps the surface for the renderer, which lets go of it after its last frame.
    override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
        val drawing = renderer ?: return true
        renderer = null
        live--
        drawing.release()
        return false
    }

    override fun onSurfaceTextureUpdated(surface: SurfaceTexture) = Unit

    // Older phones have the weakest GPUs, and a shader costs by the pixel; the view scales it up.
    private fun limitSize(surface: SurfaceTexture, width: Int, height: Int) {
        val scale = minOf(1f, MAX_SIDE / maxOf(width, height, 1))
        surface.setDefaultBufferSize((width * scale).toInt().coerceAtLeast(1), (height * scale).toInt().coerceAtLeast(1))
    }

    private companion object {
        const val TAG = "SkinShader"
        const val MAX_SIDE = 1280f

        /** Each one is a thread and a GL context. */
        const val MAX_LIVE = 4

        /** Only touched on the UI thread. */
        var live = 0
    }
}

/** Owns a thread and, from its first frame on, an EGL context that draws into [texture]. */
private class SkinGlRenderer(
    private val texture: SurfaceTexture,
    private val fragment: String,
    private val uniforms: Map<String, SkinUniform>,
    private val onFailed: (String) -> Unit,
) {
    private val thread = HandlerThread("SkinShader").apply { start() }
    private val handler = Handler(thread.looper)

    // Everything below belongs to the thread.
    private val display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
    private var context: EGLContext = EGL14.EGL_NO_CONTEXT
    private var surface: EGLSurface = EGL14.EGL_NO_SURFACE
    private var locations: Map<String, Int> = emptyMap()
    private var view = -1
    private var failed = false
    private var restarts = 0
    private var slow = 0

    /** Replaces a frame that has not been drawn yet. */
    fun show(frame: SkinGlFrame) {
        handler.removeCallbacksAndMessages(null)
        handler.post { draw(frame) }
    }

    fun release() {
        handler.removeCallbacksAndMessages(null)
        handler.post {
            tearDown()
            texture.release()
            thread.quitSafely()
        }
    }

    private fun draw(frame: SkinGlFrame) {
        if (failed) return
        try {
            if (context == EGL14.EGL_NO_CONTEXT) setUp()
            val started = System.nanoTime()
            val size = IntArray(2)
            EGL14.eglQuerySurface(display, surface, EGL14.EGL_WIDTH, size, 0)
            EGL14.eglQuerySurface(display, surface, EGL14.EGL_HEIGHT, size, 1)
            GLES30.glViewport(0, 0, size[0], size[1])
            GLES30.glUniform3f(view, frame.width / size[0], frame.height / size[1], size[1].toFloat())
            uniforms.forEach { (name, uniform) -> frame.values[name]?.let { set(locations.getValue(name), uniform, it) } }
            GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, 3)
            // Waits for the GPU, or the time below would only be that of asking.
            GLES30.glFinish()
            slow = if (System.nanoTime() - started > SLOW_NANOS) slow + 1 else 0
            check(slow < SLOW_FRAMES) { "it takes too long to draw" }
            if (!EGL14.eglSwapBuffers(display, surface)) {
                val error = EGL14.eglGetError()
                tearDown()
                // The GPU was reset or taken away: everything has to be made again.
                check(restarts++ < MAX_RESTARTS) { "the GPU keeps stopping (0x${error.toString(16)})" }
                draw(frame)
            }
        } catch (e: RuntimeException) {
            failed = true
            tearDown()
            Handler(Looper.getMainLooper()).post { onFailed(e.message ?: e.toString()) }
        }
    }

    private fun set(location: Int, uniform: SkinUniform, value: FloatArray) {
        if (uniform.isInt) {
            val ints = IntArray(value.size) { value[it].toInt() }
            when (uniform.components) {
                1 -> GLES30.glUniform1iv(location, 1, ints, 0)
                2 -> GLES30.glUniform2iv(location, 1, ints, 0)
                3 -> GLES30.glUniform3iv(location, 1, ints, 0)
                else -> GLES30.glUniform4iv(location, 1, ints, 0)
            }
        } else {
            when (uniform.components) {
                1 -> GLES30.glUniform1fv(location, 1, value, 0)
                2 -> GLES30.glUniform2fv(location, 1, value, 0)
                3 -> GLES30.glUniform3fv(location, 1, value, 0)
                else -> GLES30.glUniform4fv(location, 1, value, 0)
            }
        }
    }

    private fun setUp() {
        val version = IntArray(2)
        egl(EGL14.eglInitialize(display, version, 0, version, 1))
        val configs = arrayOfNulls<EGLConfig>(1)
        val count = IntArray(1)
        val wanted = intArrayOf(
            EGL14.EGL_RENDERABLE_TYPE, EGLExt.EGL_OPENGL_ES3_BIT_KHR,
            EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_ALPHA_SIZE, 8,
            EGL14.EGL_NONE,
        )
        egl(EGL14.eglChooseConfig(display, wanted, 0, configs, 0, 1, count, 0) && count[0] > 0)
        val config = configs[0]
        context = EGL14.eglCreateContext(
            display, config, EGL14.EGL_NO_CONTEXT, intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 3, EGL14.EGL_NONE), 0,
        )
        egl(context != EGL14.EGL_NO_CONTEXT)
        surface = EGL14.eglCreateWindowSurface(display, config, texture, intArrayOf(EGL14.EGL_NONE), 0)
        egl(surface != EGL14.EGL_NO_SURFACE)
        egl(EGL14.eglMakeCurrent(display, surface, surface, context))

        val program = GLES30.glCreateProgram()
        GLES30.glAttachShader(program, compile(GLES30.GL_VERTEX_SHADER, VERTEX))
        GLES30.glAttachShader(program, compile(GLES30.GL_FRAGMENT_SHADER, fragment))
        GLES30.glLinkProgram(program)
        val linked = IntArray(1)
        GLES30.glGetProgramiv(program, GLES30.GL_LINK_STATUS, linked, 0)
        check(linked[0] != 0) { "link failed: ${GLES30.glGetProgramInfoLog(program)}" }
        GLES30.glUseProgram(program)
        // A uniform the shader never reads has location -1, which GL ignores.
        locations = uniforms.mapValues { (name, _) -> GLES30.glGetUniformLocation(program, SkinShaderSource.glslName(name)) }
        view = GLES30.glGetUniformLocation(program, "skin_view")
    }

    private fun compile(type: Int, source: String): Int {
        val shader = GLES30.glCreateShader(type)
        GLES30.glShaderSource(shader, source)
        GLES30.glCompileShader(shader)
        val compiled = IntArray(1)
        GLES30.glGetShaderiv(shader, GLES30.GL_COMPILE_STATUS, compiled, 0)
        check(compiled[0] != 0) { "compile failed: ${GLES30.glGetShaderInfoLog(shader)}" }
        return shader
    }

    private fun egl(worked: Boolean) = check(worked) { "EGL error 0x${EGL14.eglGetError().toString(16)}" }

    // The program and shaders go with the context. The display is the whole app's, so it stays.
    private fun tearDown() {
        if (context == EGL14.EGL_NO_CONTEXT) return
        EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
        if (surface != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(display, surface)
        EGL14.eglDestroyContext(display, context)
        EGL14.eglReleaseThread()
        surface = EGL14.EGL_NO_SURFACE
        context = EGL14.EGL_NO_CONTEXT
    }

    private companion object {
        const val SLOW_NANOS = 40_000_000L
        const val SLOW_FRAMES = 45
        const val MAX_RESTARTS = 3

        // One triangle that covers the view, with no buffers to look after.
        const val VERTEX = "#version 300 es\nvoid main() { " +
            "gl_Position = vec4(gl_VertexID == 1 ? 3.0 : -1.0, gl_VertexID == 2 ? 3.0 : -1.0, 0.0, 1.0); }\n"
    }
}
