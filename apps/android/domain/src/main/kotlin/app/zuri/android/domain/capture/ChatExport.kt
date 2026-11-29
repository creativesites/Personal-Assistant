package app.zuri.android.domain.capture

import java.time.LocalDateTime
import java.time.ZoneId

/**
 * WhatsApp's "Export chat" text (M14): one file per chat, lines like
 *   28/11/2026, 14:05 - Chanda: See you at 3        (Android)
 *   [28/11/2026, 14:05:22] Chanda: See you at 3     (iPhone)
 *   11/28/26, 2:05 PM - Chanda: See you at 3        (US locale)
 * A message can run over several lines; system lines ("Messages are end-to-end encrypted") have no
 * sender. Day/month order is worked out from the file itself (any first number above 12 means
 * day-first), defaulting to day-first as in Zambia.
 */
data class ExportedMessage(val sentAt: Long, val sender: String, val text: String, val media: Boolean)
data class ChatExportParse(val chatName: String?, val messages: List<ExportedMessage>, val senders: List<String>)

interface ChatExportImporter {
    /** Imports into the chat with [chatName] (or a new one); [me] is which sender is the owner. Returns how many were new. */
    suspend fun import(chatName: String, parsed: ChatExportParse, me: String?): Result<Int>
}

object ChatExport {
    private val line = Regex(
        """^\[?(\d{1,2})[/.\-](\d{1,2})[/.\-](\d{2,4}),?\s+(\d{1,2}):(\d{2})(?::(\d{2}))?\s*([AaPp]\.?\s?[Mm]\.?)?\]?\s*(?:-\s*)?(.*)$""",
    )
    private val mediaMarkers = listOf("<Media omitted>", "image omitted", "video omitted", "audio omitted", "sticker omitted", "document omitted", "GIF omitted", "(file attached)")

    /** "WhatsApp Chat with Chanda Mwale.txt" → "Chanda Mwale". */
    fun chatNameFromFile(fileName: String?): String? = fileName?.substringAfterLast('/')
        ?.removeSuffix(".txt")?.removeSuffix(".zip")
        ?.let { Regex("""(?i)^WhatsApp Chat (?:with|-)\s*(.+)$""").find(it)?.groupValues?.get(1) ?: it }
        ?.trim()?.takeIf { it.isNotEmpty() }

    /** True when [text] looks like an export (a few lines in the format above). */
    fun looksLikeExport(text: String): Boolean = text.lineSequence().take(40).count { line.matches(it.trimStart('‎', '﻿')) } >= 2

    fun parse(text: String, fileName: String? = null, zone: ZoneId = ZoneId.systemDefault()): ChatExportParse {
        val rows = text.lines().map { it.trimStart('‎', '﻿') }
        val heads = rows.mapNotNull { line.matchEntire(it) }
        val dayFirst = heads.none { it.groupValues[2].toInt() > 12 } || heads.any { it.groupValues[1].toInt() > 12 }
        val out = mutableListOf<ExportedMessage>()
        var cur: Triple<Long, String, StringBuilder>? = null
        fun flush() { cur?.let { (t, who, b) -> val body = b.toString().trim(); out += ExportedMessage(t, who, body.takeUnless { m -> mediaMarkers.any { body.contains(it, true) } } ?: "", mediaMarkers.any { body.contains(it, true) }) }; cur = null }
        for (r in rows) {
            val m = line.matchEntire(r)
            if (m == null) { cur?.third?.append('\n')?.append(r); continue }
            flush()
            val g = m.groupValues
            val (d, mo) = if (dayFirst) g[1].toInt() to g[2].toInt() else g[2].toInt() to g[1].toInt()
            val y = g[3].toInt().let { if (it < 100) 2000 + it else it }
            var h = g[4].toInt()
            val ampm = g[7].lowercase().replace(".", "").replace(" ", "")
            if (ampm == "pm" && h < 12) h += 12
            if (ampm == "am" && h == 12) h = 0
            val at = runCatching { LocalDateTime.of(y, mo, d, h, g[5].toInt(), g[6].ifEmpty { "0" }.toInt()).atZone(zone).toInstant().toEpochMilli() }.getOrNull() ?: continue
            val rest = g[8]
            val colon = rest.indexOf(": ")
            if (colon <= 0) continue // a system line: no sender
            cur = Triple(at, rest.substring(0, colon).trim(), StringBuilder(rest.substring(colon + 2)))
        }
        flush()
        return ChatExportParse(chatNameFromFile(fileName), out, out.map { it.sender }.distinct())
    }
}
