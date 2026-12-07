package com.mantra.kmap

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

object Trail {

    private val _fix = MutableStateFlow<Fix?>(null)
    val fix: StateFlow<Fix?> = _fix.asStateFlow()

    private val _stats = MutableStateFlow(TrackStats.EMPTY)
    val stats: StateFlow<TrackStats> = _stats.asStateFlow()

    private val _recordingSince = MutableStateFlow<Long?>(null)

    val recordingSince: StateFlow<Long?> = _recordingSince.asStateFlow()

    private val _paused = MutableStateFlow(false)
    val paused: StateFlow<Boolean> = _paused.asStateFlow()

    private val _rejected = MutableStateFlow(0)

    val rejected: StateFlow<Int> = _rejected.asStateFlow()

    private val _line = MutableStateFlow<List<Fix>>(emptyList())

    val line: StateFlow<List<Fix>> = _line.asStateFlow()

    private val _note = MutableStateFlow<String?>(null)

    val note: StateFlow<String?> = _note.asStateFlow()

    private var recording: Recording? = null
    private var lastAcceptedMs: Long = Long.MIN_VALUE

    @Synchronized
    fun start(startedMs: Long) {
        recording = Recording(startedMs)
        lastAcceptedMs = Long.MIN_VALUE
        _recordingSince.value = startedMs
        _paused.value = false
        _rejected.value = 0
        _stats.value = TrackStats.EMPTY
        _line.value = emptyList()
    }

    @Synchronized
    fun stop(): List<Fix> {
        val points = recording?.snapshot() ?: emptyList()
        recording = null
        _recordingSince.value = null
        _paused.value = false
        _line.value = emptyList()
        return points
    }

    @Synchronized
    fun pause() {
        recording?.pause()
        _paused.value = true
    }

    @Synchronized
    fun resume() {
        recording?.resume()
        _paused.value = false
    }

    @Synchronized
    fun isRecording(): Boolean = recording != null

    @Synchronized
    fun onFix(fix: Fix): Fix? {
        _fix.value = fix
        val rec = recording ?: return null
        if (fix.timeMs <= lastAcceptedMs) return null
        val before = rec.rejectedCount()
        val accepted = rec.offer(fix)
        if (accepted != null) {
            lastAcceptedMs = fix.timeMs
            _line.value = rec.snapshot()
        }
        if (rec.rejectedCount() != before) _rejected.value = rec.rejectedCount()
        _stats.value = rec.stats()
        return accepted
    }

    private val _justFinished = MutableStateFlow<java.io.File?>(null)

    val justFinished: StateFlow<java.io.File?> = _justFinished.asStateFlow()

    fun finished(file: java.io.File?) {
        _justFinished.value = file
    }

    fun dealtWith() {
        _justFinished.value = null
    }

    private val _managerNote = MutableStateFlow<String?>(null)

    val managerNote: StateFlow<String?> = _managerNote.asStateFlow()

    fun sayInManager(message: String?) {
        _managerNote.value = message
    }

    fun say(message: String?) {
        _note.value = message
    }
}
