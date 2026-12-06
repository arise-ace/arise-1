package com.arise.rcn1

import com.arise.rcn1.duml.DumlBuilder
import com.arise.rcn1.duml.DumlFrame
import com.arise.rcn1.duml.DumlParser
import com.arise.rcn1.rc.RcN1Protocol
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class DumlTest {
    private fun hex(s: String) = s.replace(" ", "").chunked(2).map { it.toInt(16).toByte() }.toByteArray()

    @Test fun buildsKnownStickQuery() {
        // Captured from DJI Flight Simulator talking to an RC-N1 (pverhaert/DJI_RCN1_for_drone_simulators)
        assertArrayEquals(hex("55 0d 04 33 0a 06 eb 34 40 06 01 74 24"),
            DumlBuilder.build(0x0a, 0x06, 0x34eb, 0x40, 0x06, 0x01))
    }

    @Test fun buildsOtherKnownPings() {
        // hjstn/miniDjiController "known working pings"
        assertArrayEquals(hex("55 0d 04 33 0a 0e 03 00 40 06 01 f4 4a"), DumlBuilder.build(0x0a, 0x0e, 3, 0x40, 0x06, 0x01))
        assertArrayEquals(hex("55 0d 04 33 0a 0e 02 00 40 06 27 84 05"), DumlBuilder.build(0x0a, 0x0e, 2, 0x40, 0x06, 0x27))
    }

    private fun fakeChannelReply(lh: Int, lv: Int, rh: Int, rv: Int, dial: Int): ByteArray {
        val p = ByteArray(25)
        fun put(packetOff: Int, v: Int) { p[packetOff - 11] = (v and 0xFF).toByte(); p[packetOff - 10] = (v shr 8).toByte() }
        put(RcN1Protocol.OFF_RIGHT_H, rh); put(RcN1Protocol.OFF_RIGHT_V, rv)
        put(RcN1Protocol.OFF_LEFT_V, lv); put(RcN1Protocol.OFF_LEFT_H, lh); put(RcN1Protocol.OFF_DIAL, dial)
        return DumlBuilder.build(0x06, 0x0a, 1, 0x80, 0x06, 0x01, p)
    }

    @Test fun parsesSplitStreamWithGarbage() {
        val frames = ArrayList<DumlFrame>()
        val parser = DumlParser { frames += it }
        val pkt = fakeChannelReply(1684, 364, 1024, 1300, 700)
        assertEquals(38, pkt.size) // same length the community scripts check for
        val stream = byteArrayOf(0x01, 0x55, 0x22, 0x33) + pkt + byteArrayOf(0x55, 0x0d) + pkt
        for (b in stream.toList().chunked(5)) parser.feed(b.toByteArray())
        assertEquals(2, frames.size)
        val ch = RcN1Protocol.parseChannels(frames[0])
        assertArrayEquals(intArrayOf(1684, 364, 1024, 1300, 700), ch)
        assert(RcN1Protocol.isChannelReply(frames[1]))
    }

    @Test fun rejectsCorruptedFrame() {
        val frames = ArrayList<DumlFrame>()
        val parser = DumlParser { frames += it }
        val pkt = fakeChannelReply(1024, 1024, 1024, 1024, 1024)
        pkt[20] = (pkt[20] + 1).toByte()
        parser.feed(pkt)
        assertEquals(0, frames.size)
        assertEquals(1, parser.crcErrors)
    }
}
