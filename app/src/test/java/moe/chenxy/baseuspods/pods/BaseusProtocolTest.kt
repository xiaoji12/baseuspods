package moe.chenxy.baseuspods.pods

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BaseusProtocolTest {
    @Test
    fun encodeQueryAllStatusMatchesBaseusV2Frame() {
        val frame = BaseusPackets.queryAllStatus()
        // 78 9C 00 0A 02 01 01 FF <CRC16:2>
        assertEquals(10, frame.size)
        assertEquals(0x78.toByte(), frame[0])
        assertEquals(0x9C.toByte(), frame[1])
        assertEquals(0x00.toByte(), frame[2])
        assertEquals(0x0A.toByte(), frame[3])
        assertEquals(0x02.toByte(), frame[4])
        assertEquals(0x01.toByte(), frame[5])
        assertEquals(0x01.toByte(), frame[6])
        assertEquals(0xFF.toByte(), frame[7])
        val expectedCrc = BaseusCrc16.compute(frame, 0, 8)
        val actualCrc = ((frame[8].toInt() and 0xFF) shl 8) or (frame[9].toInt() and 0xFF)
        assertEquals(expectedCrc, actualCrc)
    }

    @Test
    fun encodeSetGameModeUsesType03() {
        val frame = BaseusPackets.setGameMode(true)
        // 78 9C 00 0B 02 03 02 24 01 <CRC16:2>
        assertEquals(11, frame.size)
        assertEquals(0x03.toByte(), frame[5])
        assertEquals(0x02.toByte(), frame[6])
        assertEquals(0x24.toByte(), frame[7])
        assertEquals(0x01.toByte(), frame[8])
    }

    @Test
    fun encodeSpatialAudioAndGestureFrames() {
        val cinema = BaseusPackets.setSpatialAudio(2)
        // 78 9C 00 0B 02 03 02 43 02 <CRC16:2>
        assertEquals(11, cinema.size)
        assertEquals(0x03.toByte(), cinema[5])
        assertEquals(0x43.toByte(), cinema[7])
        assertEquals(0x02.toByte(), cinema[8])

        val queryDouble = BaseusPackets.queryGesture(0x00)
        // 78 9C 00 0B 02 01 02 21 00 <CRC16:2>
        assertEquals(0x01.toByte(), queryDouble[5])
        assertEquals(0x21.toByte(), queryDouble[7])
        assertEquals(0x00.toByte(), queryDouble[8])

        val setSingleLeft = BaseusPackets.setGesture(0x03, 0x01, 0xFF)
        assertEquals(0x03.toByte(), setSingleLeft[5])
        assertEquals(0x22.toByte(), setSingleLeft[7])
        assertEquals(0x03.toByte(), setSingleLeft[8])
        assertEquals(0x01.toByte(), setSingleLeft[9])
        assertEquals(0xFF.toByte(), setSingleLeft[10])

        val parsed = BaseusPackets.parseGesture("AA21000103")!!
        assertEquals(0x00, parsed.gestureType)
        assertEquals(0x01, parsed.leftAction)
        assertEquals(0x03, parsed.rightAction)
    }

    @Test
    fun framerUnpacksMultiTlvResponseAcrossChunks() {
        // Build a synthetic 78 9C response containing AA02 (5A006401 -> L=90%, R=100%) and AA27 (50 -> Case=80%)
        val tlv1 = byteArrayOf(0x05, 0x02, 0x5A, 0x00, 0x64, 0x01)
        val tlv2 = byteArrayOf(0x02, 0x27, 0x50)
        val totalLen = 6 + tlv1.size + tlv2.size + 2
        val body = byteArrayOf(
            0x78, 0x9C.toByte(),
            ((totalLen ushr 8) and 0xFF).toByte(), (totalLen and 0xFF).toByte(),
            0x02, 0x02,
        ) + tlv1 + tlv2
        val crc = BaseusCrc16.compute(body)
        val full = body + byteArrayOf(((crc ushr 8) and 0xFF).toByte(), (crc and 0xFF).toByte())

        val framer = BaseusPacketFramer()
        val first = framer.append(full.copyOfRange(0, 7), 7)
        assertTrue(first.isEmpty())
        val rest = full.copyOfRange(7, full.size)
        val second = framer.append(rest, rest.size)
        assertEquals(listOf("AA025A006401", "AA2750"), second)

        val buds = BaseusPackets.parseBudsBattery(second[0])!!
        assertEquals(90, buds.leftLevel)
        assertFalse(buds.leftCharging)
        assertEquals(100, buds.rightLevel)
        assertFalse(buds.rightCharging)

        val (caseLvl, caseChg) = BaseusPackets.parseCaseBattery(second[1])!!
        assertEquals(80, caseLvl)
        assertFalse(caseChg)
    }
}
