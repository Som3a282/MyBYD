package com.bydmate.app.data.car

import android.content.res.AssetManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.util.Log

/** The finished picture and the part of it that has to be in view. */
class CarModelFrame(val bitmap: Bitmap, val view: Rect, val fromBehind: Boolean)

/**
 * Puts the car together from the pictures in `assets/car3d/<car>`: the whole car in `<colour>/`, and
 * for each open door or window the piece that changes, with a mask in `mask/` that says where.
 * `parts.txt` lists where every piece goes (name x y width height).
 */
object CarModelPictures {

    private const val TAG = "CarModelPictures"
    private const val ROOT = "car3d"

    fun parseParts(text: String): Map<String, Rect> = text.lineSequence()
        .map { it.trim().split(' ') }
        .filter { it.size == PART_FIELDS }
        .associate { line ->
            val (x, y, width) = line.drop(1).map(String::toInt)
            line.first() to Rect(x, y, x + width, y + line.last().toInt())
        }

    /** Reads files: call it off the main thread. Null when a picture is missing. */
    fun compose(assets: AssetManager, model: CarModel, shape: CarShape): CarModelFrame? = runCatching {
        val root = "$ROOT/${model.car}"
        val parts = assets.open("$root/parts.txt").bufferedReader().use { parseParts(it.readText()) }
        val names = shape.layers()
        val base = names.first()
        val picture = checkNotNull(read(assets, "$root/${model.colour}/$base.webp"))
        val canvas = Canvas(picture)
        names.drop(1).forEach { name ->
            val at = parts.getValue(name)
            val x = at.left.toFloat()
            val y = at.top.toFloat()
            canvas.drawBitmap(checkNotNull(read(assets, "$root/mask/$name.webp")), x, y, CUT)
            canvas.drawBitmap(checkNotNull(read(assets, "$root/${model.colour}/$name.webp")), x, y, FILL)
        }
        val behind = base == "rear"
        val shadow = checkNotNull(read(assets, "$root/shadow_${if (behind) "rear" else "front"}.webp"))
        canvas.drawBitmap(shadow, null, Rect(0, 0, picture.width, picture.height), UNDER)
        CarModelFrame(picture, parts.getValue(base), behind)
    }.onFailure { Log.w(TAG, "no picture for $model $shape", it) }.getOrNull()

    private fun read(assets: AssetManager, path: String): Bitmap? = assets.open(path).use {
        BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inMutable = true; inScaled = false })
    }

    private fun paint(mode: PorterDuff.Mode) = Paint(Paint.FILTER_BITMAP_FLAG).apply { xfermode = PorterDuffXfermode(mode) }

    private const val PART_FIELDS = 5
    private val CUT = paint(PorterDuff.Mode.DST_OUT)
    private val FILL = paint(PorterDuff.Mode.ADD)
    private val UNDER = paint(PorterDuff.Mode.DST_OVER)
}
