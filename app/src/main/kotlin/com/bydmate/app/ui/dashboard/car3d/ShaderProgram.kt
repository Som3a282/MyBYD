package com.bydmate.app.ui.dashboard.car3d

import android.content.res.AssetManager
import android.opengl.GLES30

/** A drawing program for the graphics chip, read from the app's own files. */
internal class ShaderProgram(assets: AssetManager, name: String) {

    private val id = GLES30.glCreateProgram()
    private val places = mutableMapOf<String, Int>()

    init {
        listOf(GLES30.GL_VERTEX_SHADER to "vert", GLES30.GL_FRAGMENT_SHADER to "frag").forEach { (kind, ending) ->
            val text = assets.open("car3d/live/$name.$ending").bufferedReader().use { it.readText() }
            val shader = GLES30.glCreateShader(kind)
            GLES30.glShaderSource(shader, text)
            GLES30.glCompileShader(shader)
            val ok = IntArray(1)
            GLES30.glGetShaderiv(shader, GLES30.GL_COMPILE_STATUS, ok, 0)
            if (ok[0] == 0) throw CarDrawingException("$name.$ending: ${GLES30.glGetShaderInfoLog(shader)}")
            GLES30.glAttachShader(id, shader)
            GLES30.glDeleteShader(shader)
        }
        GLES30.glLinkProgram(id)
        val ok = IntArray(1)
        GLES30.glGetProgramiv(id, GLES30.GL_LINK_STATUS, ok, 0)
        if (ok[0] == 0) throw CarDrawingException("$name: ${GLES30.glGetProgramInfoLog(id)}")
    }

    fun use() = GLES30.glUseProgram(id)

    fun matrix(name: String, value: FloatArray) = GLES30.glUniformMatrix4fv(place(name), 1, false, value, 0)

    fun number(name: String, value: Float) = GLES30.glUniform1f(place(name), value)

    fun numbers(name: String, vararg value: Float) = when (value.size) {
        2 -> GLES30.glUniform2fv(place(name), 1, value, 0)
        3 -> GLES30.glUniform3fv(place(name), 1, value, 0)
        else -> GLES30.glUniform4fv(place(name), 1, value, 0)
    }

    private fun place(name: String): Int = places.getOrPut(name) { GLES30.glGetUniformLocation(id, name) }
}
