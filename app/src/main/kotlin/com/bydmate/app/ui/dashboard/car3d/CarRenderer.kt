package com.bydmate.app.ui.dashboard.car3d

import android.content.res.AssetManager
import android.opengl.GLES30
import com.bydmate.app.data.car.model3d.CarDraw
import com.bydmate.app.data.car.model3d.CarGroup
import com.bydmate.app.data.car.model3d.CarMaterial
import com.bydmate.app.data.car.model3d.CarMesh
import com.bydmate.app.data.car.model3d.CarPose
import com.bydmate.app.data.car.model3d.Placement

/** Paint as red, green, blue, roughness and metal. */
internal enum class CarPaint(val look: FloatArray) {
    SAND(floatArrayOf(0.40f, 0.315f, 0.215f, 0.36f, 0.3f)),
    WHITE(floatArrayOf(0.70f, 0.70f, 0.69f, 0.34f, 0.05f)),
    GREY(floatArrayOf(0.075f, 0.08f, 0.088f, 0.34f, 0.45f)),
    ;

    companion object {
        fun of(colour: String): CarPaint = entries.firstOrNull { it.name.equals(colour, ignoreCase = true) } ?: SAND
    }
}

/** Draws the car with OpenGL ES 3. Everything here runs on the thread that owns the [CarScreen]. */
internal class CarRenderer(assets: AssetManager, mesh: CarMesh) {

    private val body = ShaderProgram(assets, "car")
    private val ground = ShaderProgram(assets, "ground")
    private val target = SmoothTarget()
    private val outline = CarOutline(mesh)
    private val solid = mesh.draws.filterNot { it.material.clear }
    private val clear = mesh.draws.filter { it.material.clear }
    private val buffers = IntArray(3).also { GLES30.glGenBuffers(it.size, it, 0) }

    init {
        mesh.points.rewind()
        mesh.faces.rewind()
        fill(GLES30.GL_ARRAY_BUFFER, buffers[0], mesh.points.capacity(), mesh.points)
        fill(GLES30.GL_ELEMENT_ARRAY_BUFFER, buffers[1], mesh.faces.capacity(), mesh.faces)
        val square = CarMesh.buffer(GROUND.size * Float.SIZE_BYTES)
        square.asFloatBuffer().put(GROUND)
        fill(GLES30.GL_ARRAY_BUFFER, buffers[2], square.capacity(), square)
        check("upload")
    }

    private fun fill(kind: Int, buffer: Int, size: Int, data: java.nio.Buffer) {
        GLES30.glBindBuffer(kind, buffer)
        GLES30.glBufferData(kind, size, data, GLES30.GL_STATIC_DRAW)
    }

    fun draw(motion: CarMotion, paint: CarPaint, width: Int, height: Int) {
        val pose = motion.pose
        val camera = CarCamera(motion.turn)
        val view = camera.matrix(camera.bounds(outline.points(pose)), width, height)
        target.use(width, height)
        GLES30.glViewport(0, 0, width, height)
        GLES30.glClearColor(0f, 0f, 0f, 0f)
        GLES30.glDepthMask(true)
        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT or GLES30.GL_DEPTH_BUFFER_BIT)
        GLES30.glEnable(GLES30.GL_BLEND)
        GLES30.glBlendFunc(GLES30.GL_ONE, GLES30.GL_ONE_MINUS_SRC_ALPHA)
        drawGround(view, width, height)

        body.use()
        body.matrix("uCamera", view)
        body.numbers("uEye", camera.eye[0], camera.eye[1], camera.eye[2])
        // The panel in front would only leave a glare on the windows when seen from behind.
        body.number("uFront", ((FRONT_GONE - camera.eye[1]) / (2 * FRONT_GONE)).coerceIn(0f, 1f))
        bindCar()
        GLES30.glEnable(GLES30.GL_DEPTH_TEST)
        GLES30.glDepthFunc(GLES30.GL_LEQUAL)
        solid.forEach { drawPart(it, pose, paint) }
        outline.farthestFirst(clear, pose, camera).filter { pose[it.group] < CarPose.PANE_GONE || it.group == it.group.carrier }
            .forEach { drawGlass(it, pose, paint) }
        GLES30.glDisable(GLES30.GL_DEPTH_TEST)
        target.show()
    }

    fun check(step: String) {
        val error = GLES30.glGetError()
        if (error != GLES30.GL_NO_ERROR) throw CarDrawingException("$step: $error")
    }

    private fun drawGround(view: FloatArray, width: Int, height: Int) {
        ground.use()
        ground.matrix("uCamera", view)
        ground.numbers("uSize", width.toFloat(), height.toFloat())
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, buffers[2])
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 2, GLES30.GL_FLOAT, false, 0, 0)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, GROUND.size / 2)
    }

    private fun bindCar() {
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, buffers[0])
        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, buffers[1])
        repeat(3) { GLES30.glEnableVertexAttribArray(it) }
        GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, CarMesh.STRIDE, 0)
        GLES30.glVertexAttribPointer(1, 3, GLES30.GL_SHORT, true, CarMesh.STRIDE, CarMesh.DIRECTION_AT)
        GLES30.glVertexAttribPointer(2, CarMesh.LIGHTS, GLES30.GL_UNSIGNED_BYTE, true, CarMesh.STRIDE, CarMesh.LIGHT_AT)
    }

    /** Two passes, so that a double pane shows only its nearest side. */
    private fun drawGlass(draw: CarDraw, pose: CarPose, paint: CarPaint) {
        GLES30.glColorMask(false, false, false, false)
        drawPart(draw, pose, paint)
        GLES30.glColorMask(true, true, true, true)
        faces(draw)
    }

    private fun drawPart(draw: CarDraw, pose: CarPose, paint: CarPaint) {
        val material = draw.material
        val painted = material == CarMaterial.PAINT
        val colour = if (painted) paint.look else floatArrayOf(material.red, material.green, material.blue, material.rough, material.metal)
        body.matrix("uPiece", columns(pose.placement(draw.group)))
        body.numbers("uWide", pose.doorLight(draw.group), pose[CarGroup.TRUNK])
        body.numbers("uColour", colour[0], colour[1], colour[2])
        body.numbers("uFinish", colour[3], colour[4], material.opacity, material.coat)
        body.number("uGlow", material.glow)
        faces(draw)
    }

    private fun faces(draw: CarDraw) =
        GLES30.glDrawElements(GLES30.GL_TRIANGLES, draw.count, GLES30.GL_UNSIGNED_INT, draw.first * Int.SIZE_BYTES)

    private companion object {
        const val FRONT_GONE = 2f
        val GROUND = floatArrayOf(-3f, -5f, 3f, -5f, -3f, 5f, 3f, 5f)

        fun columns(placement: Placement): FloatArray = FloatArray(16) { i ->
            val row = i % 4
            if (row == 3) (if (i == 15) 1f else 0f) else placement.cells[row * 4 + i / 4]
        }
    }
}
