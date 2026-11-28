package com.skindows.freeform.diagnostics

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class DiagnosticLevel(val label: String) {
    INFO("INFO"),
    WARN("WARN"),
    ERROR("ERROR")
}

data class DiagnosticEntry(
    val id: Long,
    val timestamp: Long,
    val level: DiagnosticLevel,
    val tag: String,
    val message: String,
    val detail: String? = null
) {
    fun formatLine(): String {
        val formatter = SimpleDateFormat("HH:mm:ss.SSS", Locale.getDefault())
        val time = formatter.format(Date(timestamp))
        val suffix = if (detail.isNullOrBlank()) "" else " | $detail"
        return "[$time] [${level.label}] [$tag] $message$suffix"
    }
}
