package com.bydmate.app.ui.dashboard.car3d

import android.graphics.SurfaceTexture
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLExt
import android.opengl.EGLSurface

/** The 3D car could not be drawn; the pictures are shown instead. */
internal class CarDrawingException(message: String) : Exception(message)

/** Connects the graphics chip to one see-through surface. Use it on one thread only. */
internal class CarScreen(texture: SurfaceTexture) {

    private val display: EGLDisplay = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
    private var context: EGLContext = EGL14.EGL_NO_CONTEXT
    private var surface: EGLSurface = EGL14.EGL_NO_SURFACE

    init {
        val version = IntArray(2)
        require(EGL14.eglInitialize(display, version, 0, version, 1), "initialize")
        val config = config() ?: throw CarDrawingException("no display format")
        context = EGL14.eglCreateContext(display, config, EGL14.EGL_NO_CONTEXT, intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 3, EGL14.EGL_NONE), 0)
        require(context != EGL14.EGL_NO_CONTEXT, "context")
        surface = EGL14.eglCreateWindowSurface(display, config, texture, intArrayOf(EGL14.EGL_NONE), 0)
        // The car's thread keeps the pace itself; waiting here would hang while the app is hidden.
        if (surface == EGL14.EGL_NO_SURFACE || !EGL14.eglMakeCurrent(display, surface, surface, context)) {
            val error = EGL14.eglGetError()
            release()
            throw CarDrawingException("surface: $error")
        }
        EGL14.eglSwapInterval(display, 0)
    }

    private fun config(): EGLConfig? {
        val wish = intArrayOf(
            EGL14.EGL_RED_SIZE, BITS, EGL14.EGL_GREEN_SIZE, BITS, EGL14.EGL_BLUE_SIZE, BITS, EGL14.EGL_ALPHA_SIZE, BITS,
            EGL14.EGL_RENDERABLE_TYPE, EGLExt.EGL_OPENGL_ES3_BIT_KHR,
            // Smoothing is done in SmoothTarget, which needs a plain surface to copy to.
            EGL14.EGL_SAMPLE_BUFFERS, 0, EGL14.EGL_NONE,
        )
        val found = arrayOfNulls<EGLConfig>(1)
        val count = IntArray(1)
        return if (EGL14.eglChooseConfig(display, wish, 0, found, 0, 1, count, 0) && count[0] > 0) found[0] else null
    }

    fun show() = require(EGL14.eglSwapBuffers(display, surface), "swap")

    fun release() {
        EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
        if (surface != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(display, surface)
        if (context != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(display, context)
        // The display itself is shared with the rest of the app and stays open.
        EGL14.eglReleaseThread()
    }

    private fun require(ok: Boolean, step: String) {
        if (!ok) throw CarDrawingException("$step: ${EGL14.eglGetError()}")
    }

    private companion object {
        const val BITS = 8
    }
}
