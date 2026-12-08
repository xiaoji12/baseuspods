package com.xiaoji.baseuspods.protocol

import com.xiaoji.baseuspods.core.BaseusEarphones
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BaseusProtocolTest {
    @Test
    fun crc16MatchesBaseusV2KnownVectors() {
        val queryAll = BaseusPackets.queryAllStatus()
        // 78 9C 00 0A 02 01 01 FF 29 93
        assertEquals("789C000A020101FF2993", BaseusPacketFramer.toHexUpper(queryAll))

        val spatialMusic = BaseusPackets.setSpatialAudio(1)
        // 78 9C 00 0B 02 03 02 43 01 04 28
        assertEquals("789C000B02030243010428", BaseusPacketFramer.toHexUpper(spatialMusic))
    }

    @Test
    fun eqPresetEncodesFullBiquadPayloadForBc1Lite() {
        val classic = BaseusPackets.setEqPreset(0)
        // Header(7) + cmd(1: 0x31) + id(1: 0x00) + 8 bands * 8 bytes (64) + CRC(2) = 75 bytes
        assertEquals(75, classic.size)
        assertEquals(0x03.toByte(), classic[5])
        assertEquals(66.toByte(), classic[6]) // 1 + 1 + 64 payload bytes
        assertEquals(0x31.toByte(), classic[7])
        assertEquals(0x00.toByte(), classic[8])

        // First band of Baseus Classic: freq=160 (0x00A0 -> A000), gain=+6 -> 180 (0x00B4 -> B400), Q=0.7 -> 7 (0700), filter=4 (0400)
        val firstBandHex = BaseusPacketFramer.toHexUpper(classic, 9, 17)
        assertEquals("A000B40007000400", firstBandHex)

        // Original preset (id=10, 7 bands, all gains 0 dB -> 120 = 0x78 -> 7800)
        val original = BaseusPackets.setEqPreset(10)
        // Header(7) + cmd(1) + id(1) + 7*8(56) + CRC(2) = 67 bytes
        assertEquals(67, original.size)
        assertEquals(0x0A.toByte(), original[8])
        assertEquals("3C00780007000400", BaseusPacketFramer.toHexUpper(original, 9, 17))
    }

    @Test
    fun spatialGestureAndBatteryParsersWork() {
        val cinema = BaseusPackets.setSpatialAudio(2)
        assertEquals(0x43.toByte(), cinema[7])
        assertEquals(0x02.toByte(), cinema[8])

        val setSingleLeft = BaseusPackets.setGesture(0x03, 0x01, null)
        assertEquals(0x22.toByte(), setSingleLeft[7])
        assertEquals(0x03.toByte(), setSingleLeft[8])
        assertEquals(0x01.toByte(), setSingleLeft[9])
        assertEquals(0xFF.toByte(), setSingleLeft[10])

        val parsedGesture = BaseusPackets.parseGesture("AA21000103")!!
        assertEquals(0x00, parsedGesture.gestureType)
        assertEquals(0x01, parsedGesture.leftAction)
        assertEquals(0x03, parsedGesture.rightAction)

        // Multi-TLV stream framing test
        val tlv = byteArrayOf(0x05, 0x02, 0x5A, 0x00, 0x64, 0x01)
        val totalLen = 6 + tlv.size + 2
        val body = byteArrayOf(0x78, 0x9C.toByte(), 0x00, totalLen.toByte(), 0x02, 0x02) + tlv
        val crc = BaseusCrc16.compute(body)
        val full = body + byteArrayOf(((crc ushr 8) and 0xFF).toByte(), (crc and 0xFF).toByte())

        val framer = BaseusPacketFramer()
        assertTrue(framer.append(full.copyOfRange(0, 5), 5).isEmpty())
        val msgs = framer.append(full.copyOfRange(5, full.size), full.size - 5)
        assertEquals(listOf("AA025A006401"), msgs)

        val buds = BaseusPackets.parseBudsBattery(msgs[0])!!
        assertEquals(90, buds.leftLevel)
        assertFalse(buds.leftCharging)
        assertEquals(100, buds.rightLevel)
        assertFalse(buds.rightCharging)

        assertTrue(BaseusEarphones.isBaseusName("Baseus Bass BC1 Lite"))
        assertFalse(BaseusEarphones.isBaseusName("AirPods Pro"))
    }
}
