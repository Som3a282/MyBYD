package com.bydmate.app.ui.dashboard.car3d

import android.content.Context
import android.graphics.SurfaceTexture
import android.opengl.GLES30
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.Process
import android.util.Log
import android.view.Choreographer
import com.bydmate.app.data.car.CarShape
import com.bydmate.app.data.car.model3d.CarMeshSource
import com.bydmate.app.data.car.model3d.LiveCarChoice

/**
 * Draws the 3D car on a thread of its own, and only while something on it moves. Whatever goes wrong
 * ends in [onFailed]; the caller then shows the pictures. Both callbacks come on the main thread.
 */
@Suppress("TooManyFunctions") // one small step each, all for the same thread
internal class CarStage(private val context: Context, private val onShown: () -> Unit, private val onFailed: () -> Unit) {

    private val choice = LiveCarChoice.get(context)
    private val main = Handler(Looper.getMainLooper())
    private val thread = HandlerThread("car3d").apply { start() }
    private val worker = Handler(thread.looper)
    private val motion = CarMotion()
    private var paint = CarPaint.SAND
    private var texture: SurfaceTexture? = null
    private var screen: CarScreen? = null
    private var renderer: CarRenderer? = null
    private var width = 0
    private var height = 0
    private var frames = 0
    private var owed = 0
    private val pace = Pace()
    private var last = 0L
    private var queued = false
    private val frame = Choreographer.FrameCallback(::onFrame)

    /** Takes over [texture] and lets go of it in [close]. */
    fun open(texture: SurfaceTexture, width: Int, height: Int) = post {
        this.texture = texture
        this.width = width
        this.height = height
        // The first load takes a while and must not slow the rest of the app; its helpers inherit this.
        Process.setThreadPriority(Process.THREAD_PRIORITY_DEFAULT + AFTER_OTHERS)
        val mesh = CarMeshSource(context).load() ?: throw CarDrawingException("no model")
        Process.setThreadPriority(Process.THREAD_PRIORITY_DISPLAY)
        // Not earlier: switching the car off during the load is not a crash of the graphics driver.
        choice.starting()
        screen = CarScreen(texture)
        renderer = CarRenderer(context.assets, mesh)
        Log.i(CarMeshSource.TAG, "drawing with ${GLES30.glGetString(GLES30.GL_RENDERER)}, $width x $height")
        ask()
    }

    fun resize(width: Int, height: Int) = post {
        this.width = width
        this.height = height
        // The first frames may still land in buffers of the old size.
        owed = FRAMES_AFTER_RESIZE
        ask()
    }

    fun show(shape: CarShape, paint: CarPaint) = post {
        this.paint = paint
        motion.show(shape)
        ask()
    }

    fun grab() = post { motion.grab() }

    fun drag(degrees: Float) = post {
        motion.drag(degrees)
        ask()
    }

    fun letGo() = post {
        motion.release()
        ask()
    }

    fun close() {
        worker.post {
            // Only a start that was still going on has left a mark.
            if (frames < FRAMES_TO_TRUST) choice.endedWell()
            release()
            // Not earlier: until now the view may still have been using it.
            texture?.release()
            texture = null
            thread.quitSafely()
        }
    }

    private fun post(step: () -> Unit) {
        worker.post { guarded(step) }
    }

    /** Broad on purpose: a car that cannot be drawn must never take the dashboard down. */
    @Suppress("TooGenericExceptionCaught")
    private fun guarded(step: () -> Unit) {
        try {
            step()
        } catch (e: Exception) {
            fail(e)
        } catch (e: OutOfMemoryError) {
            fail(e)
        }
    }

    private fun fail(why: Throwable) {
        Log.w(CarMeshSource.TAG, "pictures instead of the 3D car: ${why.message}", why)
        choice.failed()
        release()
        main.post(onFailed)
    }

    private fun release() {
        Choreographer.getInstance().removeFrameCallback(frame)
        renderer = null
        screen?.release()
        screen = null
    }

    private fun ask() {
        if (queued || renderer == null) return
        queued = true
        worker.removeCallbacks(goBack)
        Choreographer.getInstance().postFrameCallback(frame)
    }

    private val goBack = Runnable {
        guarded {
            motion.home()
            ask()
        }
    }

    private fun onFrame(now: Long) = guarded {
        queued = false
        val renderer = renderer ?: return@guarded
        // After a rest the clock starts anew, or the first step would jump to the end.
        val passed = if (last == 0L) 0L else now - last
        val seconds = (passed / NANOS).coerceAtMost(LONGEST_STEP)
        if (passed > 0) pace.add(passed)
        last = now
        motion.step(seconds)
        if (width > 0 && height > 0) {
            renderer.draw(motion, paint, width, height)
            if (frames < FRAMES_TO_TRUST) renderer.check("draw")
            screen?.show()
            if (++frames == FRAMES_TO_TRUST) trusted()
        }
        rest()
    }

    private fun trusted() {
        choice.shown()
        main.post(onShown)
    }

    private fun rest() {
        if (motion.moving || frames < FRAMES_TO_TRUST || owed-- > 0) return ask()
        owed = 0
        last = 0L
        pace.report()
        if (motion.away) worker.postDelayed(goBack, STAY_MS)
    }

    private companion object {
        const val FRAMES_TO_TRUST = 3
        const val FRAMES_AFTER_RESIZE = 4
        const val AFTER_OTHERS = 5
        const val NANOS = 1e9f
        const val STAY_MS = 8_000L
        const val LONGEST_STEP = 0.05f
    }
}
