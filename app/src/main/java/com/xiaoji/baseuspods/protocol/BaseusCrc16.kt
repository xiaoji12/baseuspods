package com.xiaoji.baseuspods.protocol

/** Standard CRC-16/MODBUS (poly 0xA001, init 0xFFFF) used by Baseus V2 SPP frames. */
object BaseusCrc16 {
    fun compute(data: ByteArray, offset: Int = 0, length: Int = data.size - offset): Int {
        var crc = 0xFFFF
        val end = offset + length
        for (i in offset until end) {
            crc = crc xor (data[i].toInt() and 0xFF)
            repeat(8) {
                crc = if ((crc and 1) != 0) (crc ushr 1) xor 0xA001 else (crc ushr 1)
            }
        }
        return crc and 0xFFFF
    }
}
