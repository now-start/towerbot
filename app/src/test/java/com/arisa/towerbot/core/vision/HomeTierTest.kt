package com.arisa.towerbot.core.vision

import com.arisa.towerbot.core.*
import com.arisa.towerbot.core.preset.PresetCodec
import java.io.File
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

class HomeTierTest {
    private val preset = "ko-1200x1920.json"
    private val home = File("src/main/assets/presets/$preset").inputStream().use(PresetCodec::read)
        .screensOf(ScreenRole.HOME).single()
    private val empty = NumberReader { _, _ -> null }

    private fun shot(t: Template? = null, w: Int = 1200) = object : Shot {
        override val frame = object : Frame {
            override val width = w
            override val height = 1920
            override fun argb(x: Int, y: Int): Int {
                if (t == null || x !in t.box.left until t.box.right || y !in t.box.top until t.box.bottom) return 0
                val col = ((x - t.box.left + 1) * t.cols - 1) / t.box.width
                val row = ((y - t.box.top + 1) * t.rows - 1) / t.box.height
                return t.rgb[row * t.cols + col]
            }
        }
    }

    @Test fun homeThreeIsRecognizedWithoutAnyReader() = runTest {
        val frame = shot(home.tierDigits.getValue(3))
        val old = home.copy(tierDigits = home.tierDigits - 3)
        assertNull(HomeTier.read(frame, old, preset, empty, null).tier)
        val result = HomeTier.read(frame, home, preset, NumberReader { _, _ -> error("unexpected OCR") },
            UpgradeLabelReader { _, _ -> error("unexpected label") })
        assertEquals(3, result.tier)
        assertEquals("3", result.raw)
    }

    @Test fun twoCompleteLabelsOnTheSameFrameRecoverAnUnseenTier() = runTest {
        val frame = shot()
        for (n in listOf(4, 8, 10, 21, 30)) {
            val areas = mutableSetOf<Box>()
            val result = HomeTier.read(frame, home, preset, empty, UpgradeLabelReader { image, box ->
                assertSame(frame, image)
                assertTrue(areas.add(box))
                assertTrue(box.bottom < 1120)
                if (areas.size == 1) "티어 $n" else "티 어$n"
            })
            assertEquals(2, areas.size)
            assertEquals(n, result.tier)
        }
    }

    @Test fun conflictingIncompleteOrStalledLabelDoesNotAuthorizeABattle() = runTest {
        for (bad in listOf("티어 0", "티어 31", "티어 4\n최고 웨이브 11", "티어 04", "3", "최고 웨이브 4",
            "티어 3", "티어 1I", "티어 4.8", "티어 4 11", null)) {
            assertNull(bad, HomeTier.read(shot(), home, preset, empty, UpgradeLabelReader { _, _ -> bad }).tier)
        }
        var index = 0
        assertNull(HomeTier.read(shot(), home, preset, empty, UpgradeLabelReader { _, _ ->
            if (++index == 1) "티어 11" else "티어 1"
        }).tier)
        val four = UpgradeLabelReader { _, _ -> "티어 4" }
        assertNull(HomeTier.read(shot(), home, preset, NumberReader { _, _ -> "14" }, four).tier)
        assertEquals(4, HomeTier.read(shot(), home, preset, NumberReader { _, _ -> "4" }, four).tier)
        assertNull(HomeTier.read(shot(), home, preset, empty, UpgradeLabelReader { _, _ ->
            delay(2000)
            "티어 4"
        }).tier)
    }

    @Test fun blankKoreanReaderRequiresTwoMatchingNumericCropsAndAnUnchangedRow() = runTest {
        val frame = shot()
        val blank = UpgradeLabelReader { _, _ -> null }
        val result = HomeTier.read(frame, home, preset, NumberReader { _, _ -> "14" }, blank)
        assertEquals(14, result.tier)
        assertTrue(result.unchanged(shot().frame))
        assertFalse(result.unchanged(shot(home.tierDigits.getValue(3)).frame))
        assertFalse(result.unchanged(shot(w = 1080).frame))
        for (other in listOf("1", "4", "14 15", "14K", null)) {
            val conflict = NumberReader { _, box -> if (box == home.tierBox) "14" else other }
            assertNull(HomeTier.read(frame, home, preset, conflict, blank).tier)
        }
        val noisy = UpgradeLabelReader { _, _ -> "최고 웨이브 14" }
        assertNull(HomeTier.read(frame, home, preset, NumberReader { _, _ -> "14" }, noisy).tier)
    }

    @Test fun customCalibrationOtherSizesAndNonHomeScreensDoNotReadFixedLabels() = runTest {
        val never = UpgradeLabelReader { _, _ -> error("wrong label area") }
        val custom = home.copy(tierBox = Box(50, 60, 100, 105))
        assertEquals(8, HomeTier.read(shot(), custom, preset, NumberReader { _, box ->
            assertEquals(custom.tierBox, box)
            "Tier 8"
        }, never).tier)
        assertNull(HomeTier.read(shot(), home, null, empty, never).tier)
        assertNull(HomeTier.read(shot(w = 1080), home, preset, empty, never).tier)
        assertNull(HomeTier.read(shot(), home.copy(role = ScreenRole.GAME_OVER), preset, empty, never).tier)
    }
}
