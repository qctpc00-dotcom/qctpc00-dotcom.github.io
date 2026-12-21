package com.thaicalendar.calendar

internal fun readCsvResource(path: String): List<Map<String, String>> {
    val stream = requireNotNull(ThaiLunarTest::class.java.getResourceAsStream(path)) {
        "Missing test resource: $path"
    }
    val lines = stream.bufferedReader(Charsets.UTF_8).use { reader ->
        reader.readLines().filter { it.isNotBlank() }
    }
    require(lines.isNotEmpty()) { "Empty CSV resource: $path" }
    val headers = parseCsvLine(lines.first().removePrefix("\uFEFF"))
    return lines.drop(1).mapIndexed { index, line ->
        val values = parseCsvLine(line)
        require(values.size == headers.size) {
            "CSV column mismatch in $path at data row ${index + 1}: expected ${headers.size}, got ${values.size}"
        }
        headers.indices.associate { idx ->
            headers[idx] to values[idx]
        }
    }
}

private fun parseCsvLine(line: String): List<String> {
    val result = mutableListOf<String>()
    val current = StringBuilder()
    var inQuotes = false
    var i = 0
    while (i < line.length) {
        val ch = line[i]
        when {
            ch == '"' && inQuotes && i + 1 < line.length && line[i + 1] == '"' -> {
                current.append('"')
                i++
            }
            ch == '"' -> inQuotes = !inQuotes
            ch == ',' && !inQuotes -> {
                result.add(current.toString())
                current.setLength(0)
            }
            else -> current.append(ch)
        }
        i++
    }
    result.add(current.toString())
    return result
}
