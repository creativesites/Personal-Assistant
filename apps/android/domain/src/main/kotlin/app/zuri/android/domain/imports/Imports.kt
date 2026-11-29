package app.zuri.android.domain.imports

/**
 * Importing records from a file the owner makes anywhere, usually by asking their everyday AI
 * ("turn my customer notes into this format"). Each kind documents its fields, ships a sample in
 * JSON and CSV, and a ready prompt. Parsing is forgiving about shape and header names, strict about
 * required fields, and never invents values. Built to be reused by other parts of the app.
 */
data class ImportField(val name: String, val required: Boolean, val description: String, val example: String, val aliases: List<String> = emptyList())

enum class ImportKind(val key: String, val label: String, val fields: List<ImportField>) {
    CUSTOMERS("customers", "Customers", listOf(
        ImportField("name", true, "Person or business name", "Chilufya Banda", listOf("customer", "client", "full name", "contact")),
        ImportField("phone", false, "WhatsApp number with country code", "+260971234567", listOf("phone number", "mobile", "whatsapp", "cell", "tel")),
        ImportField("email", false, "Email address", "chilufya@example.com", listOf("e-mail", "mail")),
        ImportField("company", false, "Company they work for", "Banda Uniforms Ltd", listOf("business", "organisation", "organization", "employer")),
    )),
    PRODUCTS("products", "Products & services", listOf(
        ImportField("name", true, "What you sell", "School uniform, size 8", listOf("product", "item", "service", "title")),
        ImportField("price", false, "Selling price, numbers only (in your currency)", "250", listOf("selling price", "unit price", "amount", "rate", "cost to customer")),
        ImportField("type", false, "product or service", "product", listOf("kind", "item type")),
        ImportField("category", false, "Group it belongs to", "Uniforms", listOf("group", "department")),
        ImportField("cost", false, "What it costs you, numbers only", "160", listOf("purchase cost", "buy price", "unit cost")),
        ImportField("stock", false, "How many you have now (products only)", "40", listOf("quantity", "qty", "in stock", "on hand")),
        ImportField("reorder_at", false, "Reorder when stock falls to this", "10", listOf("minimum", "min stock", "reorder level", "reorder point")),
        ImportField("sku", false, "Your code for it", "UNI-08", listOf("code", "item code", "barcode")),
    )),
    SUPPLIERS("suppliers", "Suppliers", listOf(
        ImportField("company", true, "Supplier name", "Lusaka Textiles", listOf("name", "supplier", "vendor")),
        ImportField("contact", false, "Person you deal with", "Mr Phiri", listOf("contact person", "rep", "representative")),
        ImportField("phone", false, "Phone or WhatsApp number", "+260961112233", listOf("phone number", "mobile", "whatsapp", "tel")),
        ImportField("email", false, "Email address", "orders@example.com", listOf("e-mail", "mail")),
        ImportField("payment_terms", false, "How you pay them", "30 days", listOf("terms", "payment")),
    )),
    DEALS("deals", "Deals", listOf(
        ImportField("title", true, "What the deal is", "Term 1 uniforms", listOf("deal", "name", "opportunity")),
        ImportField("customer", true, "Who it's with (matched to your customers, or added)", "Chilufya Banda", listOf("client", "contact", "with", "person")),
        ImportField("value", false, "Expected value, numbers only", "12500", listOf("amount", "deal value", "price", "worth")),
        ImportField("stage", false, "discovery, qualified, proposal, negotiation, won or lost", "proposal", listOf("status", "pipeline stage")),
    )),
    PROJECTS("projects", "Projects", listOf(
        ImportField("title", true, "Project name", "Kabwe Motors fleet service", listOf("project", "name")),
        ImportField("due_date", false, "Due date as YYYY-MM-DD", "2026-12-15", listOf("due", "deadline", "end date")),
    ));

    companion object { fun of(key: String): ImportKind? = entries.firstOrNull { it.key == key || it.label.equals(key, true) } }
}

/** One parsed file: rows per kind, with problems that stop a row (never silently dropped). */
data class Parsed(val rows: Map<ImportKind, List<Map<String, String>>>, val problems: List<String>) {
    val total: Int get() = rows.values.sumOf { it.size }
}

/** What the server would do with each row (nothing is written yet). */
data class RowPlan(val kind: ImportKind, val index: Int, val action: String, val reason: String?)
data class ImportPlan(val rows: List<RowPlan>) {
    fun count(kind: ImportKind, action: String) = rows.count { it.kind == kind && it.action == action }
    val errors: List<RowPlan> get() = rows.filter { it.action == "error" }
    val willWrite: Int get() = rows.count { it.action != "error" }
}
data class ImportDone(val id: String, val created: Int, val updated: Int, val errors: List<String>)
data class PastImport(val id: String, val source: String?, val createdAt: String?, val undone: Boolean, val summary: String)

