package com.arisa.towerbot

import com.arisa.towerbot.core.NumberParser
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.*
import org.junit.Test
import org.w3c.dom.Element

class LocalizationTest {
    @Test fun bundledKoreanPresetIsComplete() {
        val file = File("src/main/assets/presets/ko-1080x2400.json")
        val preset = kotlinx.serialization.json.Json.decodeFromString(
            com.arisa.towerbot.core.Calibration.serializer(), file.readText()
        )
        assertEquals(1080, preset.screenWidth)
        assertEquals(2400, preset.screenHeight)
        assertTrue(preset.missing().isEmpty())
        assertTrue(preset.canChooseTier())
        assertEquals(27, preset.availableUpgrades().size)
        preset.slots.forEach { slot ->
            assertEquals(slot.look.cols * slot.look.rows, slot.look.rgb.size)
            assertEquals(slot.box, slot.look.box)
            assertNotNull(slot.button)
        }
    }

    @Test fun launcherIsAnActivity() {
        val launcher: Class<out android.app.Activity> = com.arisa.towerbot.ui.MainActivity::class.java
        assertNotNull(launcher.getConstructor())
    }

    private val res = File("src/main/res")
    private fun elements(path: String, tag: String): List<Element> {
        val nodes = DocumentBuilderFactory.newInstance().newDocumentBuilder()
            .parse(File(res, path)).getElementsByTagName(tag)
        return List(nodes.length) { nodes.item(it) as Element }
    }

    private fun catalog(folder: String): Map<String, List<String>> {
        val entries = elements("$folder/strings.xml", "string")
        return entries.associate {
            val name = it.getAttribute("name")
            val value = it.textContent.trim('"')
            assertTrue("$folder/$name", value.isNotBlank())
            name to Regex("""%\d+[$]0?\d*(?:\.\d+)?[dsf]""").findAll(value).map { m -> m.value }.sorted().toList()
        }.also { assertEquals("Duplicate keys: $folder", entries.size, it.size) }
    }

    @Test fun translationsMatchDefault() {
        val base = catalog("values")
        elements("xml/locales_config.xml", "locale").map { it.getAttribute("android:name") }
            .filterNot { it == "en" }.forEach { language ->
                val translated = catalog("values-$language")
                assertEquals(language, base.keys, translated.keys)
                base.forEach { (key, args) -> assertEquals("$language/$key", args, translated[key]) }
            }
    }

    @Test fun tierLanguageIsIndependentOfUi() {
        for (text in listOf("티어 12", "Tier 12", "Nivel 12")) {
            assertEquals(12, NumberParser.parseTier(text))
        }
    }
}
