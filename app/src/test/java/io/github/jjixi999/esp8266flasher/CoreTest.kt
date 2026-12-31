package io.github.jjixi999.esp8266flasher

import io.github.jjixi999.esp8266flasher.core.*
import io.github.jjixi999.esp8266flasher.core.EspLoader.Companion.le32
import io.github.jjixi999.esp8266flasher.core.EspLoader.Companion.md5
import io.github.jjixi999.esp8266flasher.core.EspLoader.Companion.u32
import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Software model of the ROM loader and stub. It is a test double, not hardware. */
class FakeEsp(private val magic: Long = 0xFFF0C101L) : Link {
    val flash = ByteArray(1 shl 20) { 0x11 }
    private val out = ArrayDeque<Byte>()
    private val inBuf = ByteArrayOutputStream()
    private var writeAt = 0
    private var reading: IntArray? = null

    override fun setDtr(value: Boolean) {}
    override fun setRts(value: Boolean) {}
    override fun setBaud(baud: Int) {}
    override fun read(buffer: ByteArray, timeoutMs: Int): Int {
        var n = 0
        while (n < buffer.size && out.isNotEmpty()) buffer[n++] = out.removeFirst()
        if (n == 0) Thread.sleep(1)
        return n
    }

    private fun frame(p: ByteArray) {
        out.add(0xC0.toByte())
        for (b in p) when (b) {
            0xC0.toByte() -> { out.add(0xDB.toByte()); out.add(0xDC.toByte()) }
            0xDB.toByte() -> { out.add(0xDB.toByte()); out.add(0xDD.toByte()) }
            else -> out.add(b)
        }
        out.add(0xC0.toByte())
    }

    override fun write(data: ByteArray) {
        var esc = false
        for (x in data) {
            val b = x.toInt() and 0xFF
            if (b == 0xC0) { if (inBuf.size() > 0) { handle(inBuf.toByteArray()); inBuf.reset() } }
            else if (esc) { inBuf.write(if (b == 0xDC) 0xC0 else 0xDB); esc = false }
            else if (b == 0xDB) esc = true
            else inBuf.write(b)
        }
    }

    private fun reply(op: Int, value: Long = 0, body: ByteArray = ByteArray(0)) =
        frame(byteArrayOf(1, op.toByte(), (body.size + 2).toByte(), 0) + le32(value) + body + byteArrayOf(0, 0))

    private fun handle(p: ByteArray) {
        reading?.let { r ->
            if (p.size == 4) {
                if (u32(p, 0).toInt() >= r[1]) { frame(hexBytes(md5(flash.copyOfRange(r[0], r[0] + r[1])))); reading = null }
                else sendChunk(u32(p, 0).toInt())
                return
            }
        }
        val op = p[1].toInt() and 0xFF
        val d = p.copyOfRange(8, p.size)
        when (op) {
            0x0A -> reply(op, if (u32(d, 0) == 0x40001000L) magic else 0)
            0x06 -> { reply(op); frame("OHAI".toByteArray()) }
            0x02 -> { writeAt = u32(d, 12).toInt(); reply(op) }
            0x03 -> {
                val body = d.copyOfRange(16, d.size)
                assertEquals(EspLoader.checksum(body).toLong(), u32(p, 4))
                body.copyInto(flash, writeAt); writeAt += body.size; reply(op)
            }
            0x13 -> { val a = u32(d, 0).toInt(); reply(op, body = hexBytes(md5(flash.copyOfRange(a, a + u32(d, 4).toInt())))) }
            0xD0 -> { flash.fill(0xFF.toByte()); reply(op) }
            0xD2 -> { reading = intArrayOf(u32(d, 0).toInt(), u32(d, 4).toInt()); reply(op); sendChunk(0) }
            else -> reply(op)
        }
    }

    private fun sendChunk(done: Int) {
        val r = reading!!
        frame(flash.copyOfRange(r[0] + done, r[0] + minOf(r[1], done + 0x1000)))
    }

