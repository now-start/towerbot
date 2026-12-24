package com.arisa.towerbot.core.vision

import com.arisa.towerbot.core.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.abs

/** Separate from the Latin HUD reader. A failed read must never authorize a tap. */
fun interface UpgradeLabelReader {
    suspend fun readLabel(shot: Shot, box: Box): String?
}

internal object UpgradeRows {
    // A closed vocabulary. Ignore whitespace, never guess by edit distance.
    // Known preset captions are excluded from change alerts but cannot authorize new slots.
    val presetCaptions = setOf("대미지", "범위", "대미지미터", "바운스샷확률", "바운스샷표적",
        "바운스샷범위", "가시대미지", "오브속도", "오브", "캐시웨이브", "코인웨이브", "이익웨이브")
    private val labels = mapOf(
        "멀티샷표적" to Upgrade.MULTI_OBJ, "고속발사확률" to Upgrade.FUEGO_RAPIDO_PROB,
        "고속발사지속시간" to Upgrade.FUEGO_RAPIDO_DUR, "지뢰대미지" to Upgrade.LAND_MINE_DAMAGE,
        "다중발사확률" to Upgrade.MULTI_PROB, "멀티샷확률" to Upgrade.MULTI_PROB,
        "다중발사대상" to Upgrade.MULTI_OBJ, "멀티샷대상" to Upgrade.MULTI_OBJ,
        "속사확률" to Upgrade.FUEGO_RAPIDO_PROB, "속사지속시간" to Upgrade.FUEGO_RAPIDO_DUR,
        "충격파크기" to Upgrade.ONDA_TAMANO, "충격파빈도" to Upgrade.ONDA_FREC,
        "슈퍼치명타확률" to Upgrade.SUPER_CRIT_CHANCE, "슈퍼치명타배율" to Upgrade.SUPER_CRIT_MULT,
        "슈퍼치명타계수" to Upgrade.SUPER_CRIT_MULT,
        "방어구파괴확률" to Upgrade.REND_CHANCE, "방어구파괴배율" to Upgrade.REND_MULT,
        "지뢰확률" to Upgrade.LAND_MINE_CHANCE, "지뢰피해" to Upgrade.LAND_MINE_DAMAGE,
        "지뢰반경" to Upgrade.LAND_MINE_RADIUS, "지뢰반지름" to Upgrade.LAND_MINE_RADIUS,
        "죽음무시" to Upgrade.DEATH_DEFY, "죽음저항" to Upgrade.DEATH_DEFY,
        "벽체력" to Upgrade.WALL_HEALTH, "벽재건" to Upgrade.WALL_REBUILD,
        "회복량" to Upgrade.RECOVERY_AMOUNT, "최대회복" to Upgrade.MAX_RECOVERY,
        "최대회복량" to Upgrade.MAX_RECOVERY, "패키지확률" to Upgrade.PACKAGE_CHANCE,
        "적공격레벨건너뛰기" to Upgrade.ENEMY_ATTACK_SKIP,
        "적체력레벨건너뛰기" to Upgrade.ENEMY_HEALTH_SKIP,
    )
    fun identify(tab: Tab, text: String?): Upgrade? =
        labels[text?.filterNot(Char::isWhitespace)]?.takeIf { it.tab == tab }

    data class Cell(val label: Box, val button: Box)

    // The two cyan horizontal rims of a tile locate its true center after any scroll.
    // A partially visible row, a gap between tiles or a blank column has no valid pair.
    fun cells(frame: Frame, area: Box): List<Cell> {
        if (area.width < 400 || area.height < 150 || area.clampTo(frame.width, frame.height) != area) return emptyList()
        val cells = mutableListOf<Cell>()
        for (column in 0..1) {
            fun x(u: Int) = area.left + area.width * (column * 516 + u) / 1027
            fun h(u: Int) = area.width * u / 1027
            fun rim(y: Int) = (0..15).count {
                val c = frame.argb(x(36 + it * 28), y)
                (c shr 8 and 255) > 170 && (c and 255) > 170
            } >= 15
            val edges = mutableListOf<Int>()
            var y = area.top
            while (y < area.bottom) {
                if (!rim(y)) { y++; continue }
                val start = y++
                while (y < area.bottom && rim(y)) y++
                if (y - start in 1..h(15)) edges += (start + y) / 2
            }
            for ((a, b) in edges.zipWithNext()) {
                if (b - a !in h(177)..h(201)) continue
                val mid = (a + b) / 2
                val label = Box(x(20), mid - h(75), x(254), mid + h(75))
                val button = Box(x(266), mid - h(63), x(480), mid + h(63))
                cells += Cell(label, button)
            }
        }
        return cells
    }
}

