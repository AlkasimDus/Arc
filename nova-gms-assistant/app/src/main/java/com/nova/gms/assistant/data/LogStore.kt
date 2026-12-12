package com.nova.gms.assistant.data

import android.content.Context
import com.nova.gms.assistant.model.LogEntry
import com.nova.gms.assistant.model.LogLevel
import java.io.File

/**
 * Plain-text, JSON-free append-only log store in the app's private
 * files directory. One entry per line, field-separated with '|'.
 * No network, no exfiltration: everything stays on-device.
 */
class LogStore(context: Context) {

    private val lock = Any()

    private val file: File = File(context.filesDir, "nova-gms-assistant-logs.txt")

    fun load(): List<LogEntry> {
        if (!file.exists()) return emptyList()
        return file.readLines().filter { it.isNotBlank() }.mapNotNull { line ->
            val parts = line.split('|', limit = 4)
            if (parts.size < 4) return@mapNotNull null
            val ts = parts[0].toLongOrNull() ?: return@mapNotNull null
            val level = runCatching { LogLevel.valueOf(parts[1]) }.getOrDefault(LogLevel.INFO)
            LogEntry(ts, level, parts[2], parts[3])
        }.sortedByDescending { it.timestampMs }
    }

    fun append(entry: LogEntry) {
        synchronized(lock) {
          runCatching {
            file.parentFile?.mkdirs()
            val line = "${entry.timestampMs}|${entry.level.name}|${entry.source}|${entry.message.replace("\n", " ")}"
            file.appendText(line + "\n")
          }
        }
    }

    fun clear() {
        synchronized(lock) { runCatching { file.delete() } }
    }

    /** Rolling-cap the stored log to keep the file small. */
    fun trim(maxEntries: Int = 200) {
        synchronized(lock) {
        val entries = load().sortedByDescending { it.timestampMs }.take(maxEntries)
        runCatching {
            file.parentFile?.mkdirs()
            file.writeText(entries.sortedBy { it.timestampMs }.joinToString("\n") { e ->
                "${e.timestampMs}|${e.level.name}|${e.source}|${e.message}"
            } + "\n")
        }
        }
    }
}
