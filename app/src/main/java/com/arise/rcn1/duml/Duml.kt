package com.arise.rcn1.duml

/**
 * DJI DUML ("DJI Universal Markup Language") v1 framing, as reverse-engineered by the
 * community (dji-firmware-tools, pyduml, the RC-N1 joystick projects).
 *
 * Frame layout (little endian):
 *  0      0x55 sync
 *  1..2   length (10 bits) | version (6 bits, always 1 => 0x04 in byte 2)
 *  3      CRC8 of bytes 0..2 (seed 0x77)
 *  4      sender   (e.g. 0x0a = PC/app, 0x06 = remote controller)
 *  5      receiver
 *  6..7   sequence number
 *  8      command type (bit 7 = this is an ACK / response)
 *  9      command set   (0x06 = remote controller)
 *  10     command id
 *  11..   payload
 *  n-2..  CRC16 of bytes 0..n-3 (seed 0x3692)
 */
object DumlCrc {
    private val CRC8 = intArrayOf(
        0x00, 0x5E, 0xBC, 0xE2, 0x61, 0x3F, 0xDD, 0x83, 0xC2, 0x9C, 0x7E, 0x20, 0xA3, 0xFD, 0x1F, 0x41,
        0x9D, 0xC3, 0x21, 0x7F, 0xFC, 0xA2, 0x40, 0x1E, 0x5F, 0x01, 0xE3, 0xBD, 0x3E, 0x60, 0x82, 0xDC,
        0x23, 0x7D, 0x9F, 0xC1, 0x42, 0x1C, 0xFE, 0xA0, 0xE1, 0xBF, 0x5D, 0x03, 0x80, 0xDE, 0x3C, 0x62,
        0xBE, 0xE0, 0x02, 0x5C, 0xDF, 0x81, 0x63, 0x3D, 0x7C, 0x22, 0xC0, 0x9E, 0x1D, 0x43, 0xA1, 0xFF,
        0x46, 0x18, 0xFA, 0xA4, 0x27, 0x79, 0x9B, 0xC5, 0x84, 0xDA, 0x38, 0x66, 0xE5, 0xBB, 0x59, 0x07,
        0xDB, 0x85, 0x67, 0x39, 0xBA, 0xE4, 0x06, 0x58, 0x19, 0x47, 0xA5, 0xFB, 0x78, 0x26, 0xC4, 0x9A,
        0x65, 0x3B, 0xD9, 0x87, 0x04, 0x5A, 0xB8, 0xE6, 0xA7, 0xF9, 0x1B, 0x45, 0xC6, 0x98, 0x7A, 0x24,
        0xF8, 0xA6, 0x44, 0x1A, 0x99, 0xC7, 0x25, 0x7B, 0x3A, 0x64, 0x86, 0xD8, 0x5B, 0x05, 0xE7, 0xB9,
        0x8C, 0xD2, 0x30, 0x6E, 0xED, 0xB3, 0x51, 0x0F, 0x4E, 0x10, 0xF2, 0xAC, 0x2F, 0x71, 0x93, 0xCD,
        0x11, 0x4F, 0xAD, 0xF3, 0x70, 0x2E, 0xCC, 0x92, 0xD3, 0x8D, 0x6F, 0x31, 0xB2, 0xEC, 0x0E, 0x50,
        0xAF, 0xF1, 0x13, 0x4D, 0xCE, 0x90, 0x72, 0x2C, 0x6D, 0x33, 0xD1, 0x8F, 0x0C, 0x52, 0xB0, 0xEE,
        0x32, 0x6C, 0x8E, 0xD0, 0x53, 0x0D, 0xEF, 0xB1, 0xF0, 0xAE, 0x4C, 0x12, 0x91, 0xCF, 0x2D, 0x73,
        0xCA, 0x94, 0x76, 0x28, 0xAB, 0xF5, 0x17, 0x49, 0x08, 0x56, 0xB4, 0xEA, 0x69, 0x37, 0xD5, 0x8B,
        0x57, 0x09, 0xEB, 0xB5, 0x36, 0x68, 0x8A, 0xD4, 0x95, 0xCB, 0x29, 0x77, 0xF4, 0xAA, 0x48, 0x16,
        0xE9, 0xB7, 0x55, 0x0B, 0x88, 0xD6, 0x34, 0x6A, 0x2B, 0x75, 0x97, 0xC9, 0x4A, 0x14, 0xF6, 0xA8,
        0x74, 0x2A, 0xC8, 0x96, 0x15, 0x4B, 0xA9, 0xF7, 0xB6, 0xE8, 0x0A, 0x54, 0xD7, 0x89, 0x6B, 0x35,
    )

    // Reflected CRC-16 (poly 0x8408) table, seed 0x3692 for DUML v1.
    private val CRC16 = IntArray(256).also { t ->
        for (i in 0 until 256) {
            var c = i
            repeat(8) { c = if (c and 1 != 0) (c ushr 1) xor 0x8408 else c ushr 1 }
            t[i] = c
        }
    }

