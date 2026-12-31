package io.github.jjixi999.esp8266flasher.core

import java.io.ByteArrayOutputStream
import java.security.MessageDigest

/** Byte transport to the board. Implemented by the USB layer and by the test fake. */
interface Link {
    fun write(data: ByteArray)
    /** Returns the number of bytes read, 0 if nothing arrived within the timeout. */
    fun read(buffer: ByteArray, timeoutMs: Int): Int
    fun setDtr(value: Boolean)
    fun setRts(value: Boolean)
    fun setBaud(baud: Int)
    fun purge() {}
}

class FlashException(message: String) : Exception(message)
class CancelledException : Exception("Operation cancelled")

/** RAM flasher stub in the esptool JSON layout. */
class Stub(val entry: Long, val textStart: Long, val text: ByteArray, val dataStart: Long, val data: ByteArray) {
    companion object {
        fun parse(json: String, decode: (String) -> ByteArray): Stub {
            val m = Json.parse(json) as? Map<*, *> ?: throw FlashException("Invalid stub file")
            fun num(k: String) = (m[k] as? Number)?.toLong() ?: throw FlashException("Stub is missing $k")
            fun bytes(k: String) = decode(m[k] as? String ?: throw FlashException("Stub is missing $k"))
            return Stub(num("entry"), num("text_start"), bytes("text"), num("data_start"), bytes("data"))
        }
    }
}

/**
 * ESP8266 serial bootloader protocol (SLIP framed), following Espressif's published
 * serial protocol. Blocking: call from a background thread.
 */