    private fun hexBytes(s: String) = ByteArray(s.length / 2) { s.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
}

class CoreTest {
    private val stub = Stub(0x4010E000, 0x4010E000, ByteArray(9000) { it.toByte() }, 0x3FFFABA4, ByteArray(100))
    private fun image(n: Int) = ByteArray(n) { (it * 7).toByte() }
    private fun zip(vararg files: Pair<String, ByteArray>): ByteArray {
        val o = ByteArrayOutputStream()
        ZipOutputStream(o).use { z -> files.forEach { z.putNextEntry(ZipEntry(it.first)); z.write(it.second); z.closeEntry() } }
        return o.toByteArray()
    }
    private fun loader(f: FakeEsp) = EspLoader(f, sleep = {}).apply { connect(); runStub(stub) }

    @Test fun writeVerifyEraseAndRead() {
        val fake = FakeEsp(); val l = loader(fake); val img = image(40_000)
        var last = 0
        l.writeFlash(0x1000, img) { last = it }
        assertEquals(img.size, last)
        assertArrayEquals(img, fake.flash.copyOfRange(0x1000, 0x1000 + img.size))
        assertEquals(md5(img), l.flashMd5(0x1000, img.size))
        assertArrayEquals(fake.flash.copyOfRange(0, 10_000), l.readFlash(0, 10_000) {})
        l.eraseFlash()
        assertTrue(fake.flash.all { it == 0xFF.toByte() })
    }

    @Test(expected = FlashException::class) fun rejectsOtherChips() { EspLoader(FakeEsp(0x00F01D83), sleep = {}).connect() }

    @Test(expected = CancelledException::class) fun cancels() {
        var stop = false
        val l = EspLoader(FakeEsp(), cancelled = { stop }, sleep = {})
        l.connect(); l.runStub(stub); stop = true
        l.writeFlash(0, image(100)) {}
    }

    @Test fun readsManifest() {
        val m = """{"version":"2.1","builds":[{"chipFamily":"ESP8266","parts":[{"path":"a.bin","offset":0},{"path":"b.bin","offset":65536}]}]}"""
        val p = FirmwareReader.read("x.zip", zip("fw/manifest.json" to m.toByteArray(), "fw/a.bin" to image(10), "fw/b.bin" to image(10)))
        assertEquals(listOf(0L, 65536L), p.parts.map { it.offset })
        assertEquals("2.1", p.version)
        assertNull(FirmwareReader.validate(p.parts, 1L shl 20))
    }

    @Test fun zipWithoutManifestNeedsSelection() {
        val p = FirmwareReader.read("x.zip", zip("a.bin" to image(5), "sub/b.bin" to image(5)))
        assertTrue(p.manual); assertTrue(p.selected.isEmpty())
    }

    @Test fun rejectsBadInput() {
        for (bytes in listOf(byteArrayOf(1, 2, 3), zip("../evil.bin" to image(3)), zip("readme.txt" to image(3)))) {
            assertThrows(IllegalArgumentException::class.java) { FirmwareReader.read("x.zip", bytes) }
        }
        assertThrows(IllegalArgumentException::class.java) { FirmwareReader.read("x.hex", image(3)) }
        assertNotNull(FirmwareReader.validate(listOf(Part("a", image(8192), 0), Part("b", image(10), 0x1000)), 1L shl 20))
        assertNotNull(FirmwareReader.validate(listOf(Part("a", image(10), 5)), 1L shl 20))
    }

    @Test fun telemetry() {
        assertEquals(mapOf("rssi" to -61.0), Telemetry.values("@T rssi=-61 bad=x nan=NaN"))
        assertTrue(Telemetry.values("rssi=-61").isEmpty())
        assertEquals("node", Telemetry.config("@CFG name=node")["name"])
        assertNull(Telemetry.setCommand("name", "a b"))
    }
}
