package moe.chenxy.baseuspods.pods

import java.util.Locale
import java.util.UUID

/**
 * Baseus Bass BC1 Lite (and Baseus V2 SPP) command builders and response parsers.
 */
object BaseusPackets {
    /** Standard Bluetooth Classic SPP UUID used by Baseus ClassicBluetoothManager. */
    val SPP_UUID: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")

    // --- Queries ---
    fun queryAllStatus(): ByteArray = BaseusPacketFramer.encode("BA01")
    fun queryBudsBattery(): ByteArray = BaseusPacketFramer.encode("BA02")
    fun queryCaseBattery(): ByteArray = BaseusPacketFramer.encode("BA27")
    fun queryFirmwareVersion(): ByteArray = BaseusPacketFramer.encode("BA19")
    fun queryGameMode(): ByteArray = BaseusPacketFramer.encode("BA23")
    fun queryEqPreset(): ByteArray = BaseusPacketFramer.encode("BA30")
    fun queryAnc(): ByteArray = BaseusPacketFramer.encode("BA33")
    fun querySpatialAudio(): ByteArray = BaseusPacketFramer.encode("BA42")
    fun queryCallEnhance(): ByteArray = BaseusPacketFramer.encode("BA4B")
    fun queryBassBoost(): ByteArray = BaseusPacketFramer.encode("BA53")
    fun queryLdac(): ByteArray = BaseusPacketFramer.encode("BA74")
    fun queryDualDevice(): ByteArray = BaseusPacketFramer.encode("BA96")

    /**
     * Gesture type codes from Baseus `GestureBleManager`:
     * 0x00 = double tap, 0x01 = long press, 0x02 = triple tap, 0x03 = single tap.
     */
    fun queryGesture(gestureType: Int): ByteArray =
        BaseusPacketFramer.encode(String.format(Locale.ROOT, "BA21%02X", gestureType and 0xFF))

    /**
     * Sets left and/or right gesture action (`null` = `FF`, keep unchanged).
     * Action codes: 0x00=None, 0x01=Play/Pause, 0x02=Prev, 0x03=Next,
     * 0x04=Voice Assistant, 0x0B=Vol+, 0x0C=Vol-.
     */
    fun setGesture(gestureType: Int, leftAction: Int?, rightAction: Int?): ByteArray {
        val t = String.format(Locale.ROOT, "%02X", gestureType and 0xFF)
        val l = if (leftAction != null) String.format(Locale.ROOT, "%02X", leftAction and 0xFF) else "FF"
        val r = if (rightAction != null) String.format(Locale.ROOT, "%02X", rightAction and 0xFF) else "FF"
        return BaseusPacketFramer.encode("BA22$t$l$r")
    }

    // --- Setters ---
    fun setGameMode(enabled: Boolean): ByteArray =
        BaseusPacketFramer.encode(if (enabled) "BA2401" else "BA2400")

    fun setDualDevice(enabled: Boolean): ByteArray =
        BaseusPacketFramer.encode(if (enabled) "BA9701" else "BA9700")

    fun setLdac(enabled: Boolean): ByteArray =
        BaseusPacketFramer.encode(if (enabled) "BA7501" else "BA7500")

    fun setBassBoost(enabled: Boolean): ByteArray =
        BaseusPacketFramer.encode(if (enabled) "BA5401FF" else "BA5400FF")

    fun setCallEnhance(enabled: Boolean): ByteArray =
        BaseusPacketFramer.encode(if (enabled) "BA4C01" else "BA4C00")

    fun setEqPreset(presetId: Int): ByteArray =
        BaseusPacketFramer.encode(String.format(Locale.ROOT, "BA31%02X", presetId and 0xFF))

    /**
     * Spatial audio mode:
     * 0 -> "00" (off)
     * 1 -> "01" (music / fixed)
     * 2 -> "02" (cinema / theater)
     */
    fun setSpatialAudio(mode: Int): ByteArray =
        BaseusPacketFramer.encode(String.format(Locale.ROOT, "BA43%02X", mode.coerceIn(0, 2)))

    fun setAncMode(mode: Int): ByteArray {
        val code = when (mode) {
            1 -> "00" // Off / Normal
            2 -> "01" // ANC On
            3 -> "02" // Transparency
            else -> "00"
        }
        return BaseusPacketFramer.encode("BA34$code")
    }

    /**
     * Find Earbuds (`BA10`):
     * - [target]: 0 = both, 1 = left, 2 = right
     * - [ring]: true = start ringing, false = stop ringing
     */
    fun setFindEarbuds(target: Int, ring: Boolean): ByteArray {
        val targetHex = when (target) {
            1 -> "01"
            2 -> "02"
            else -> "00"
        }
        val stateHex = if (ring) "01" else "00"
        return BaseusPacketFramer.encode("BA10$targetHex$stateHex")
    }

