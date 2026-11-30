package com.solene.app.testutil

data class ParsedCsv(
    val headers: List<String>,
    val rows: List<Map<String, String>>,
)

fun parseCsv(csv: String): ParsedCsv {
    val records = mutableListOf<List<String>>()
    val row = mutableListOf<String>()
    val field = StringBuilder()
    var inQuotes = false
    var i = 0
    while (i < csv.length) {
        val ch = csv[i]
        if (inQuotes) {
            if (ch == '"') {
                if (i + 1 < csv.length && csv[i + 1] == '"') {
                    field.append('"')
                    i++
                } else {
                    inQuotes = false
                }
            } else {
                field.append(ch)
            }
        } else {
            when (ch) {
                '"' -> inQuotes = true
                ',' -> {
                    row += field.toString()
                    field.clear()
                }
                '\r' -> Unit
                '\n' -> {
                    row += field.toString()
                    field.clear()
                    if (row.size > 1 || row[0].isNotEmpty()) records += row.toList()
                    row.clear()
                }
                else -> field.append(ch)
            }
        }
        i++
    }
    require(!inQuotes) { "Unterminated quoted CSV field" }
    if (field.isNotEmpty() || row.isNotEmpty()) {
        row += field.toString()
        records += row.toList()
    }
    require(records.isNotEmpty()) { "CSV has no header row" }
    val headers = records.first()
    val rows = records.drop(1).map { values ->
        require(values.size == headers.size) {
            "Expected ${headers.size} columns, got ${values.size}: $values"
        }
        headers.zip(values).toMap()
    }
    return ParsedCsv(headers, rows)
}
