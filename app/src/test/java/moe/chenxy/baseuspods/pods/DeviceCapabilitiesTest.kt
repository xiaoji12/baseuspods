package moe.chenxy.baseuspods.pods

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class DeviceCapabilitiesTest {
    private val assets = File("src/main/assets")

    private val entries by lazy {
        val models = JSONObject(assets.resolve("device_models.json").readText()).getJSONArray("whiteList")
        List(models.length()) { models.getJSONObject(it) }
    }

    private fun capabilities(name: String): ModelCapabilities =
        DeviceModelRegistry.parse(requireNotNull(DeviceModelRegistry.findByName(entries, name)))

    @Test
    fun `baseus bc1 lite resolves exact capabilities and aliases`() {
        for (name in listOf("Baseus Bass BC1 Lite", "Bass BC1 Lite", "Baseus Bass BC1", "Baseus Bass BC1 星光版")) {
            val caps = capabilities(name)
            assertEquals("BC1LITE", caps.modelId)
            assertTrue(caps.spatialAudioSupported)
            assertFalse(caps.spatialSoundSwitchSupported)
            assertTrue(caps.dualDeviceSupported)
            assertTrue(caps.findEarbudsSupported)
            assertFalse(caps.gameModeSupported)
            assertFalse(caps.hiResSupported)
            assertFalse(caps.adaptiveSupported)
            assertEquals(12, caps.eqPresets.size)
        }
    }

    @Test
    fun `blank names do not resolve`() {
        for (name in listOf(null, "", "   ", "---", "Unknown")) {
            assertNull(DeviceModelRegistry.findByName(entries, name))
        }
    }

    @Test
    fun `primary model name takes precedence over an alias`() {
        val aliasOwner = JSONObject(
            """{"name":"Other","children":[{"name":"Shared"}],"function":{}}"""
        )
        val primary = JSONObject("""{"name":"Shared","function":{}}""")
        assertEquals(primary, DeviceModelRegistry.findByName(listOf(aliasOwner, primary), "Shared"))
    }
}
