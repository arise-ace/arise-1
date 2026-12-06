package com.arise.rcn1.rc

import com.arise.rcn1.duml.DumlBuilder
import com.arise.rcn1.duml.DumlFrame

/**
 * DUML commands understood by the RC-N1 (RC231 / WM161b-RC-N1) over its
 * "DJI USB VCOM For Protocol" interface.
 *
 * Source of truth: community reverse engineering (MITM of DJI Flight Simulator), as used by
 * IvanYaky/DJI_RC-N1_SIMULATOR_FLY_DCL, pverhaert/DJI_RCN1_for_drone_simulators,
 * usatenko/DjiMini2RCasJoystick and hjstn/miniDjiController. DJI does not document this.
 *
 *  - 06/24 payload 01  "enable simulator mode" – without it the RC reports sticks very slowly.
 *  - 06/01             "get channel values"  – 38-byte reply, 5 x u16 (364..1024..1684).
 *  - 06/27             RC state with button bits – 58-byte reply. Bit positions are only
 *                      partially known, which is why the app has a button-learning tool.
 */
object RcN1Protocol {
    const val CMD_SET_RC = 0x06
    const val CMD_GET_CHANNELS = 0x01
    const val CMD_SIMULATOR = 0x24
    const val CMD_GET_STATE = 0x27

    const val ADDR_RC = 0x06
    /** Sender addresses tried while probing: 0x0a = PC (what DJI's simulator uses), 0x02 = mobile app. */
    val SENDER_CANDIDATES = intArrayOf(0x0a, 0x02)

    const val RAW_MIN = 364
    const val RAW_CENTER = 1024
    const val RAW_MAX = 1684

    /** Packet offsets of the 5 analog channels in the 06/01 reply (see projects above). */
    const val OFF_RIGHT_H = 13
    const val OFF_RIGHT_V = 16
    const val OFF_LEFT_V = 19
    const val OFF_LEFT_H = 22
    const val OFF_DIAL = 25

    private var seq = 0x34eb

    private fun next(): Int { seq = (seq + 1) and 0xFFFF; return seq }

    fun enableSimulator(sender: Int, on: Boolean = true): ByteArray =
        DumlBuilder.build(sender, ADDR_RC, next(), 0x40, CMD_SET_RC, CMD_SIMULATOR, byteArrayOf(if (on) 1 else 0))

    fun getChannels(sender: Int): ByteArray =
        DumlBuilder.build(sender, ADDR_RC, next(), 0x40, CMD_SET_RC, CMD_GET_CHANNELS)

    fun getState(sender: Int): ByteArray =
        DumlBuilder.build(sender, ADDR_RC, next(), 0x40, CMD_SET_RC, CMD_GET_STATE)

    fun isChannelReply(f: DumlFrame) =
        f.cmdSet == CMD_SET_RC && f.cmdId == CMD_GET_CHANNELS && f.length >= OFF_DIAL + 2 + 2

    fun isStateReply(f: DumlFrame) = f.cmdSet == CMD_SET_RC && f.cmdId == CMD_GET_STATE && f.payloadSize > 0

    /** Raw channel values in DJI units, index order = [AxisId.ordinal]. */
    fun parseChannels(f: DumlFrame): IntArray = intArrayOf(
        f.u16(OFF_LEFT_H), f.u16(OFF_LEFT_V), f.u16(OFF_RIGHT_H), f.u16(OFF_RIGHT_V), f.u16(OFF_DIAL),
    )
}
