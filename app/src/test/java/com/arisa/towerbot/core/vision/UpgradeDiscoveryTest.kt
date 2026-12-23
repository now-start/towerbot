package com.arisa.towerbot.core.vision

import com.arisa.towerbot.core.*
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

class UpgradeDiscoveryTest {
    @Test fun observedKoreanLabelsStayTabSpecific() {
        assertEquals(Upgrade.MULTI_OBJ, UpgradeRows.identify(Tab.ATTACK, "멀티샷 표적"))
        assertEquals(Upgrade.FUEGO_RAPIDO_PROB, UpgradeRows.identify(Tab.ATTACK, "고속 발사 확률"))
        assertEquals(Upgrade.FUEGO_RAPIDO_DUR, UpgradeRows.identify(Tab.ATTACK, "고속 발사 지속 시간"))
        assertEquals(Upgrade.LAND_MINE_DAMAGE, UpgradeRows.identify(Tab.DEFENSE, "지뢰 대미지"))
        assertNull(UpgradeRows.identify(Tab.ATTACK, "지뢰 대미지"))
        assertNull(UpgradeRows.identify(Tab.UTILITY, "패키지 확를"))
    }

    private val area = Box(87, 1252, 1114, 1817)
    private val pixels = IntArray(1200 * 1920)
    private val frame = ArrayFrame(1200, 1920, pixels)
    private val shot = object : Shot { override val frame = this@UpgradeDiscoveryTest.frame }
    private fun fill(box: Box) {
        for (y in box.top until box.bottom)
            for (x in box.left until box.right) pixels[y * 1200 + x] = 0xffffff
    }
    init {
        for (y in listOf(1257, 1446, 1466, 1655, 1675)) fill(Box(90, y, 590, y + 6))
        fill(Box(130, 1333, 190, 1353))
        fill(Box(140, 85, 350, 90))
    }

    @Test fun rejectsPartialAndAmbiguousRows() {
        val cells = UpgradeRows.cells(frame, area)
        assertEquals(2, cells.size)
        assertEquals(460, cells.first().button.center.x)
        val box = cells.first().label
        val name = Template.sample(frame, box, 32)
        val slot = UpgradeSlot(Upgrade.MULTI_PROB, Tab.ATTACK, box = box, look = name, button = cells.first().button)
        assertNotNull(ScreenClassifier.locateSlot(frame, slot, listOf(slot), area, 0.8))
        val same = slot.copy(upgrade = Upgrade.MULTI_OBJ)
        assertNull(ScreenClassifier.locateSlot(frame, slot, listOf(slot, same), area, 0.8))
        assertNull(ScreenClassifier.locateSlot(frame, slot, listOf(slot), area.copy(top = box.top + 28), 0.8))
    }
    @Test fun onlyExactKnownTabLabels() {
        assertEquals(48, Upgrade.entries.size)
        assertEquals(Upgrade.ENEMY_HEALTH_SKIP, UpgradeRows.identify(Tab.UTILITY, "적 체력 레벨\n건너뛰기"))
        assertNull(UpgradeRows.identify(Tab.UTILITY, "적 체력 레벨"))
        assertNull(UpgradeRows.identify(Tab.DEFENSE, "적 체력 레벨 건너뛰기"))
        assertNull(UpgradeRows.identify(Tab.DEFENSE, "지뢰 확률 잠김"))
        assertNull(UpgradeRows.identify(Tab.UTILITY, null))
    }
    private inner class Fake : Device {
        var active = "com.TechTreeGames.TheTower"
        var drags = 0
        override suspend fun capture() = shot
        override suspend fun tap(p: Pt) = error("No tap expected")
        override suspend fun swipe(from: Pt, to: Pt, durationMs: Long) = Unit
        override suspend fun drag(from: Pt, to: Pt, durationMs: Long) { drags++ }
        override fun launchGame(packageName: String) = Unit
        override fun foregroundPackage() = active
        override fun ownPackage() = "test"
        override fun batteryTempC() = 25f
    }
    private fun preset(): Calibration {
        val anchor = Template.sample(frame, Box(140, 65, 350, 100))
        return Calibration(
            screenWidth = 1200, screenHeight = 1920, autoPreset = "ko-1200x1920.json",
            upgradeList = area, tabs = mapOf(Tab.ATTACK to Pt(123, 1890)),
            tabHeaders = mapOf(Tab.ATTACK to anchor),
            screens = listOf(ScreenDef("run", "run", ScreenRole.IN_RUN, listOf(anchor))),
        )
    }

    @Test fun twoReadsThenRevalidateBeforeBuyingAndForgetOnEdit() = runTest {
        val fake = Fake()
        var text = "속사 확률"
        val scanner = UpgradeDiscovery({ _, _ -> text }, fake, { 2000L }, {})
        val cal = preset()
        val settings = BotSettings()
        scanner.scan(cal, settings)
        assertEquals(1, fake.drags)
        assertTrue(cal.slots.isEmpty())
        val slot = scanner.calibration(cal).slots.single()
        assertEquals(Upgrade.FUEGO_RAPIDO_PROB, slot.upgrade)
        assertTrue(scanner.verify(slot, shot, 0, settings))
        text = "속사 지속 시간"
        assertFalse(scanner.verify(slot, shot, 0, settings))
        text = "속사 확률"
        fake.active = "other"
        assertFalse(scanner.verify(slot, shot, 0, settings))
        assertTrue(scanner.calibration(cal.copy(autoPreset = null)).slots.isEmpty())
    }
    @Test fun discoveredRowsTrackScrollButRejectAmbiguousAndClippedCells() = runTest {
        val scanner = UpgradeDiscovery({ _, _ -> "속사 확률" }, Fake(), { 2000L }, {})
        val original = preset()
        scanner.scan(original, BotSettings())
        val cal = scanner.calibration(original)
        val slot = cal.slots.single()
        fun locate() = scanner.locate(frame, slot, cal, area, 0.8)
        assertEquals(0, locate())
        fill(Box(130, 1542, 190, 1562))
        assertNull(locate())
        for (y in 1333 until 1353) for (x in 130 until 190) pixels[y * 1200 + x] = 0
        assertEquals(209, locate())
        assertFalse(scanner.verify(slot, shot, 0, BotSettings()))
        assertTrue(scanner.verify(slot, shot, 209, BotSettings()))
        for (y in 1655 until 1661) for (x in 90 until 590) pixels[y * 1200 + x] = 0
        assertNull(locate())
    }

    @Test fun disagreementOrManualCalibrationNeverAddsSlot() = runTest {
        val fake = Fake()
        var n = 0
        val scanner = UpgradeDiscovery({ _, _ -> if (++n == 1) "속사 확률" else null }, fake, { 2000L }, {})
        val cal = preset()
        scanner.scan(cal.copy(autoPreset = null), BotSettings())
        assertEquals(0, n)
        scanner.scan(cal, BotSettings())
        assertTrue(n >= 2)
        assertTrue(scanner.calibration(cal).slots.isEmpty())
    }
}
