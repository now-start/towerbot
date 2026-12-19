package com.arisa.towerbot.core.preset

import com.arisa.towerbot.core.Box
import com.arisa.towerbot.core.Calibration
import com.arisa.towerbot.core.Pt
import com.arisa.towerbot.core.ScreenDef
import com.arisa.towerbot.core.Template
import kotlin.math.roundToInt

/** Both inputs are mapped to the target canvas. Never blend RGB data or unrelated actions. */
internal class PresetBlend(private val fraction: Double) {
    init { require(fraction in 0.0..0.5) }

    private fun mix(a: Int, b: Int) = (a + fraction * (b - a)).roundToInt()
    private fun Pt.toward(b: Pt?) = if (b == null) this else Pt(mix(x, b.x), mix(y, b.y))
    private fun Box.toward(b: Box?) = if (b == null) this else Box(
        mix(left, b.left), mix(top, b.top), mix(right, b.right), mix(bottom, b.bottom),
    )
    private fun Template.toward(b: Template?): Template {
        val target = box.toward(b?.box)
        return if (target.width >= cols && target.height >= rows) movedTo(target) else this
    }

    private fun screen(a: ScreenDef, other: Calibration): ScreenDef {
        // Home-only and retry dialogs share a role but must never share tap positions.
        val b = other.screensOf(a.role).singleOrNull {
            (it.tap == it.homeTap) == (a.tap == a.homeTap) &&
                (it.tap == null) == (a.tap == null) && it.anchors.size == a.anchors.size
        } ?: return a
        return a.copy(
            anchors = a.anchors.zip(b.anchors) { x, y -> x.toward(y) },
            tap = a.tap?.toward(b.tap), homeTap = a.homeTap?.toward(b.homeTap),
            waveBox = a.waveBox?.toward(b.waveBox), tierBox = a.tierBox?.toward(b.tierBox),
            coinsBox = a.coinsBox?.toward(b.coinsBox), tierPrev = a.tierPrev?.toward(b.tierPrev),
            tierNext = a.tierNext?.toward(b.tierNext), adAvailable = a.adAvailable?.toward(b.adAvailable),
        )
    }

    fun combine(a: Calibration, b: Calibration): Calibration {
        require(a.screenWidth == b.screenWidth && a.screenHeight == b.screenHeight && a.gamePackage == b.gamePackage)
        if (fraction == 0.0) return a
        return a.copy(
            screens = a.screens.map { screen(it, b) },
            tabs = a.tabs.mapValues { (tab, p) -> p.toward(b.tabs[tab]) },
            tabHeaders = a.tabHeaders.mapValues { (tab, t) -> t.toward(b.tabHeaders[tab]) },
            upgradeList = a.upgradeList?.toward(b.upgradeList),
            slots = a.slots.map { slot ->
                val match = b.slots.singleOrNull { it.upgrade == slot.upgrade && it.tab == slot.tab && it.pos == slot.pos }
                    ?: return@map slot
                val look = slot.look.toward(match.look)
                slot.copy(box = look.box, look = look, button = slot.button?.toward(match.button))
            },
            adButtons = a.adButtons.mapValues { (reward, t) -> t.toward(b.adButtons[reward]) },
        ).also(PresetCodec::validate)
    }
}
