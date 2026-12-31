package com.bydmate.app.ui.dashboard.car3d

import android.opengl.GLES30

/** A drawing with several samples per dot, for smooth edges on every screen; [show] puts it on the surface. */
internal class SmoothTarget {

    private val frame = IntArray(1)
    private val layers = IntArray(2)
    private var width = 0
    private var height = 0

    fun use(width: Int, height: Int) {
        if (width != this.width || height != this.height) resize(width, height)
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, frame[0])
    }

    private fun resize(width: Int, height: Int) {
        GLES30.glDeleteFramebuffers(1, frame, 0)
        GLES30.glDeleteRenderbuffers(layers.size, layers, 0)
        GLES30.glGenFramebuffers(1, frame, 0)
        GLES30.glGenRenderbuffers(layers.size, layers, 0)
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, frame[0])
        attach(layers[0], GLES30.GL_RGBA8, GLES30.GL_COLOR_ATTACHMENT0, width, height)
        attach(layers[1], GLES30.GL_DEPTH_COMPONENT24, GLES30.GL_DEPTH_ATTACHMENT, width, height)
        val state = GLES30.glCheckFramebufferStatus(GLES30.GL_FRAMEBUFFER)
        if (state != GLES30.GL_FRAMEBUFFER_COMPLETE) throw CarDrawingException("smooth target: $state")
        this.width = width
        this.height = height
    }

    private fun attach(layer: Int, format: Int, place: Int, width: Int, height: Int) {
        GLES30.glBindRenderbuffer(GLES30.GL_RENDERBUFFER, layer)
        // Every OpenGL ES 3 device can do four samples.
        GLES30.glRenderbufferStorageMultisample(GLES30.GL_RENDERBUFFER, SAMPLES, format, width, height)
        GLES30.glFramebufferRenderbuffer(GLES30.GL_FRAMEBUFFER, place, GLES30.GL_RENDERBUFFER, layer)
    }

    fun show() {
        GLES30.glBindFramebuffer(GLES30.GL_DRAW_FRAMEBUFFER, 0)
        GLES30.glBlitFramebuffer(0, 0, width, height, 0, 0, width, height, GLES30.GL_COLOR_BUFFER_BIT, GLES30.GL_NEAREST)
        // The depth is not needed any more; saying so saves the chip from storing it.
        GLES30.glInvalidateFramebuffer(GLES30.GL_READ_FRAMEBUFFER, 1, intArrayOf(GLES30.GL_DEPTH_ATTACHMENT), 0)
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
    }

    private companion object {
        const val SAMPLES = 4
    }
}