/** One startup sweep, at most two extra tabs, then ordinary periodic sweeps.
 * Charge the attempt before touching the screen so a timeout also consumes the budget. */
internal class DiscoverySchedule {
    private var nextTabAt = 0L
    private var index = 0
    private var firstSweep = true
    private var retriesLeft = 0
    private var retryAt = 0L
    private var lastRetry: Tab? = null

    fun poll(time: Long, missing: () -> Set<Tab>): Tab? {
        if (time >= nextTabAt) {
            retriesLeft = 0
            val tab = Tab.entries[index++]
            if (index == Tab.entries.size) {
                index = 0
                if (firstSweep) {
                    firstSweep = false
                    retriesLeft = 2
                    retryAt = time + 30_000L
                }
                nextTabAt = time + 900_000L
            } else {
                nextTabAt = time + if (firstSweep) 20_000L else 45_000L
            }
            return tab
        }
        if (retriesLeft == 0 || time < retryAt) return null
        val pending = missing()
        val tab = Tab.entries.firstOrNull { it in pending && it != lastRetry }
            ?: lastRetry?.takeIf { it in pending } ?: return null
        lastRetry = tab
        retriesLeft--
        retryAt = time + 30_000L
        nextTabAt = time + 900_000L
        return tab
    }
}

/** Session-only overlays never overwrite a manual calibration or the bundled preset. */
internal class UpgradeDiscovery(
    private val reader: UpgradeLabelReader?,
    private val device: Device,
    private val now: () -> Long,
    private val trace: (String) -> Unit,
) {
    fun invalidate() {
        base = null
        fitted = null
        scanSettings = null
        schedule = DiscoverySchedule()
        seen.clear()
    }

    private var base: Calibration? = null
    private var fitted: Calibration? = null
    // Only recognition inputs affect a verified slot. New tiers and temperature limits do not.
    private data class ScanSettings(val adaptive: Boolean, val threshold: Double, val shape: Double)
    private var scanSettings: ScanSettings? = null
    private var schedule = DiscoverySchedule()
    private val seen = mutableSetOf<String>()

    fun calibration(original: Calibration): Calibration {
        if (base !== original) {
            invalidate()
            base = original
            fitted = original
        }
        return fitted ?: original
    }

    private fun discovered(slot: UpgradeSlot) = base?.slotFor(slot.upgrade) == null && fitted?.slotFor(slot.upgrade) === slot

    /** Match discovered items only at complete row centers, never at an arbitrary vertical offset. */
    fun locate(frame: Frame, slot: UpgradeSlot, cal: Calibration, area: Box, threshold: Double): Int? {
        if (!discovered(slot)) return ScreenClassifier.locateSlot(frame, slot, cal.slots, area, threshold)
        val matches = UpgradeRows.cells(frame, area).mapNotNull { cell ->
            val dy = cell.label.top - slot.box.top
            if (slot.box.shifted(dy) != cell.label || slot.button?.shifted(dy) != cell.button) return@mapNotNull null
            val score = slot.look.movedTo(cell.label).similarity(frame)
            if (score < threshold || cal.slots.any { other ->
                    other !== slot && other.tab == slot.tab && other.box.left == cell.label.left &&
                        discovered(other) && other.look.movedTo(cell.label).similarity(frame) >= score
                }) null else dy
        }
        return matches.singleOrNull()
    }

    private suspend fun read(shot: Shot, label: Box) =
        withTimeoutOrNull(1500) { reader?.readLabel(shot, label) }

    private fun valid(shot: Shot, cal: Calibration, settings: BotSettings, tab: Tab? = null): Boolean {
        val f = shot.frame
        return f.width == cal.screenWidth && f.height == cal.screenHeight &&
            device.foregroundPackage() == cal.gamePackage &&
            ScreenClassifier.classify(f, cal.screens, settings.matchThreshold, settings.matchShape)?.screen?.role == ScreenRole.IN_RUN &&
            (tab == null || ScreenClassifier.activeTab(f, cal.tabHeaders, settings.matchThreshold) == tab)
    }

    suspend fun verify(slot: UpgradeSlot, shot: Shot, dy: Int, settings: BotSettings): Boolean {
        if (!discovered(slot)) return true
        val cal = fitted ?: return false
        val area = cal.upgradeList ?: return false
        val label = slot.box.shifted(dy)
        if (!valid(shot, cal, settings, slot.tab) ||
            UpgradeRows.cells(shot.frame, area).none { it.label.left == label.left && abs(it.label.top - label.top) <= 4 } ||
            UpgradeRows.identify(slot.tab, read(shot, label)) != slot.upgrade) return false
        val fresh = device.capture() ?: return false
        return valid(fresh, cal, settings, slot.tab) &&
            UpgradeRows.cells(fresh.frame, area).any { it.label == label && it.button == slot.button?.shifted(dy) } &&
            slot.look.shifted(dy).similarity(fresh.frame) >= 0.93
    }

    /** Inspect one tab at a time, with bounded scrolling and a hard deadline. No purchase gestures. */
    suspend fun scan(original: Calibration, settings: BotSettings, expected: Set<Upgrade> = emptySet()) {
        val inputs = ScanSettings(settings.adaptiveGrowth, settings.matchThreshold, settings.matchShape)
        if (scanSettings != null && scanSettings != inputs) invalidate()
        val cal = calibration(original)
        scanSettings = inputs
        if (reader == null || !settings.adaptiveGrowth || cal.autoPreset?.startsWith("ko-") != true ||
            cal.gamePackage != "com.TechTreeGames.TheTower") return
        val area = cal.upgradeList ?: return
        if (area != area.clampTo(cal.screenWidth, cal.screenHeight) || area.width < 400 || area.height < 150) return
        // Prior history can prioritize an OCR pass, never supply a slot or authorize a tap.
        val tab = schedule.poll(now()) {
            expected.asSequence().filter { it.tab in cal.tabs && cal.slotFor(it) == null }.map { it.tab }.toSet()
        } ?: return
        val target = cal.tabs[tab] ?: return
        if (target.y < area.bottom || target.y >= cal.screenHeight || target.x !in 0 until cal.screenWidth) return
        val candidates = mutableMapOf<Upgrade, UpgradeSlot>()
        withTimeoutOrNull(14_000) {
            val start = device.capture() ?: return@withTimeoutOrNull
            if (!valid(start, cal, settings)) return@withTimeoutOrNull
            if (ScreenClassifier.activeTab(start.frame, cal.tabHeaders, settings.matchThreshold) != tab) {
                device.tap(target)
                delay(700)
            }
            val x = area.center.x
            if (!valid(device.capture() ?: return@withTimeoutOrNull, cal, settings, tab)) return@withTimeoutOrNull
            device.swipe(Pt(x, area.top + 30), Pt(x, area.bottom - 30), 160)
            delay(850)
            var previous: Template? = null
            for (page in 0..10) {
                val shot = device.capture() ?: break
                if (!valid(shot, cal, settings, tab)) break
                if (previous?.distance(shot.frame)?.let { it < 0.012 } == true) break
                previous = Template.sample(shot.frame, area, 24)
                val cells = UpgradeRows.cells(shot.frame, area)
                if (cells.isEmpty()) break
                for ((label, _) in cells) {
                    val text = read(shot, label) ?: continue
                    val id = UpgradeRows.identify(tab, text)
                    if (id == null) {
                        val token = text.filter { it in '가'..'힣' }.take(24)
                        if (token.length >= 2 && seen.size < 128 && seen.add(token)) trace("Observed upgrade label $tab $token")
                        continue
                    }
                    if (id in candidates || cal.slotFor(id) != null) continue
                    val look = Template.sample(shot.frame, label, 32)
                    val confirm = device.capture() ?: break
                    if (!valid(confirm, cal, settings, tab)) return@withTimeoutOrNull
                    // A small residual scroll moves both the label and the button together.
                    val aligned = UpgradeRows.cells(confirm.frame, area).singleOrNull {
                        it.label.left == label.left && abs(it.label.top - label.top) <= 18
                    } ?: continue
                    if (look.movedTo(aligned.label).similarity(confirm.frame) >= 0.93 &&
                        UpgradeRows.identify(tab, read(confirm, aligned.label)) == id) {
                        candidates[id] = UpgradeSlot(id, tab, ListPos.TOP, aligned.label, look.movedTo(aligned.label), aligned.button)
                    }
                }
                if (page == 10 || !valid(device.capture() ?: break, cal, settings, tab)) break
                device.drag(Pt(x, area.bottom - 30), Pt(x, area.bottom - 30 - area.height / 2), 470)
                delay(700)
            }
        }
        if (candidates.isNotEmpty()) {
            fitted = cal.copy(slots = cal.slots + candidates.values)
            trace("Verified new upgrades $tab: ${candidates.keys}")
        }
    }
}
