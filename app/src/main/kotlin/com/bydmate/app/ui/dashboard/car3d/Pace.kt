package com.bydmate.app.ui.dashboard.car3d

import android.util.Log
import com.bydmate.app.data.car.model3d.CarMeshSource

/** Notes in the log how smoothly one movement was drawn. */
internal class Pace {

    private var frames = 0
    private var total = 0L
    private var longest = 0L

    fun add(nanos: Long) {
        frames++
        total += nanos
        longest = maxOf(longest, nanos)
    }

    fun report() {
        if (frames >= WORTH_NOTING) {
            Log.i(CarMeshSource.TAG, "$frames frames, ${total / frames / NANOS_IN_MS} ms each, longest ${longest / NANOS_IN_MS} ms")
        }
        frames = 0
        total = 0L
        longest = 0L
    }

    private companion object {
        const val WORTH_NOTING = 10
        const val NANOS_IN_MS = 1_000_000
    }
}
