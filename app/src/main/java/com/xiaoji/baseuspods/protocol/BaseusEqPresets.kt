package com.xiaoji.baseuspods.protocol

import java.util.Locale

data class EqBand(
    val freqHz: Int,
    val qValue: Float,
    val gainDb: Float,
    val filterType: Int,
)

data class BaseusEqPreset(
    val id: Int,
    val nameZh: String,
    val nameEn: String,
    val bands: List<EqBand>,
) {
    fun displayName(locale: Locale = Locale.getDefault()): String =
        if (locale.language.equals("zh", ignoreCase = true)) nameZh else nameEn

    /**
     * Encodes biquad bands using Baseus V2 little-endian layout per band (8 bytes):
     * `[freq:u16LE][round(gain*10+120):u16LE][round(Q*10):u16LE][filter:u16LE]`
     */
    fun encodeBandsHex(): String = buildString(bands.size * 16) {
        for (b in bands) {
            appendU16Le(b.freqHz)
            appendU16Le(Math.round(b.gainDb * 10f + 120f))
            appendU16Le(Math.round(b.qValue * 10f))
            appendU16Le(b.filterType)
        }
    }

    private fun StringBuilder.appendU16Le(value: Int) {
        val v = value and 0xFFFF
        append(String.format(Locale.ROOT, "%02X%02X", v and 0xFF, (v ushr 8) and 0xFF))
    }
}

/**
 * 12 Baseus official EQ presets with their biquad filter parameters required by `BA31`
 * on Baseus Bass BC1 Lite.
 */
object BaseusEqPresets {
    private fun band(freq: Int, q: Float, gain: Float, filter: Int) = EqBand(freq, q, gain, filter)

    val ALL: List<BaseusEqPreset> = listOf(
        BaseusEqPreset(
            id = 0, nameZh = "Baseus 经典", nameEn = "Baseus Classic",
            bands = listOf(
                band(160, 0.7f, 6f, 4), band(260, 2f, -3f, 1), band(2000, 1.2f, 2f, 1),
                band(6000, 2.5f, -10f, 1), band(4700, 3f, 3f, 1), band(3000, 2f, -2f, 1),
                band(8000, 4f, -3f, 1), band(11000, 1.5f, 4f, 5),
            ),
        ),
        BaseusEqPreset(
            id = 1, nameZh = "超重低音", nameEn = "Mega Bass",
            bands = listOf(
                band(180, 0.7f, 4f, 4), band(240, 1f, -4f, 1), band(1800, 1f, 3f, 1),
                band(4500, 4f, 2f, 1), band(6000, 3f, -8f, 1), band(7000, 4f, 2f, 1),
                band(8000, 4f, -4f, 1),
            ),
        ),
        BaseusEqPreset(
            id = 2, nameZh = "影院音效", nameEn = "Cinema",
            bands = listOf(
                band(180, 0.7f, 3f, 4), band(240, 1f, 0f, 1), band(1800, 1f, 3f, 1),
                band(4500, 4f, 2f, 1), band(6000, 3f, -8f, 1), band(7000, 4f, 3f, 1),
                band(8000, 4f, -2f, 1),
            ),
        ),
        BaseusEqPreset(
            id = 3, nameZh = "HiFi 现场", nameEn = "HiFi Live",
            bands = listOf(
                band(60, 0.7f, 0f, 4), band(200, 0.8f, -6f, 1), band(1800, 1f, 3f, 1),
                band(4500, 4f, 2f, 1), band(6000, 3f, -8f, 1), band(7000, 4f, 2f, 1),
                band(8000, 4f, -4f, 1),
            ),
        ),
        BaseusEqPreset(
            id = 4, nameZh = "清澈人声", nameEn = "Clear Vocals",
            bands = listOf(
                band(60, 0.7f, 3f, 4), band(220, 0.7f, -5f, 1), band(2200, 0.8f, 4f, 1),
                band(4500, 4f, 2f, 1), band(6000, 3f, -8f, 1), band(7000, 4f, 2f, 1),
                band(8000, 4f, -4f, 1),
            ),
        ),
        BaseusEqPreset(
            id = 5, nameZh = "DJ 音效", nameEn = "DJ",
            bands = listOf(
                band(60, 0.7f, 3f, 4), band(220, 0.7f, 0f, 1), band(1800, 0.7f, 4f, 1),
                band(4500, 4f, 2f, 1), band(6000, 3f, -8f, 1), band(7000, 4f, 2f, 1),
                band(8000, 4f, -4f, 1),
            ),
        ),
        BaseusEqPreset(
            id = 6, nameZh = "流行", nameEn = "Pop",
            bands = listOf(
                band(60, 0.7f, 2f, 4), band(220, 0.7f, -3f, 1), band(1500, 0.7f, 4f, 1),
                band(4500, 4f, 1f, 1), band(6000, 3f, -9f, 1), band(7000, 4f, 2f, 1),
                band(8000, 4f, -4f, 1),
            ),
        ),
        BaseusEqPreset(
            id = 7, nameZh = "爵士", nameEn = "Jazz",
            bands = listOf(
                band(60, 0.7f, 4f, 4), band(220, 0.7f, -2f, 1), band(1600, 0.6f, 3f, 1),
                band(4500, 4f, 1f, 1), band(6000, 3f, -9f, 1), band(7000, 4f, 2f, 1),
                band(8000, 4f, -4f, 1),
            ),
        ),
        BaseusEqPreset(
            id = 8, nameZh = "古典", nameEn = "Classical",
            bands = listOf(
                band(60, 0.7f, -2f, 4), band(220, 0.7f, -6f, 1), band(1600, 0.6f, 1f, 1),
                band(4500, 4f, 2f, 1), band(6000, 3f, -9f, 1), band(7000, 4f, 2f, 1),
                band(8000, 4f, -4f, 1),
            ),
        ),
        BaseusEqPreset(
            id = 9, nameZh = "高音增强", nameEn = "Treble Boost",
            bands = listOf(
                band(60, 0.7f, -3f, 4), band(220, 0.7f, -5f, 1), band(1800, 1f, 3f, 1),
                band(4500, 4f, 4f, 1), band(6000, 3f, -5f, 1), band(7000, 4f, 4f, 1),
                band(8000, 4f, -2f, 1),
            ),
        ),
        BaseusEqPreset(
            id = 10, nameZh = "原声", nameEn = "Original",
            bands = listOf(
                band(60, 0.7f, 0f, 4), band(220, 0.7f, 0f, 1), band(1800, 1f, 0f, 1),
                band(4500, 4f, 0f, 1), band(6000, 3f, 0f, 1), band(7000, 4f, 0f, 1),
                band(8000, 4f, 0f, 1),
            ),
        ),
        BaseusEqPreset(
            id = 11, nameZh = "摇滚经典", nameEn = "Rock Classic",
            bands = listOf(
                band(200, 0.7f, 4f, 4), band(220, 0.7f, 0f, 1), band(1800, 1f, 4f, 1),
                band(4500, 4f, 3f, 1), band(6000, 3f, -7f, 1), band(7000, 4f, 2f, 1),
                band(8000, 4f, -4f, 1),
            ),
        ),
    )

    fun byId(id: Int): BaseusEqPreset? = ALL.firstOrNull { it.id == id }
}
