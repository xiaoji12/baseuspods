package moe.chenxy.baseuspods.pods

import java.util.Locale

/**
 * Framing / unframing for Baseus V2 (78 9C) SPP/RFCOMM protocol used by
 * Baseus Bass BC1 Lite (and other Baseus Q0-series classic-BT earbuds).
 *
 * Extracted from `com.base.module_common.util.HeadPhoneDataResolveManager`.
 */
class BaseusPacketFramer {
    private var pending = ByteArray(0)

    /**
     * Appends raw RFCOMM bytes and returns decoded logical `AAxx...` hex strings.
     */
    fun append(bytes: ByteArray, length: Int): List<String> {
        if (length <= 0) return emptyList()
        pending += bytes.copyOf(length)
        val decoded = mutableListOf<String>()
        var offset = 0
        while (offset < pending.size) {
            // Find 78 9C sync header.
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
            val actualCrc = BaseusCrc16.compute(frame, 0, totalLen - 2)
            if (expectedCrc != actualCrc) {
                offset += 2
                continue
            }

            extractMessages(frame, decoded)
            offset += totalLen
        }
        pending = if (offset >= pending.size) ByteArray(0) else pending.copyOfRange(offset, pending.size)
        return decoded
    }

    private fun extractMessages(frame: ByteArray, out: MutableList<String>) {
        val payloadEnd = frame.size - 2
        if (payloadEnd <= 5) return
        val firstCode = frame[5].toInt() and 0xFF
        if (firstCode == 0x1B || firstCode == 0x4D) {
            out += "AA" + frame.toHexUpper(5, payloadEnd)
            return
        }
        var pos = 5
        while (pos + 1 < payloadEnd) {
            val itemLen = frame[pos + 1].toInt() and 0xFF
            val start = pos + 2
            val end = start + itemLen
            if (itemLen <= 0 || end > payloadEnd) break
            out += "AA" + frame.toHexUpper(start, end)
            pos += itemLen + 1
        }
    }

    companion object {
        private const val HEADER_0: Byte = 0x78
        private const val HEADER_1: Byte = 0x9C.toByte()
        private const val MIN_FRAME_SIZE = 6
        private const val MAX_FRAME_SIZE = 4096

        private val TYPE_01_CMDS = setOf(
            "01", "02", "12", "19", "1C",
            "21", "23", "25", "27", "2A", "2C", "2F",
            "30", "33", "35", "36", "38", "3A", "3B", "3E", "3F",
            "40", "42", "44", "46", "48", "49", "4B", "4E",
            "51", "53", "55", "57", "59", "5A", "5B", "5D",
            "6A", "6C",
            "70", "71", "74", "78", "7A", "7C", "7E",
            "8A", "8B", "8C", "8E",
            "91", "93", "96", "9A",
            "A1", "A3",
        )

        private val TYPE_03_CMDS = setOf(
            "10", "1A",
            "22", "24", "26", "2B", "2D", "2E",
            "31", "34", "37", "39", "3C", "3D",
            "43", "45", "47", "4A", "4C", "4F",
            "50", "52", "54", "56", "58", "5C", "5E", "5F",
            "60", "63", "6B", "6D",
            "72", "75", "79", "7B", "7D", "7F",
            "80", "8D", "8F",
            "92", "94", "97", "9B",
            "A2", "A4",
            "FE",
        )

        fun commandType(cmdCode: String): Int = when (cmdCode.uppercase(Locale.ROOT)) {
            in TYPE_01_CMDS -> 0x01
            in TYPE_03_CMDS -> 0x03
            else -> 0x00
        }

        /**
         * Encodes a Baseus logical command hex string (e.g. `"BA01"`, `"BA2401"`)
         * into a framed `78 9C ... <CRC16>` byte array.
         * If [cmdHex] already starts with `"789C"`, returns its raw bytes directly.
         */
        fun encode(cmdHex: String): ByteArray {
            val clean = cmdHex.trim().uppercase(Locale.ROOT)
            if (clean.startsWith("789C")) {
                return hexToBytes(clean)
            }
            require(clean.startsWith("BA") && clean.length >= 4 && clean.length % 2 == 0) {
                "Invalid Baseus command: $cmdHex"
            }
            val cmdCode = clean.substring(2, 4)
            val type = commandType(cmdCode)
            val bodyHex = if (type != 0 && cmdCode == "01") "FF" else clean.substring(2)
            val bodyBytes = hexToBytes(bodyHex)

            val frameWithoutCrc = if (type == 0) {
                val totalLen = bodyBytes.size + 7
                ByteArray(5 + bodyBytes.size).apply {
                    this[0] = HEADER_0
                    this[1] = HEADER_1
                    this[2] = ((totalLen ushr 8) and 0xFF).toByte()
                    this[3] = (totalLen and 0xFF).toByte()
                    this[4] = 0x02
                    bodyBytes.copyInto(this, destinationOffset = 5)
                }
            } else {
                val totalLen = bodyBytes.size + 9
                ByteArray(7 + bodyBytes.size).apply {
                    this[0] = HEADER_0
                    this[1] = HEADER_1
                    this[2] = ((totalLen ushr 8) and 0xFF).toByte()
                    this[3] = (totalLen and 0xFF).toByte()
                    this[4] = 0x02
                    this[5] = type.toByte()
                    this[6] = (bodyBytes.size and 0xFF).toByte()
                    bodyBytes.copyInto(this, destinationOffset = 7)
                }
            }

            val crc = BaseusCrc16.compute(frameWithoutCrc)
            return ByteArray(frameWithoutCrc.size + 2).apply {
                frameWithoutCrc.copyInto(this)
                this[frameWithoutCrc.size] = ((crc ushr 8) and 0xFF).toByte()
                this[frameWithoutCrc.size + 1] = (crc and 0xFF).toByte()
            }
        }

        fun hexToBytes(hex: String): ByteArray {
            val len = hex.length / 2
            val out = ByteArray(len)
            for (i in 0 until len) {
                out[i] = hex.substring(i * 2, i * 2 + 2).toInt(16).toByte()
            }
            return out
        }

        private fun ByteArray.toHexUpper(start: Int = 0, end: Int = size): String {
            val sb = StringBuilder((end - start) * 2)
            for (i in start until end) {
                val v = this[i].toInt() and 0xFF
                sb.append(HEX_CHARS[v ushr 4])
                sb.append(HEX_CHARS[v and 0x0F])
            }
            return sb.toString()
        }

        private const val HEX_CHARS = "0123456789ABCDEF"
    }
}
