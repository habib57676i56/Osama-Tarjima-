package com.example.engine

import com.example.data.local.SubtitleSegmentEntity
import java.util.Locale

object SrtExporter {

    fun toSrtString(
        segments: List<SubtitleSegmentEntity>,
        includeOriginal: Boolean
    ): String {
        if (segments.isEmpty()) return ""
        val sb = StringBuilder()
        var index = 1
        for (seg in segments.sortedBy { it.startMs }) {
            val translated = seg.translatedText.trim()
            val original = seg.originalText.trim()
            if (translated.isEmpty() && original.isEmpty()) continue

            sb.append(index++).append('\n')
            sb.append(formatSrtTime(seg.startMs))
                .append(" --> ")
                .append(formatSrtTime(seg.endMs))
                .append('\n')
            if (translated.isNotEmpty()) {
                sb.append(translated).append('\n')
            }
            if (includeOriginal && original.isNotEmpty() && original != translated) {
                sb.append(original).append('\n')
            }
            sb.append('\n')
        }
        return sb.toString()
    }

    fun formatSrtTime(ms: Long): String {
        val clamped = ms.coerceAtLeast(0L)
        val hours = clamped / 3_600_000L
        val minutes = (clamped % 3_600_000L) / 60_000L
        val seconds = (clamped % 60_000L) / 1000L
        val millis = clamped % 1000L
        return String.format(Locale.US, "%02d:%02d:%02d,%03d", hours, minutes, seconds, millis)
    }
}