    fun crc8(data: ByteArray, off: Int, len: Int, seed: Int = 0x77): Int {
        var c = seed
        for (i in off until off + len) c = CRC8[(data[i].toInt() xor c) and 0xFF]
        return c
    }

    fun crc16(data: ByteArray, off: Int, len: Int, seed: Int = 0x3692): Int {
        var v = seed
        for (i in off until off + len) v = (v ushr 8) xor CRC16[(data[i].toInt() xor v) and 0xFF]
        return v and 0xFFFF
    }
}

class DumlFrame(val raw: ByteArray) {
    val length: Int get() = raw.size
    val sender: Int get() = raw[4].toInt() and 0xFF
    val receiver: Int get() = raw[5].toInt() and 0xFF
    val seq: Int get() = (raw[6].toInt() and 0xFF) or ((raw[7].toInt() and 0xFF) shl 8)
    val cmdType: Int get() = raw[8].toInt() and 0xFF
    val isAck: Boolean get() = cmdType and 0x80 != 0
    val cmdSet: Int get() = raw[9].toInt() and 0xFF
    val cmdId: Int get() = raw[10].toInt() and 0xFF
    val payloadSize: Int get() = raw.size - 13
    fun payload(i: Int): Int = raw[11 + i].toInt() and 0xFF
    fun payloadCopy(): ByteArray = raw.copyOfRange(11, raw.size - 2)
    fun u16(packetOffset: Int): Int =
        (raw[packetOffset].toInt() and 0xFF) or ((raw[packetOffset + 1].toInt() and 0xFF) shl 8)

    fun hex(): String = raw.joinToString(" ") { "%02x".format(it.toInt() and 0xFF) }
}

object DumlBuilder {
    fun build(
        sender: Int, receiver: Int, seq: Int,
        cmdType: Int, cmdSet: Int, cmdId: Int,
        payload: ByteArray = ByteArray(0),
    ): ByteArray {
        val len = 13 + payload.size
        require(len <= 0x3FF) { "DUML frame too large" }
        val p = ByteArray(len)
        p[0] = 0x55
        p[1] = (len and 0xFF).toByte()
        p[2] = ((len shr 8) or 0x04).toByte()
        p[3] = DumlCrc.crc8(p, 0, 3).toByte()
        p[4] = sender.toByte()
        p[5] = receiver.toByte()
        p[6] = (seq and 0xFF).toByte()
        p[7] = ((seq shr 8) and 0xFF).toByte()
        p[8] = cmdType.toByte()
        p[9] = cmdSet.toByte()
        p[10] = cmdId.toByte()
        payload.copyInto(p, 11)
        val crc = DumlCrc.crc16(p, 0, len - 2)
        p[len - 2] = (crc and 0xFF).toByte()
        p[len - 1] = ((crc shr 8) and 0xFF).toByte()
        return p
    }
}

/**
 * Streaming parser. Bytes may arrive in arbitrary chunks and may contain non-DUML data
 * (e.g. on the accessory link); frames are located by the 0x55 sync byte and only accepted
 * when both the header CRC8 and the frame CRC16 verify.
 */
class DumlParser(private val onFrame: (DumlFrame) -> Unit) {
    private val buf = ByteArray(8192)
    private var n = 0
    var crcErrors = 0L
        private set
    var discardedBytes = 0L
        private set

    fun feed(data: ByteArray, len: Int = data.size) {
        var off = 0
        while (off < len) {
            val take = minOf(len - off, buf.size - n)
            System.arraycopy(data, off, buf, n, take)
            n += take
            off += take
            drain()
            if (n == buf.size) { // pathological garbage: drop half
                discardedBytes += n / 2
                System.arraycopy(buf, n / 2, buf, 0, n - n / 2)
                n -= n / 2
            }
        }
    }

    fun reset() { n = 0 }

    private fun drain() {
        var start = 0
        while (true) {
            while (start < n && buf[start] != 0x55.toByte()) { start++; discardedBytes++ }
            if (n - start < 4) break
            val len = (buf[start + 1].toInt() and 0xFF) or ((buf[start + 2].toInt() and 0x03) shl 8)
            val hdrOk = len >= 13 && DumlCrc.crc8(buf, start, 3) == (buf[start + 3].toInt() and 0xFF)
            if (!hdrOk) { start++; discardedBytes++; continue }
            if (n - start < len) break
            val crc = DumlCrc.crc16(buf, start, len - 2)
            val got = (buf[start + len - 2].toInt() and 0xFF) or ((buf[start + len - 1].toInt() and 0xFF) shl 8)
            if (crc != got) { crcErrors++; start++; continue }
            onFrame(DumlFrame(buf.copyOfRange(start, start + len)))
            start += len
        }
        if (start > 0) {
            System.arraycopy(buf, start, buf, 0, n - start)
            n -= start
        }
    }
}