/** The server side of imports (/api/import): preview, commit, undo, history. */
interface Importer {
    suspend fun preview(p: Parsed, source: String?): Result<ImportPlan>
    suspend fun commit(p: Parsed, source: String?): Result<ImportDone>
    /** Removes what an import created and restores what it filled; returns a one-line summary. */
    suspend fun undo(id: String): Result<String>
    suspend fun history(): List<PastImport>
}

object ImportFormat {
    fun sampleJson(kind: ImportKind): String = buildString {
        append("{\n  \"").append(kind.key).append("\": [\n")
        repeat(2) { i ->
            append("    {")
            append(kind.fields.joinToString(", ") { f -> "\"${f.name}\": " + jsonValue(if (i == 0) f.example else second(f)) })
            append("}").append(if (i == 0) ",\n" else "\n")
        }
        append("  ]\n}\n")
    }

    fun sampleCsv(kind: ImportKind): String = buildString {
        appendLine(kind.fields.joinToString(",") { it.name })
        appendLine(kind.fields.joinToString(",") { csvCell(it.example) })
        appendLine(kind.fields.joinToString(",") { csvCell(second(it)) })
    }

    /** One file with every kind: what to ask for when moving a whole business in. */
    fun sampleAll(): String = buildString {
        append("{\n")
        ImportKind.entries.forEachIndexed { k, kind ->
            append("  \"").append(kind.key).append("\": [\n    {")
            append(kind.fields.joinToString(", ") { f -> "\"${f.name}\": " + jsonValue(f.example) })
            append("}\n  ]").append(if (k < ImportKind.entries.lastIndex) ",\n" else "\n")
        }
        append("}\n")
    }

    /** A prompt for any AI: turn the owner's notes into exactly this file. */
    fun aiPrompt(kind: ImportKind?): String = buildString {
        appendLine("I'm importing my business records into my Zuri app. Convert the information I give you into JSON exactly like this.")
        appendLine()
        val kinds = kind?.let { listOf(it) } ?: ImportKind.entries
        kinds.forEach { k ->
            appendLine("\"${k.key}\": a list of ${k.label.lowercase()}. Fields:")
            k.fields.forEach { f -> appendLine("- ${f.name}${if (f.required) " (required)" else ""}: ${f.description}. Example: ${f.example}") }
            appendLine()
        }
        appendLine("Rules:")
        appendLine("- Output only the JSON, starting with { and nothing before or after it.")
        appendLine("- Use the exact field names above. Leave a field out if you don't know it; never make up numbers, phone numbers or emails.")
        appendLine("- Prices and amounts are plain numbers without currency symbols or commas (12500, not K12,500).")
        appendLine("- Phone numbers include the country code (+260 for Zambia).")
        appendLine("- Dates are YYYY-MM-DD.")
        appendLine()
        appendLine("Here is my information:")
        appendLine("[paste your notes, a spreadsheet, a WhatsApp list or a description here]")
    }

    /** Parses JSON (a list, or an object of lists) or CSV. [hint] is the kind for a bare list or CSV. */
    fun parse(text: String, hint: ImportKind?): Parsed {
        val t = text.trim().removePrefix("﻿").let { stripFence(it) }
        if (t.isEmpty()) return Parsed(emptyMap(), listOf("The file is empty"))
        val raw: Map<ImportKind?, List<Map<String, String>>> = when (t.first()) {
            '[' -> mapOf(hint to (MiniJson.parse(t) as? List<*>).orEmpty().mapNotNull { obj(it) })
            '{' -> {
                val root = MiniJson.parse(t) as? Map<*, *> ?: return Parsed(emptyMap(), listOf("That isn't valid JSON"))
                val sections = root.entries.mapNotNull { (k, v) -> val kind = ImportKind.of(k.toString().lowercase()); if (v is List<*>) kind to v.mapNotNull { obj(it) } else null }
                if (sections.isEmpty()) mapOf(hint to listOfNotNull(obj(root))) else sections.toMap()
            }
            else -> mapOf(hint to csv(t))
        }
        val problems = mutableListOf<String>()
        val out = mutableMapOf<ImportKind, List<Map<String, String>>>()
        raw.forEach { (kind, rows) ->
            if (kind == null) { problems += "Choose what you're importing first (customers, products…)"; return@forEach }
            val good = mutableListOf<Map<String, String>>()
            rows.forEachIndexed { i, row ->
                val norm = normalise(kind, row)
                val missing = kind.fields.filter { it.required && norm[it.name].isNullOrBlank() }
                if (missing.isEmpty()) good += norm else problems += "${kind.label} row ${i + 1}: missing ${missing.joinToString { it.name }}"
            }
            if (good.isNotEmpty()) out[kind] = good
        }
        return Parsed(out, problems)
    }

    /** Maps headers like "Phone Number" or "selling_price" onto the kind's field names. */
    internal fun normalise(kind: ImportKind, row: Map<String, String>): Map<String, String> {
        fun key(s: String) = s.lowercase().replace(Regex("[^a-z0-9]"), "")
        val lookup = kind.fields.flatMap { f -> (listOf(f.name) + f.aliases).map { key(it) to f.name } }.toMap()
        return row.entries.mapNotNull { (k, v) -> lookup[key(k)]?.let { it to v.trim() } }.filter { it.second.isNotEmpty() }.toMap()
    }

