package io.github.jjixi999.esp8266flasher.core

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipInputStream

/** Minimal strict JSON reader for firmware manifests. */
object Json {
    fun parse(text: String): Any? {
        var i = 0
        var depth = 0
        fun fail(): Nothing = throw IllegalArgumentException("Invalid JSON at position $i")
        fun ws() { while (i < text.length && text[i].isWhitespace()) i++ }
        fun peek(): Char { ws(); if (i >= text.length) fail(); return text[i] }
        fun expect(c: Char) { if (peek() != c) fail(); i++ }
        fun string(): String {
            expect('"')
            val sb = StringBuilder()
            while (true) {
                if (i >= text.length) fail()
                val c = text[i++]
                if (c == '"') return sb.toString()
                if (c != '\\') { sb.append(c); continue }
                if (i >= text.length) fail()
                when (val e = text[i++]) {
                    'n' -> sb.append('\n'); 't' -> sb.append('\t'); 'r' -> sb.append('\r')
                    'b' -> sb.append('\b'); 'f' -> sb.append('\u000C')
                    'u' -> { if (i + 4 > text.length) fail(); sb.append(text.substring(i, i + 4).toInt(16).toChar()); i += 4 }
                    else -> sb.append(e)
                }
            }
        }
        fun value(): Any? {
            if (++depth > 32) fail()
            val result: Any? = when (peek()) {
                '{' -> {
                    i++
                    val map = LinkedHashMap<String, Any?>()
                    if (peek() == '}') i++ else while (true) {
                        val k = string(); expect(':'); map[k] = value()
                        if (peek() == ',') { i++; continue }
                        expect('}'); break
                    }
                    map
                }
                '[' -> {
                    i++
                    val list = ArrayList<Any?>()
                    if (peek() == ']') i++ else while (true) {
                        list.add(value())
                        if (peek() == ',') { i++; continue }
                        expect(']'); break
                    }
                    list
                }
                '"' -> string()
                else -> {
                    val start = i
                    while (i < text.length && text[i] !in ",]} \n\r\t") i++
                    when (val t = text.substring(start, i)) {
                        "true" -> true
                        "false" -> false
                        "null" -> null
                        else -> t.toLongOrNull() ?: t.toDoubleOrNull() ?: fail()
                    }
                }
            }
            depth--
            return result
        }
        val v = value()
        ws()
        if (i != text.length) fail()
        return v
    }
}

data class Part(val name: String, val data: ByteArray, val offset: Long, val selected: Boolean = true)

data class FirmwarePackage(
    val name: String,
    val parts: List<Part>,
    val version: String? = null,
    val source: String = "Single binary",
    val warnings: List<String> = emptyList(),
    /** True when offsets were not declared by a manifest and need the user's review. */
    val manual: Boolean = false,
) {
    val selected get() = parts.filter { it.selected }
    val totalBytes get() = selected.sumOf { it.data.size.toLong() }
}

object FirmwareReader {
    const val MAX_FILE = 16 * 1024 * 1024
    private const val MAX_TOTAL = 48 * 1024 * 1024
    private const val MAX_ENTRIES = 256

    fun read(name: String, bytes: ByteArray): FirmwarePackage = when {
        name.endsWith(".zip", true) -> readZip(name, bytes)
        name.endsWith(".bin", true) -> {
            require(bytes.isNotEmpty()) { "The file is empty" }
            require(bytes.size <= MAX_FILE) { "Binary is larger than 16 MB" }
            FirmwarePackage(name, listOf(Part(name, bytes, 0)), warnings = imageWarnings(name, bytes, 0), manual = true)
        }
        else -> throw IllegalArgumentException("Unsupported file type: choose a .bin or .zip file")
    }

    fun imageWarnings(name: String, data: ByteArray, offset: Long): List<String> {
        if (offset != 0L) return emptyList()
        if (data.size < 8 || data[0] != 0xE9.toByte()) return listOf("$name has no ESP boot image header")
        val entry = EspLoader.u32(data, 4)
        return if (entry shr 20 != 0x401L) listOf("$name may be built for a different chip (entry 0x${entry.toString(16)})") else emptyList()
    }

    private fun safeName(raw: String): String? {
        val n = raw.replace('\\', '/').removePrefix("./")
        return if (n.startsWith("/") || n.split('/').any { it == ".." } || n.contains(':')) null else n
    }

