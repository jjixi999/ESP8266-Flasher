package io.github.jjixi999.esp8266flasher.core

/**
 * Line protocol emitted by compatible firmware (see examples/TelemetryDemo):
 *   @T rssi=-61 heap=41200 uptime=12     measurements
 *   @CFG name=node1 interval=1000        current editable settings
 * Host to device: "get" and "set <key> <value>".
 */
object Telemetry {
    private val key = Regex("[A-Za-z0-9_.-]{1,32}")

    private fun pairs(body: String): Map<String, String> =
        body.trim().split(' ').mapNotNull {
            val i = it.indexOf('=')
            if (i <= 0 || !key.matches(it.substring(0, i))) null else it.substring(0, i) to it.substring(i + 1)
        }.toMap()

    fun values(line: String): Map<String, Double> =
        if (!line.startsWith("@T ")) emptyMap()
        else pairs(line.substring(3)).mapNotNull { (k, v) -> v.toDoubleOrNull()?.takeIf { it.isFinite() }?.let { k to it } }.toMap()

    fun config(line: String): Map<String, String> = if (line.startsWith("@CFG ")) pairs(line.substring(5)) else emptyMap()

    fun setCommand(k: String, v: String): String? =
        if (key.matches(k) && v.isNotEmpty() && v.length <= 64 && v.none { it.isWhitespace() || it.isISOControl() }) "set $k $v\n" else null
}
