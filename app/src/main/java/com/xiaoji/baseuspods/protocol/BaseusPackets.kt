package com.xiaoji.baseuspods.protocol

import java.util.Locale
import java.util.UUID

/**
 * Baseus Bass BC1 Lite V2 SPP command builders and response parsers.
 */
object BaseusPackets {
    val SPP_UUID: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")

    // --- Queries ---
    fun queryAllStatus(): ByteArray = BaseusPacketFramer.encode("BA01")
    fun queryBudsBattery(): ByteArray = BaseusPacketFramer.encode("BA02")
    fun queryEqPreset(): ByteArray = BaseusPacketFramer.encode("BA30")
    fun querySpatialAudio(): ByteArray = BaseusPacketFramer.encode("BA42")
    fun queryDualDevice(): ByteArray = BaseusPacketFramer.encode("BA96")

    /** Gesture types: 0x03 = single, 0x00 = double, 0x02 = triple, 0x01 = long press. */
    fun queryGesture(gestureType: Int): ByteArray =
        BaseusPacketFramer.encode(String.format(Locale.ROOT, "BA21%02X", gestureType and 0xFF))

    // --- Setters ---
    /** Spatial mode: 0 = Normal, 1 = Music, 2 = Cinema. */
    fun setSpatialAudio(mode: Int): ByteArray =
        BaseusPacketFramer.encode(String.format(Locale.ROOT, "BA43%02X", mode.coerceIn(0, 2)))

    /**
     * Sets one of the 12 official Baseus EQ presets with its full biquad filter curve
     * (`BA31<id><bands>`), matching Baseus Bass BC1 Lite's V2 protocol requirement.
     */
    fun setEqPreset(presetId: Int): ByteArray {
        val preset = BaseusEqPresets.byId(presetId) ?: BaseusEqPresets.ALL.first()
        val idHex = String.format(Locale.ROOT, "%02X", preset.id and 0xFF)
        return BaseusPacketFramer.encode("BA31$idHex${preset.encodeBandsHex()}")
    }

    fun setDualDevice(enabled: Boolean): ByteArray =
        BaseusPacketFramer.encode(if (enabled) "BA9701" else "BA9700")

    /** Sets left/right gesture action (`null` = `FF`, unchanged). */
    fun setGesture(gestureType: Int, leftAction: Int?, rightAction: Int?): ByteArray {
        val t = String.format(Locale.ROOT, "%02X", gestureType and 0xFF)
        val l = leftAction?.let { String.format(Locale.ROOT, "%02X", it and 0xFF) } ?: "FF"
        val r = rightAction?.let { String.format(Locale.ROOT, "%02X", it and 0xFF) } ?: "FF"
        return BaseusPacketFramer.encode("BA22$t$l$r")
    }

    /** Find earbuds (`BA10`): target 0 = both, 1 = left, 2 = right. */
    fun setFindEarbuds(ring: Boolean, target: Int = 0): ByteArray {
        val t = when (target) {
            1 -> "01"
            2 -> "02"
            else -> "00"
        }
        return BaseusPacketFramer.encode("BA10$t${if (ring) "01" else "00"}")
    }

    // --- Parsers ---
    data class BudsBattery(
        val leftLevel: Int?,
        val leftCharging: Boolean,
        val rightLevel: Int?,
        val rightCharging: Boolean,
    )

    fun parseBudsBattery(aaHex: String): BudsBattery? {
        val u = aaHex.uppercase(Locale.ROOT)
        if (!u.startsWith("AA02")) return null
        if (u.length >= 12 && u.substring(6, 8) == "00" && u.substring(10, 12) == "01") {
            val l = decodeBattery(u.substring(4, 6).toIntOrNull(16) ?: return null)
            val r = decodeBattery(u.substring(8, 10).toIntOrNull(16) ?: return null)
            return BudsBattery(l.first, l.second, r.first, r.second)
        }
        if (u.length == 6) {
            val b = decodeBattery(u.substring(4, 6).toIntOrNull(16) ?: return null)
            return BudsBattery(b.first, b.second, b.first, b.second)
        }
        return null
    }

    private fun decodeBattery(raw: Int): Pair<Int?, Boolean> {
        if (raw == 0x00 || raw == 0xFF) return null to false
        if (raw in 1..100) return raw to false
        if ((raw and 0x80) != 0) {
            val lvl = raw and 0x7F
            if (lvl in 1..100) return lvl to true
        }
        return null to false
    }

    fun parseEqPreset(aaHex: String): Int? {
        val u = aaHex.uppercase(Locale.ROOT)
        if (!u.startsWith("AA30") || u.length < 6) return null
        return u.substring(4, 6).toIntOrNull(16)
    }

    fun parseSpatialAudio(aaHex: String): Int? {
        val u = aaHex.uppercase(Locale.ROOT)
        if (!u.startsWith("AA42") || u.length < 6) return null
        return u.substring(4, 6).toIntOrNull(16)?.coerceIn(0, 2)
    }

    fun parseBooleanQuery(aaHex: String, prefix: String): Boolean? {
        val u = aaHex.uppercase(Locale.ROOT)
        if (!u.startsWith(prefix) || u.length < 6) return null
        return when (u.substring(4, 6)) {
            "01" -> true
            "00" -> false
            else -> null
        }
    }

    fun parseSettingAck(aaHex: String, prefix: String): Boolean? {
        val u = aaHex.uppercase(Locale.ROOT)
        if (!u.startsWith(prefix) || u.length < 6) return null
        return u.substring(4, 6) == "01"
    }

    data class GestureState(
        val gestureType: Int,
        val leftAction: Int,
        val rightAction: Int,
    )

    fun parseGesture(aaHex: String): GestureState? {
        val u = aaHex.uppercase(Locale.ROOT)
        if (!u.startsWith("AA21") || u.length < 10) return null
        val type = u.substring(4, 6).toIntOrNull(16) ?: return null
        val left = u.substring(6, 8).toIntOrNull(16) ?: return null
        val right = u.substring(8, 10).toIntOrNull(16) ?: return null
        return GestureState(type, left, right)
    }
}
