package com.xiaoji.baseuspods.protocol

import java.util.Locale

/**
 * Framing / unframing for Baseus V2 (`78 9C`) SPP/RFCOMM protocol used by Baseus Bass BC1 Lite.
 */
class BaseusPacketFramer {
    private var pending = ByteArray(0)

    fun append(bytes: ByteArray, length: Int): List<String> {
        if (length <= 0) return emptyList()
        pending += bytes.copyOf(length)
        val out = mutableListOf<String>()
        var offset = 0
        while (offset < pending.size) {
            if (pending[offset] != HEADER_0) {
                offset++
                continue
            }
            if (pending.size - offset < MIN_FRAME_SIZE) break
            if (pending[offset + 1] != HEADER_1) {
                offset++
                continue
            }
            val totalLen = ((pending[offset + 2].toInt() and 0xFF) shl 8) or
                (pending[offset + 3].toInt() and 0xFF)
            if (totalLen < MIN_FRAME_SIZE || totalLen > MAX_FRAME_SIZE) {
                offset += 2
                continue
            }
            if (pending.size - offset < totalLen) break

            val frame = pending.copyOfRange(offset, offset + totalLen)
            val expectedCrc = ((frame[totalLen - 2].toInt() and 0xFF) shl 8) or
                (frame[totalLen - 1].toInt() and 0xFF)
            if (expectedCrc != BaseusCrc16.compute(frame, 0, totalLen - 2)) {
                offset += 2
                continue
            }
            extractMessages(frame, out)
            offset += totalLen
        }
        pending = if (offset >= pending.size) ByteArray(0) else pending.copyOfRange(offset, pending.size)
        return out
    }

    private fun extractMessages(frame: ByteArray, out: MutableList<String>) {
        val payloadEnd = frame.size - 2
        if (payloadEnd <= 5) return
        val firstCode = frame[5].toInt() and 0xFF
        if (firstCode == 0x1B || firstCode == 0x4D) {
            out += "AA" + toHexUpper(frame, 5, payloadEnd)
            return
        }
        var pos = 5
        while (pos + 1 < payloadEnd) {
            val itemLen = frame[pos + 1].toInt() and 0xFF
            val start = pos + 2
            val end = start + itemLen
            if (itemLen <= 0 || end > payloadEnd) break
            out += "AA" + toHexUpper(frame, start, end)
            pos += itemLen + 1
        }
    }

    companion object {
        private const val HEADER_0: Byte = 0x78
        private const val HEADER_1: Byte = 0x9C.toByte()
        private const val MIN_FRAME_SIZE = 6
        private const val MAX_FRAME_SIZE = 4096
        private const val HEX = "0123456789ABCDEF"

        private val QUERY_CMDS = setOf("01", "02", "19", "21", "30", "42", "96")
        private val SET_CMDS = setOf("10", "22", "31", "43", "97")

        fun commandType(cmdCode: String): Int = when (cmdCode.uppercase(Locale.ROOT)) {
            in QUERY_CMDS -> 0x01
            in SET_CMDS -> 0x03
            else -> 0x00
        }

        fun encode(cmdHex: String): ByteArray {
            val clean = cmdHex.trim().uppercase(Locale.ROOT)
            if (clean.startsWith("789C")) return hexToBytes(clean)
            require(clean.startsWith("BA") && clean.length >= 4 && clean.length % 2 == 0) {
                "Invalid Baseus command: $cmdHex"
            }
            val cmdCode = clean.substring(2, 4)
            val type = commandType(cmdCode)
            val bodyHex = if (type != 0 && cmdCode == "01") "FF" else clean.substring(2)
            val body = hexToBytes(bodyHex)

            val withoutCrc = if (type == 0) {
                val totalLen = body.size + 7
                ByteArray(5 + body.size).apply {
                    this[0] = HEADER_0
                    this[1] = HEADER_1
                    this[2] = ((totalLen ushr 8) and 0xFF).toByte()
                    this[3] = (totalLen and 0xFF).toByte()
                    this[4] = 0x02
                    body.copyInto(this, 5)
                }
            } else {
                val totalLen = body.size + 9
                ByteArray(7 + body.size).apply {
                    this[0] = HEADER_0
                    this[1] = HEADER_1
                    this[2] = ((totalLen ushr 8) and 0xFF).toByte()
                    this[3] = (totalLen and 0xFF).toByte()
                    this[4] = 0x02
                    this[5] = type.toByte()
                    this[6] = (body.size and 0xFF).toByte()
                    body.copyInto(this, 7)
                }
            }

            val crc = BaseusCrc16.compute(withoutCrc)
            return ByteArray(withoutCrc.size + 2).apply {
                withoutCrc.copyInto(this)
                this[withoutCrc.size] = ((crc ushr 8) and 0xFF).toByte()
                this[withoutCrc.size + 1] = (crc and 0xFF).toByte()
            }
        }

        fun hexToBytes(hex: String): ByteArray {
            val len = hex.length / 2
            return ByteArray(len) { i -> hex.substring(i * 2, i * 2 + 2).toInt(16).toByte() }
        }

        fun toHexUpper(bytes: ByteArray, start: Int = 0, end: Int = bytes.size): String {
            val sb = StringBuilder((end - start) * 2)
            for (i in start until end) {
                val v = bytes[i].toInt() and 0xFF
                sb.append(HEX[v ushr 4]).append(HEX[v and 0x0F])
            }
            return sb.toString()
        }
    }
}
