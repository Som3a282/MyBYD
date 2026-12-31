package com.bydmate.app.data.vehicle

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Door mirrors: fold (1) only at 0 km/h, open (2) at any speed, each request taken back with 0. */
class MirrorFoldChannelTest {
    private val writes = mutableListOf<Pair<String, Int>>()
    private var status = WriteOutcome.REAL
    private var speed: Float? = 0f
    private var state: Int? = OPEN
    /** What the car does with a request; by default the mirrors move. */
    private var onWrite: (Int) -> Unit = { if (it != 0) state = it }

    private val locked = object : LockedReader {
        override suspend fun readFloat(dev: Int, fid: Int): Float? = speed
        override suspend fun readInt(dev: Int, fid: Int): Int? = null
    }
    private val channel = MirrorFoldChannel(
        { name, value, beforeSend ->
            if (beforeSend(locked)) {
                writes += name to value
                onWrite(value)
                status
            } else {
                WriteOutcome.TRANSIENT
            }
        },
        { fid ->
            assertEquals(WriteAllowlist.MIRROR_STATE_FID, fid)
            state
        },
    )

    @Test fun `folds and opens, and takes each request back`() = runTest {
        assertEquals(MirrorFoldChannel.Result.OK, channel.actuate(fold = true).result)
        assertEquals(MirrorFoldChannel.Result.OK, channel.actuate(fold = false).result)
        assertEquals(
            listOf("mirrors_fold" to 1, "mirrors_release" to 0, "mirrors_unfold" to 2, "mirrors_release" to 0),
            writes,
        )
    }

    @Test fun `nothing is written when already there or when the state is unknown`() = runTest {
        assertEquals("already", channel.actuate(fold = false).verdict)
        for (unknown in listOf(null, 65535, -10011)) {
            state = unknown
            assertEquals("state=$unknown", MirrorFoldChannel.Result.UNREACHABLE, channel.actuate(fold = true).result)
        }
        assertTrue(writes.isEmpty())
    }

    @Test fun `fold is held while moving or at an unknown speed, opening is not`() = runTest {
        for (bad in listOf(1f, 60f, null)) {
            speed = bad
            assertEquals("speed=$bad", MirrorFoldChannel.Result.BLOCKED, channel.actuate(fold = true).result)
        }
        assertTrue(writes.isEmpty())
        state = FOLDED
        speed = 60f
        assertEquals(MirrorFoldChannel.Result.OK, channel.actuate(fold = false).result)
    }

    @Test fun `mirrors that stay put are no effect`() = runTest {
        onWrite = {}
        assertEquals(MirrorFoldChannel.Result.NO_EFFECT, channel.actuate(fold = true).result)
        assertEquals("mirrors_release", writes.last().first)
    }

    @Test fun `a lost answer still releases and is settled by the state`() = runTest {
        status = WriteOutcome.TRANSIENT
        assertEquals(MirrorFoldChannel.Result.OK, channel.actuate(fold = true).result)
        state = OPEN
        onWrite = {}
        assertEquals(MirrorFoldChannel.Result.UNREACHABLE, channel.actuate(fold = true).result)
        assertEquals(2, writes.count { it.first == "mirrors_release" })
    }

    private companion object {
        const val FOLDED = 1
        const val OPEN = 2
    }
}