    private fun extract(bytes: ByteArray): Map<String, ByteArray> {
        val files = LinkedHashMap<String, ByteArray>()
        var total = 0L
        var entries = 0
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            while (true) {
                val e = zip.nextEntry ?: break
                require(++entries <= MAX_ENTRIES) { "Archive has too many entries" }
                if (e.isDirectory) continue
                val n = safeName(e.name) ?: throw IllegalArgumentException("Unsafe path in archive: ${e.name}")
                val out = ByteArrayOutputStream()
                val buf = ByteArray(8192)
                while (true) {
                    val r = zip.read(buf)
                    if (r < 0) break
                    out.write(buf, 0, r)
                    total += r
                    require(out.size() <= MAX_FILE && total <= MAX_TOTAL) { "Archive contents are too large" }
                }
                files[n] = out.toByteArray()
            }
        }
        require(entries > 0) { "Not a valid ZIP archive, or it is empty" }
        return files
    }

    private fun offsetOf(v: Any?): Long {
        val n = when (v) {
            is Number -> v.toLong()
            is String -> if (v.startsWith("0x", true)) v.substring(2).toLongOrNull(16) else v.toLongOrNull()
            else -> null
        }
        require(n != null && n >= 0 && n < MAX_FILE) { "Manifest has an invalid offset: $v" }
        return n
    }

    private fun readZip(name: String, bytes: ByteArray): FirmwarePackage {
        val files = extract(bytes)
        val bins = files.filterKeys { it.endsWith(".bin", true) }
        require(bins.isNotEmpty()) { "Unsupported package: no .bin files inside" }
        for ((path, content) in files) {
            if (!path.endsWith(".json", true)) continue
            val root = try { Json.parse(String(content).removePrefix("\uFEFF")) as? Map<*, *> } catch (e: IllegalArgumentException) { null } ?: continue
            val dir = if (path.contains('/')) path.substringBeforeLast('/') + "/" else ""
            val declared = ArrayList<Pair<String, Long>>()
            var source = ""
            val builds = root["builds"] as? List<*>
            val flashFiles = root["flash_files"] as? Map<*, *>
            if (builds != null) {
                val build = builds.filterIsInstance<Map<*, *>>().firstOrNull { it["chipFamily"] == "ESP8266" }
                    ?: throw IllegalArgumentException("Manifest has no ESP8266 build")
                (build["parts"] as? List<*>).orEmpty().filterIsInstance<Map<*, *>>().forEach {
                    declared.add((it["path"] as? String ?: "") to offsetOf(it["offset"]))
                }
                source = "ESP Web Tools manifest"
            } else if (flashFiles != null) {
                val chip = (root["extra_esptool_args"] as? Map<*, *>)?.get("chip")
                require(chip == null || chip == "esp8266") { "Package targets $chip, not ESP8266" }
                flashFiles.forEach { (off, file) -> declared.add(file.toString() to offsetOf(off.toString())) }
                source = "flasher_args.json"
            } else continue
            require(declared.isNotEmpty()) { "Manifest lists no firmware files" }
            val parts = declared.map { (file, off) ->
                val full = dir + (safeName(file) ?: throw IllegalArgumentException("Unsafe path in manifest: $file"))
                Part(full, bins[full] ?: throw IllegalArgumentException("Manifest refers to a missing file: $file"), off)
            }.sortedBy { it.offset }
            return FirmwarePackage(
                name, parts, root["version"]?.toString(), source,
                parts.flatMap { imageWarnings(it.name, it.data, it.offset) },
            )
        }
        val single = bins.size == 1
        val parts = bins.map { (n, d) -> Part(n, d, 0, selected = single) }
        val warnings = if (single) parts.flatMap { imageWarnings(it.name, it.data, 0) }
        else listOf("No manifest found: select the files to flash and set each offset")
        return FirmwarePackage(name, parts, null, "ZIP without manifest", warnings, manual = true)
    }

    /** Returns a reason the selection cannot be flashed, or null when it is valid. */
    fun validate(parts: List<Part>, flashSize: Long): String? {
        if (parts.isEmpty()) return "Select at least one firmware file"
        val sorted = parts.sortedBy { it.offset }
        sorted.firstOrNull { it.offset % 0x1000 != 0L }?.let { return "${it.name}: offset must be a multiple of 0x1000" }
        sorted.firstOrNull { it.offset + it.data.size > flashSize }?.let { return "${it.name} does not fit in ${flashSize / 1024} KB flash" }
        for (i in 1 until sorted.size) {
            val prev = sorted[i - 1]
            val end = (prev.offset + prev.data.size + 0xFFF) / 0x1000 * 0x1000
            if (sorted[i].offset < end) return "${prev.name} and ${sorted[i].name} overlap"
        }
        return null
    }
}