    // --- Response parsers ---
    data class BudsBattery(
        val leftLevel: Int?,
        val leftCharging: Boolean,
        val rightLevel: Int?,
        val rightCharging: Boolean,
    )

    /**
     * Parses `AA02<left:2hex>00<right:2hex>01` (or `AA02<single:2hex>`).
     * Battery values 0x00 or 0xFF indicate disconnected / unavailable.
     * Bit 7 (0x80) is treated as charging flag if the raw value is in 0x81..0xE4.
     */
    fun parseBudsBattery(aaHex: String): BudsBattery? {
        val upper = aaHex.uppercase(Locale.ROOT)
        if (!upper.startsWith("AA02")) return null
        if (upper.length >= 12 && upper.substring(6, 8) == "00" && upper.substring(10, 12) == "01") {
            val rawLeft = upper.substring(4, 6).toIntOrNull(16) ?: return null
            val rawRight = upper.substring(8, 10).toIntOrNull(16) ?: return null
            val (lLvl, lChg) = decodeBatteryByte(rawLeft)
            val (rLvl, rChg) = decodeBatteryByte(rawRight)
            return BudsBattery(lLvl, lChg, rLvl, rChg)
        }
        if (upper.length == 6) {
            val raw = upper.substring(4, 6).toIntOrNull(16) ?: return null
            val (lvl, chg) = decodeBatteryByte(raw)
            return BudsBattery(lvl, chg, lvl, chg)
        }
        return null
    }

    /**
     * Parses `AA27<case:2hex>`.
     */
    fun parseCaseBattery(aaHex: String): Pair<Int?, Boolean>? {
        val upper = aaHex.uppercase(Locale.ROOT)
        if (!upper.startsWith("AA27") || upper.length < 6) return null
        val raw = upper.substring(4, 6).toIntOrNull(16) ?: return null
        return decodeBatteryByte(raw)
    }

    private fun decodeBatteryByte(raw: Int): Pair<Int?, Boolean> {
        if (raw == 0xFF || raw == 0x00) return null to false
        if (raw in 1..100) return raw to false
        if ((raw and 0x80) != 0) {
            val level = raw and 0x7F
            if (level in 1..100) return level to true
        }
        return null to false
    }

    fun parseBooleanQuery(aaHex: String, prefix: String): Boolean? {
        val upper = aaHex.uppercase(Locale.ROOT)
        if (!upper.startsWith(prefix) || upper.length < 6) return null
        return when (upper.substring(4, 6)) {
            "01" -> true
            "00" -> false
            else -> null
        }
    }

    fun parseSettingAck(aaHex: String, prefix: String): Boolean? {
        val upper = aaHex.uppercase(Locale.ROOT)
        if (!upper.startsWith(prefix) || upper.length < 6) return null
        return upper.substring(4, 6) == "01"
    }

    fun parseEqPreset(aaHex: String): Int? {
        val upper = aaHex.uppercase(Locale.ROOT)
        if (!upper.startsWith("AA30") || upper.length < 6) return null
        return upper.substring(4, 6).toIntOrNull(16)
    }

    fun parseSpatialAudio(aaHex: String): Int? {
        val upper = aaHex.uppercase(Locale.ROOT)
        if (!upper.startsWith("AA42") || upper.length < 6) return null
        return upper.substring(4, 6).toIntOrNull(16)
    }

    data class GestureState(
        val gestureType: Int,
        val leftAction: Int,
        val rightAction: Int,
    )

    /** Parses `AA21<type:2hex><left:2hex><right:2hex>`. */
    fun parseGesture(aaHex: String): GestureState? {
        val upper = aaHex.uppercase(Locale.ROOT)
        if (!upper.startsWith("AA21") || upper.length < 10) return null
        val type = upper.substring(4, 6).toIntOrNull(16) ?: return null
        val left = upper.substring(6, 8).toIntOrNull(16) ?: return null
        val right = upper.substring(8, 10).toIntOrNull(16) ?: return null
        return GestureState(type, left, right)
    }

    fun parseAncMode(aaHex: String): Int? {
        val upper = aaHex.uppercase(Locale.ROOT)
        if (!upper.startsWith("AA33") || upper.length < 6) return null
        return when (upper.substring(4, 6).toIntOrNull(16)) {
            0 -> 1 // Off
            1 -> 2 // ANC
            2 -> 3 // Transparency
            else -> null
        }
    }
}