    /** "K12,500.00" → 12500.0. */
    fun number(s: String?): Double? = s?.replace(Regex("[^0-9.\\-]"), "")?.takeIf { it.isNotEmpty() }?.toDoubleOrNull()

    private fun obj(v: Any?): Map<String, String>? = (v as? Map<*, *>)?.entries?.associate { (k, x) -> k.toString() to (x?.let { if (it is Double && it % 1.0 == 0.0) it.toLong().toString() else it.toString() } ?: "") }

    private fun stripFence(s: String): String = if (s.startsWith("```")) s.substringAfter('\n').substringBeforeLast("```").trim() else s

    internal fun csv(text: String): List<Map<String, String>> {
        val lines = csvRows(text).filter { r -> r.any { it.isNotBlank() } }
        if (lines.size < 2) return emptyList()
        val header = lines.first()
        return lines.drop(1).map { r -> header.indices.associate { header[it] to r.getOrElse(it) { "" } } }
    }

    /** RFC 4180-ish: quotes, escaped quotes, commas and newlines inside quotes. */
    private fun csvRows(text: String): List<List<String>> {
        val rows = mutableListOf<List<String>>(); var row = mutableListOf<String>(); val cell = StringBuilder(); var quoted = false; var i = 0
        while (i < text.length) {
            val c = text[i]
            when {
                quoted && c == '"' && text.getOrNull(i + 1) == '"' -> { cell.append('"'); i++ }
                c == '"' -> quoted = !quoted
                !quoted && c == ',' -> { row += cell.toString(); cell.clear() }
                !quoted && (c == '\n' || c == '\r') -> { if (c == '\r' && text.getOrNull(i + 1) == '\n') i++; row += cell.toString(); cell.clear(); rows += row; row = mutableListOf() }
                else -> cell.append(c)
            }
            i++
        }
        if (cell.isNotEmpty() || row.isNotEmpty()) { row += cell.toString(); rows += row }
        return rows
    }

    private fun jsonValue(s: String) = if (s.matches(Regex("-?\\d+(\\.\\d+)?")) && !s.startsWith("+")) s else "\"" + s.replace("\"", "\\\"") + "\""
    private fun csvCell(s: String) = if (s.contains(',') || s.contains('"')) "\"" + s.replace("\"", "\"\"") + "\"" else s
    private fun second(f: ImportField) = when (f.name) {
        "name" -> if (f.example.contains("uniform")) "Full service" else "Kabwe Motors"
        "company" -> "Kabwe Motors Ltd"; "title" -> "Shop signage"; "customer" -> "Kabwe Motors"; "phone" -> "+260977000111"
        "email" -> "accounts@example.com"; "type" -> "service"; "stock", "reorder_at" -> ""; "price", "value" -> "1500"; "cost" -> "900"
        else -> f.example
    }
}

/** A tiny JSON reader (the domain stays free of libraries): objects, arrays, strings, numbers, booleans, null. */
internal object MiniJson {
    fun parse(s: String): Any? { val p = P(s); val v = p.value(); return v }
    private class P(val s: String) {
        var i = 0
        fun ws() { while (i < s.length && s[i].isWhitespace()) i++ }
        fun value(): Any? {
            ws()
            if (i >= s.length) return null
            return when (s[i]) {
                '{' -> obj(); '[' -> arr(); '"' -> str()
                't' -> { i += 4; true }; 'f' -> { i += 5; false }; 'n' -> { i += 4; null }
                else -> num()
            }
        }
        fun obj(): Map<String, Any?> {
            val m = LinkedHashMap<String, Any?>(); i++
            while (true) { ws(); if (i >= s.length || s[i] == '}') { i++; return m }; if (s[i] == ',') { i++; continue }
                val k = str(); ws(); if (i < s.length && s[i] == ':') i++; m[k] = value() }
        }
        fun arr(): List<Any?> {
            val l = mutableListOf<Any?>(); i++
            while (true) { ws(); if (i >= s.length || s[i] == ']') { i++; return l }; if (s[i] == ',') { i++; continue }; l += value() }
        }
        fun str(): String {
            val b = StringBuilder(); i++
            while (i < s.length && s[i] != '"') {
                if (s[i] == '\\' && i + 1 < s.length) { i++; when (s[i]) { 'n' -> b.append('\n'); 't' -> b.append('\t'); 'u' -> { b.append(s.substring(i + 1, minOf(i + 5, s.length)).toIntOrNull(16)?.toChar() ?: '?'); i += 4 }; else -> b.append(s[i]) } }
                else b.append(s[i])
                i++
            }
            i++; return b.toString()
        }
        fun num(): Any? {
            val st = i; while (i < s.length && (s[i].isDigit() || s[i] in "+-.eE")) i++
            if (i == st) { i++; return null } // not a value: always move on, so bad input can't loop
            return s.substring(st, i).toDoubleOrNull()
        }
    }
}
