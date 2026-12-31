package com.bydmate.app.data.loop

import android.os.SystemClock
import android.util.Log
import com.bydmate.app.data.local.EnergyDataReader
import com.bydmate.app.data.local.dao.LastStateDao
import com.bydmate.app.data.nativestack.ParsReader
import com.bydmate.app.data.remote.DiParsData
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject
import javax.inject.Singleton

/**
 * A polled snapshot and when its read started, on the monotonic clock
 * ([SystemClock.elapsedRealtime]). The time is set once, where the snapshot is produced, so a
 * replay to a later subscriber (a service restarted in the same process) keeps the old time.
 */
data class TimedSnapshot(val data: DiParsData, val measuredAtElapsedMs: Long)

/**
 * Single owner of NativeParsReader. All read consumers subscribe to [flow].
 * Cadence is decided per tick via [LoopFsm.classify]; backoff applies when
 * fetch() returns null.
 */
@Suppress("TooManyFunctions")
@Singleton
class SharedAdaptiveLoop constructor(
    private val parsReader: ParsReader,
    private val lastStateDao: LastStateDao,
    private val energyDataReader: EnergyDataReader,
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val cadence: CadenceConfig = CadenceConfig.default(),
    private val elapsedNow: () -> Long = SystemClock::elapsedRealtime,
) {
    private val _flow = MutableSharedFlow<DiParsData>(
        replay = 1, extraBufferCapacity = 0,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    val flow: SharedFlow<DiParsData> = _flow.asSharedFlow()

    /** [flow] with the measurement time of each snapshot. */
    private val _samples = MutableSharedFlow<TimedSnapshot>(
        replay = 1, extraBufferCapacity = 0,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    val samples: SharedFlow<TimedSnapshot> = _samples.asSharedFlow()

    private val _connected = MutableStateFlow(false)
    val connected: StateFlow<Boolean> = _connected.asStateFlow()

    private data class PersistedSnapshot(
        val ts: Long,
        val soc: Int?,
        val mileage: Double?,
        val totalElec: Double?,
        val ignition: Int?,
        val energydataAvailable: Int,
    ) {
        fun matchesUrgent(data: DiParsData, ignition: Int?): Boolean =
            this.ignition == ignition && soc == data.soc

        fun matchesData(data: DiParsData): Boolean =
            mileage == data.mileage && totalElec == data.totalElecConsumption
    }

    private var job: Job? = null
    private var lastPersisted: PersistedSnapshot? = null

    /** Wall-clock seam for tests and benchmarks. */
    internal var wallNow: () -> Long = System::currentTimeMillis

    companion object {
        /** Max staleness of last_state.ts between writes; 5× inside TripRecorder's 5-min cold-start gap. */
        const val HEARTBEAT_MS = 60_000L
        /** Min disk-write interval when ignition and SOC are unchanged; well inside CounterSnapshotWriter's 90 s window. */
        const val MIN_WRITE_INTERVAL_MS = 15_000L
        private const val READY = 2
        private const val ATTENTIVE_MS = 600_000L
        internal const val ATTENTIVE_POLL_MS = 2_000L
        private const val ATTENTIVE_RETRY_MS = 5_000L
        private const val TAG = "SharedAdaptiveLoop"
    }

    @Synchronized
    fun start(scope: CoroutineScope): Job {
        job?.takeIf { it.isActive }?.let { return it }
        job = scope.launch(dispatcher) { runLoop() }
        return job!!
    }

    fun stop() { job?.cancel(); job = null }

    private val wake = Channel<Unit>(Channel.CONFLATED)

    @Volatile private var attentiveUntilMs = 0L

    /** Someone is at the car: reads it now instead of waiting out the slow pause of a car that was off
     *  or unreachable, and keeps reading quickly for a while. The screen wakes when the door opens,
     *  the start can come minutes later. */
    fun wakeUp() {
        attentiveUntilMs = elapsedNow() + ATTENTIVE_MS
        wake.trySend(Unit)
    }

    /** True when [wakeUp] cut the pause short. */
    private suspend fun pause(ms: Long): Boolean = withTimeoutOrNull(ms) { wake.receive() } != null

    private fun attentive(): Boolean = elapsedNow() < attentiveUntilMs

    private fun intervalAfter(data: DiParsData): Long {
        val usual = cadence.intervalFor(LoopFsm.classify(data))
        val waitingForStart = data.powerState != null && data.powerState != READY && attentive()
        return if (waitingForStart) minOf(usual, ATTENTIVE_POLL_MS) else usual
    }

    private suspend fun runLoop() {
        var consecutiveNull = 0
        while (true) {
            // Taken before the read: the snapshot is never younger than this.
            val readStartedAt = elapsedNow()
            val data = runCatching { parsReader.fetch() }
                .onFailure {
                    com.bydmate.app.diagnostics.PerfMetrics.recordPollFetch(
                        durationMs = (elapsedNow() - readStartedAt).coerceAtLeast(0L),
                        transport = com.bydmate.app.diagnostics.PerfMetrics.PollTransport.NONE,
                    )
                }
                .getOrNull()
            if (data == null) {
                consecutiveNull++
                _connected.value = false
                com.bydmate.app.diagnostics.PerfMetrics.maybeEmitSummary()
                val backoff = (cadence.intervalFor(LoopState.IDLE) * pow15(consecutiveNull))
                    .coerceAtMost(if (attentive()) ATTENTIVE_RETRY_MS else CadenceConfig.MAX_POLL_INTERVAL_MS)
                if (pause(backoff)) consecutiveNull = 0
                continue
            }
            consecutiveNull = 0
            _connected.value = true
            _samples.emit(TimedSnapshot(data, readStartedAt))
            _flow.emit(data)
            runCatching { persistSnapshot(data) }
                .onFailure { Log.w(TAG, "persistSnapshot failed, loop continues", it) }
            pause(intervalAfter(data))
        }
    }

    private suspend fun persistSnapshot(data: DiParsData) {
        val now = wallNow()
        val ignition = data.powerState
        val prev = loadOrGetLastPersisted()
        if (prev == null) {
            writeSnapshotAndCache(now, data, ignition, currentEnergyAvailable())
            return
        }
        val elapsed = now - prev.ts
        val urgentChange = !prev.matchesUrgent(data, ignition)
        if (!urgentChange && shouldSkipPersist(prev, data, elapsed)) return
        val energyAvail = currentEnergyAvailable()
        if (!urgentChange && prev.energydataAvailable == energyAvail && elapsed in 0L until MIN_WRITE_INTERVAL_MS) return
        writeSnapshotAndCache(now, data, ignition, energyAvail)
    }

    private fun currentEnergyAvailable(): Int = if (energyDataReader.isAvailable()) 1 else 0

    private fun shouldSkipPersist(prev: PersistedSnapshot, data: DiParsData, elapsed: Long): Boolean {
        if (!prev.matchesData(data) || elapsed !in 0L until HEARTBEAT_MS) return false
        return elapsed < MIN_WRITE_INTERVAL_MS || currentEnergyAvailable() == prev.energydataAvailable
    }

    /** Seeds the in-memory snapshot cache from Room once; subsequent ticks skip the SELECT completely. */
    private suspend fun loadOrGetLastPersisted(): PersistedSnapshot? {
        lastPersisted?.let { return it }
        com.bydmate.app.diagnostics.PerfMetrics.recordSqlRead()
        val row = lastStateDao.getCurrent() ?: return null
        return PersistedSnapshot(
            ts = row.ts,
            soc = row.soc,
            mileage = row.mileage,
            totalElec = row.totalElec,
            ignition = row.ignition,
            energydataAvailable = row.energydataAvailable,
        ).also { lastPersisted = it }
    }

    /**
     * Snapshot-only write: never touches open_trip_id / trip_start_*, which TripRecorder owns.
     * Updates [lastPersisted] only after the SQLite write succeeds so a transient I/O error retries.
     */
    private suspend fun writeSnapshotAndCache(
        now: Long,
        data: DiParsData,
        ignition: Int?,
        energyAvail: Int,
    ) {
        com.bydmate.app.diagnostics.PerfMetrics.recordSqlWrite()
        lastStateDao.writeSnapshot(
            ts = now,
            soc = data.soc,
            mileage = data.mileage,
            totalElec = data.totalElecConsumption,
            ignition = ignition,
            energydataAvailable = energyAvail,
        )
        lastPersisted = PersistedSnapshot(
            ts = now,
            soc = data.soc,
            mileage = data.mileage,
            totalElec = data.totalElecConsumption,
            ignition = ignition,
            energydataAvailable = energyAvail,
        )
    }

    private fun pow15(n: Int): Long {
        var v = 1.0
        repeat(n) { v *= 1.5 }
        return v.toLong().coerceAtLeast(1L)
    }
}