class EspLoader(
    private val link: Link,
    private val log: (String) -> Unit = {},
    private val cancelled: () -> Boolean = { false },
    private val sleep: (Long) -> Unit = { Thread.sleep(it) },
) {
    var stubRunning = false
        private set

    private val rx = ByteArray(4096)
    private var rxLen = 0
    private var rxPos = 0

    private fun checkCancel() { if (cancelled()) throw CancelledException() }

    // ---- SLIP ----
    private fun nextByte(deadline: Long): Int {
        while (rxPos >= rxLen) {
            val left = deadline - System.currentTimeMillis()
            if (left <= 0) return -1
            rxLen = link.read(rx, left.coerceAtMost(100).toInt())
            rxPos = 0
        }
        return rx[rxPos++].toInt() and 0xFF
    }

    private fun readFrame(timeoutMs: Int): ByteArray? {
        val deadline = System.currentTimeMillis() + timeoutMs
        val out = ByteArrayOutputStream()
        var started = false
        var escaped = false
        while (true) {
            val b = nextByte(deadline)
            if (b < 0) return null
            if (!started) { if (b == 0xC0) started = true; continue }
            when {
                escaped -> { out.write(if (b == 0xDC) 0xC0 else if (b == 0xDD) 0xDB else b); escaped = false }
                b == 0xDB -> escaped = true
                b == 0xC0 -> if (out.size() > 0) return out.toByteArray()
                else -> out.write(b)
            }
            if (out.size() > 0x10000) throw FlashException("Oversized frame from device")
        }
    }

    private fun sendFrame(payload: ByteArray) {
        val out = ByteArrayOutputStream(payload.size + 16)
        out.write(0xC0)
        for (x in payload) when (x.toInt() and 0xFF) {
            0xC0 -> { out.write(0xDB); out.write(0xDC) }
            0xDB -> { out.write(0xDB); out.write(0xDD) }
            else -> out.write(x.toInt())
        }
        out.write(0xC0)
        link.write(out.toByteArray())
    }

    // ---- commands ----
    private class Reply(val value: Long, val body: ByteArray)

    private fun command(op: Int, data: ByteArray, checksum: Int = 0, timeoutMs: Int = 3000, respLen: Int = 0): Reply {
        val packet = byteArrayOf(0, op.toByte()) + le16(data.size) + le32(checksum.toLong()) + data
        sendFrame(packet)
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            val f = readFrame((deadline - System.currentTimeMillis()).toInt().coerceAtLeast(1)) ?: break
            if (f.size < 8 || f[0].toInt() != 1 || (f[1].toInt() and 0xFF) != op) continue
            val body = f.copyOfRange(8, f.size)
            if (body.size < respLen + 2) throw FlashException("Short reply to command 0x${op.toString(16)}")
            if (body[respLen].toInt() != 0) {
                throw FlashException("Device rejected command 0x${op.toString(16)} (error ${body[respLen + 1].toInt() and 0xFF})")
            }
            return Reply(u32(f, 4), body.copyOfRange(0, respLen))
        }
        throw FlashException("No reply from device (command 0x${op.toString(16)})")
    }

    fun readReg(addr: Long): Long = command(0x0A, le32(addr)).value

    private fun writeReg(addr: Long, value: Long) {
        command(0x09, le32(addr) + le32(value) + le32(0xFFFFFFFFL) + le32(0))
    }

    /** Puts the board into the ROM bootloader, syncs, and confirms the chip is an ESP8266. */
    fun connect(autoReset: Boolean = true, attempts: Int = 7) {
        stubRunning = false
        link.setBaud(115200)
        var synced = false
        for (attempt in 1..attempts) {
            checkCancel()
            if (autoReset) {
                link.setDtr(false); link.setRts(true); sleep(100)
                link.setDtr(true); link.setRts(false); sleep(if (attempt % 2 == 0) 450L else 50L)
                link.setDtr(false)
            }
            link.purge(); rxLen = 0; rxPos = 0
            for (i in 0 until 5) {
                try {
                    command(0x08, byteArrayOf(0x07, 0x07, 0x12, 0x20) + ByteArray(32) { 0x55 }, timeoutMs = 200)
                    synced = true
                    break
                } catch (e: FlashException) { checkCancel() }
            }
            if (synced) break
        }
        if (!synced) throw FlashException("Could not enter the bootloader. Hold FLASH, tap RST, release FLASH, then retry.")
        while (readFrame(100) != null) { /* drain extra sync replies */ }
        val magic = readReg(0x40001000L)
        if (magic != 0xFFF0C101L) {
            throw FlashException("Connected chip is not an ESP8266 (magic 0x${magic.toString(16)})")
        }
        log("ESP8266 bootloader responded")
    }

    fun readMac(): String {
        val m0 = readReg(0x3FF00050L); val m1 = readReg(0x3FF00054L); val m3 = readReg(0x3FF0005CL)
        val oui = when {
            m3 != 0L -> intArrayOf((m3 shr 16).toInt(), (m3 shr 8).toInt(), m3.toInt())
            (m1 shr 16) and 0xFF == 0L -> intArrayOf(0x18, 0xFE, 0x34)
            else -> intArrayOf(0xAC, 0xD0, 0x74)
        }
        val mac = oui + intArrayOf((m1 shr 8).toInt(), m1.toInt(), (m0 shr 24).toInt())
        return mac.joinToString(":") { "%02X".format(it and 0xFF) }
    }

    /** Flash size in bytes from the SPI flash JEDEC ID, or null if it cannot be determined. */
    fun flashSize(): Int? {
        val base = 0x60000200L
        val oldUsr = readReg(base + 0x1C); val oldUsr2 = readReg(base + 0x24)
        writeReg(base + 0x1C, (1L shl 31) or (1L shl 28))
        writeReg(base + 0x20, 23L shl 8)
        writeReg(base + 0x24, (7L shl 28) or 0x9F)
        writeReg(base + 0x40, 0)
        writeReg(base, 1L shl 18)
        var done = false
        for (i in 0 until 10) if (readReg(base) and (1L shl 18) == 0L) { done = true; break }
        val id = if (done) readReg(base + 0x40) else 0L
        writeReg(base + 0x1C, oldUsr); writeReg(base + 0x24, oldUsr2)
        val exponent = ((id shr 16) and 0xFF).toInt()
        return if (exponent in 0x12..0x18) 1 shl exponent else null
    }

    fun runStub(stub: Stub) {
        fun upload(addr: Long, bytes: ByteArray) {
            val block = 0x1800
            val count = (bytes.size + block - 1) / block
            command(0x05, le32(bytes.size.toLong()) + le32(count.toLong()) + le32(block.toLong()) + le32(addr))
            for (seq in 0 until count) {
                val part = bytes.copyOfRange(seq * block, minOf(bytes.size, (seq + 1) * block))
                command(0x07, le32(part.size.toLong()) + le32(seq.toLong()) + le32(0) + le32(0) + part, checksum(part))
            }
        }
        upload(stub.textStart, stub.text)
        upload(stub.dataStart, stub.data)
        val end = le32(0) + le32(stub.entry)
        sendFrame(byteArrayOf(0, 0x06) + le16(end.size) + le32(0) + end)
        // The greeting can arrive with or without a MEM_END reply in front of it.
        do {
            val frame = readFrame(3000) ?: throw FlashException("Flasher stub did not start")
        } while (String(frame) != "OHAI")
        stubRunning = true
        log("Flasher stub running")
    }

    private fun needStub() { if (!stubRunning) throw FlashException("This operation needs the flasher stub") }

    fun changeBaud(baud: Int) {
        needStub()
        if (baud == 115200) return
        command(0x0F, le32(baud.toLong()) + le32(115200))
        link.setBaud(baud)
        sleep(50)
        link.purge(); rxLen = 0; rxPos = 0
        log("Baud rate set to $baud")
    }

    fun setFlashParams(size: Int) {
        command(0x0B, le32(0) + le32(size.toLong()) + le32(0x10000) + le32(0x1000) + le32(0x100) + le32(0xFFFF))
    }

    fun eraseFlash() {
        needStub()
        checkCancel()
        command(0xD0, ByteArray(0), timeoutMs = 120_000)
    }

    fun writeFlash(offset: Long, image: ByteArray, progress: (Int) -> Unit) {
        needStub()
        val block = 0x4000
        val data = if (image.size % 4 == 0) image else image + ByteArray(4 - image.size % 4) { 0xFF.toByte() }
        val count = (data.size + block - 1) / block
        command(0x02, le32(data.size.toLong()) + le32(count.toLong()) + le32(block.toLong()) + le32(offset), timeoutMs = 10_000)
        for (seq in 0 until count) {
            checkCancel()
            val part = data.copyOfRange(seq * block, minOf(data.size, (seq + 1) * block))
            command(0x03, le32(part.size.toLong()) + le32(seq.toLong()) + le32(0) + le32(0) + part, checksum(part), 10_000)
            progress(minOf(image.size, (seq + 1) * block))
        }
        // The stub acknowledges a block before writing it; a register read waits for the last write.
        readReg(0x40001000L)
    }

    fun flashMd5(offset: Long, size: Int): String {
        needStub()
        val r = command(0x13, le32(offset) + le32(size.toLong()) + le32(0) + le32(0), timeoutMs = 30_000, respLen = 16)
        return r.body.hex()
    }

    fun readFlash(offset: Long, size: Int, progress: (Int) -> Unit): ByteArray {
        needStub()
        command(0xD2, le32(offset) + le32(size.toLong()) + le32(0x1000) + le32(1))
        val out = ByteArrayOutputStream(size)
        while (out.size() < size) {
            checkCancel()
            val frame = readFrame(5000) ?: throw FlashException("Timed out while reading flash")
            out.write(frame)
            if (out.size() < size && frame.size < 0x1000) throw FlashException("Corrupt data while reading flash")
            sendFrame(le32(out.size().toLong()))
            progress(out.size())
        }
        val digest = readFrame(10_000) ?: throw FlashException("Missing checksum after flash read")
        val bytes = out.toByteArray()
        if (bytes.size != size || digest.hex() != md5(bytes)) throw FlashException("Backup checksum mismatch")
        return bytes
    }

    /** Resets into the installed firmware. */
    fun hardReset() {
        link.setDtr(false); link.setRts(true); sleep(100); link.setRts(false)
        link.setBaud(115200)
        stubRunning = false
    }

    companion object {
        fun le16(v: Int) = byteArrayOf(v.toByte(), (v shr 8).toByte())
        fun le32(v: Long) = byteArrayOf(v.toByte(), (v shr 8).toByte(), (v shr 16).toByte(), (v shr 24).toByte())
        fun u32(b: ByteArray, at: Int): Long =
            (0..3).fold(0L) { acc, i -> acc or ((b[at + i].toLong() and 0xFF) shl (8 * i)) }
        fun checksum(b: ByteArray): Int = b.fold(0xEF) { acc, x -> acc xor (x.toInt() and 0xFF) }
        fun md5(b: ByteArray) = MessageDigest.getInstance("MD5").digest(b).hex()
        fun sha256(b: ByteArray) = MessageDigest.getInstance("SHA-256").digest(b).hex()
        fun ByteArray.hex() = joinToString("") { "%02x".format(it.toInt() and 0xFF) }
    }
}
