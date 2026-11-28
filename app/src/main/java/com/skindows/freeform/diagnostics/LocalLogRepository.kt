package com.skindows.freeform.diagnostics

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.atomic.AtomicLong

class LocalLogRepository(private val maxEntries: Int = 200) {

    private val lock = Any()
    private val idGenerator = AtomicLong(0L)
    private val buffer = ArrayDeque<DiagnosticEntry>(maxEntries)
    private val _entries = MutableStateFlow<List<DiagnosticEntry>>(emptyList())
    val entries: StateFlow<List<DiagnosticEntry>> = _entries.asStateFlow()

    fun logInfo(tag: String, message: String, detail: String? = null) {
        append(DiagnosticLevel.INFO, tag, message, detail)
    }

    fun logWarn(tag: String, message: String, detail: String? = null) {
        append(DiagnosticLevel.WARN, tag, message, detail)
    }

    fun logError(tag: String, message: String, throwable: Throwable? = null) {
        val detail = throwable?.let { "${it::class.java.simpleName}: ${it.message ?: "Sin detalle"}" }
        append(DiagnosticLevel.ERROR, tag, message, detail)
    }

    fun logError(tag: String, message: String, detail: String?) {
        append(DiagnosticLevel.ERROR, tag, message, detail)
    }

    private fun append(level: DiagnosticLevel, tag: String, message: String, detail: String?) {
        val snapshot: List<DiagnosticEntry>
        synchronized(lock) {
            if (buffer.size >= maxEntries) {
                buffer.removeFirst()
            }
            buffer.addLast(
                DiagnosticEntry(
                    id = idGenerator.incrementAndGet(),
                    timestamp = System.currentTimeMillis(),
                    level = level,
                    tag = tag,
                    message = message,
                    detail = detail
                )
            )
            snapshot = buffer.toList().asReversed()
        }
        _entries.value = snapshot
    }

    fun clear() {
        synchronized(lock) {
            buffer.clear()
        }
        _entries.value = emptyList()
    }

    fun exportText(): String {
        val snapshot = synchronized(lock) { buffer.toList() }
        if (snapshot.isEmpty()) return "Sin registros locales en Skindows."
        return snapshot.joinToString(separator = "\n") { it.formatLine() }
    }
}
