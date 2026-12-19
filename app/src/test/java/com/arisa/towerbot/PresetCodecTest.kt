package com.arisa.towerbot

import com.arisa.towerbot.core.*
import java.io.ByteArrayOutputStream
import java.io.File
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class PresetCodecTest {
    private val korean = File("src/main/assets/presets/ko-1080x2400.json")
    private val preset get() = korean.inputStream().use(PresetCodec::read)

    @Test fun roundTripAndLegacyFiles() {
        val files = listOf(korean) + File("../calibraciones").listFiles().orEmpty().filter { it.extension == "json" }
        assertTrue(files.size >= 3)
        for (file in files) {
            val original = file.inputStream().use(PresetCodec::read)
            val bytes = ByteArrayOutputStream()
            PresetCodec.write(original, bytes)
            val restored = PresetCodec.read(bytes.toByteArray().inputStream())
            assertEquals(Json.encodeToString(Calibration.serializer(), original),
                Json.encodeToString(Calibration.serializer(), restored))
        }
    }

    @Test fun rejectUnsafeCoordinatesAndInvalidTemplates() {
        val c = preset
        val anchor = c.screens.first().anchors.first()
        listOf(
            c.copy(gamePackage = "other"),
            c.copy(tabs = mapOf(Tab.ATTACK to Pt(c.screenWidth, 0))),
            c.copy(upgradeList = Box(0, 1, 20, 1)),
            c.copy(tabHeaders = mapOf(Tab.ATTACK to Template(anchor.box, 2, 2, intArrayOf(1))))
        ).forEach { invalid ->
            assertThrows(IllegalArgumentException::class.java) {
                PresetCodec.read(Json.encodeToString(Calibration.serializer(), invalid).byteInputStream())
            }
        }
    }

    @Test fun rejectOversizedDocument() {
        assertThrows(IllegalArgumentException::class.java) {
            PresetCodec.read(ByteArray(PresetCodec.MAX_BYTES + 1).inputStream())
        }
    }
}
