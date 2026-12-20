package com.arisa.towerbot.core.preset

import com.arisa.towerbot.core.*
import kotlin.math.roundToInt

/** Transform the original preset once, never a previously rounded preview. */
class PresetScaler(private val source: Calibration, val width: Int, val height: Int) {
    private enum class Anchor { TOP, CENTER, BOTTOM, RELATIVE }

    private val sx = width.toDouble() / source.screenWidth
    private val sy = height.toDouble() / source.screenHeight
    val originalSize get() = width == source.screenWidth && height == source.screenHeight
    val aspectChanged get() = width.toLong() * source.screenHeight != height.toLong() * source.screenWidth

    private fun x(value: Int) = (value * sx).roundToInt()
    private fun y(value: Int, anchor: Anchor): Int {
        val extra = height - source.screenHeight * sx
        return when (anchor) {
            Anchor.TOP -> value * sx
            Anchor.CENTER -> value * sx + extra / 2
            Anchor.BOTTOM -> value * sx + extra
            Anchor.RELATIVE -> value * sy
        }.roundToInt()
    }

    private fun Pt.at(anchor: Anchor) = Pt(x(x).coerceAtMost(width - 1), y(y, anchor).coerceAtMost(height - 1))
    private fun Box.at(anchor: Anchor) = Box(x(left), y(top, anchor), x(right), y(bottom, anchor))

    private fun Template.at(anchor: Anchor): Template {
        val rect = box.at(anchor)
        val columns = minOf(cols, rect.width)
        val lines = minOf(rows, rect.height)
        require(columns > 0 && lines > 0)
        if (columns == cols && lines == rows) return movedTo(rect)
        val grid = IntArray(columns * lines) { index ->
            val col = index % columns
            val row = index / columns
            rgb[(row * rows / lines) * cols + col * cols / columns]
        }
        return Template(rect, columns, lines, grid)
    }

    private fun screen(s: ScreenDef): ScreenDef {
        val anchor = when (s.role) {
            ScreenRole.GAME_OVER, ScreenRole.POPUP, ScreenRole.COIN_AD_OFFER,
            ScreenRole.GEM_AD_OFFER, ScreenRole.AD_CLAIM -> Anchor.CENTER
            ScreenRole.IN_RUN, ScreenRole.STORE, ScreenRole.CARDS, ScreenRole.AD_CLOSE -> Anchor.TOP
            else -> Anchor.RELATIVE
        }
        val hud = if (s.role == ScreenRole.IN_RUN) Anchor.BOTTOM else anchor
        return s.copy(
            anchors = s.anchors.map {
                val edge = when {
                    s.role == ScreenRole.IN_RUN && it.box.center.y > source.screenHeight / 2 -> Anchor.BOTTOM
                    s.role == ScreenRole.HOME && it.box.center.y < source.screenHeight / 4 -> Anchor.TOP
                    else -> anchor
                }
                it.at(edge)
            },
            tierDigits = s.tierDigits.mapValues { it.value.at(hud) },
            tap = s.tap?.at(anchor), homeTap = s.homeTap?.at(anchor),
            tierPrev = s.tierPrev?.at(anchor), tierNext = s.tierNext?.at(anchor),
            waveBox = s.waveBox?.at(hud), tierBox = s.tierBox?.at(hud),
            coinsBox = s.coinsBox?.at(anchor), adAvailable = s.adAvailable?.at(anchor),
        )
    }

    fun fit(): Calibration {
        PresetCodec.validate(source)
        if (originalSize) return source
        require(width in 1..16384 && height in 1..16384 && width < height && source.screenWidth < source.screenHeight)
        val bottom = Anchor.BOTTOM
        val top = Anchor.TOP
        return source.copy(
            screenWidth = width, screenHeight = height,
            screens = source.screens.map(::screen),
            tabs = source.tabs.mapValues { it.value.at(bottom) },
            tabHeaders = source.tabHeaders.mapValues { it.value.at(bottom) },
            upgradeList = source.upgradeList?.at(bottom),
            slots = source.slots.map {
                it.copy(box = it.box.at(bottom), look = it.look.at(bottom), button = it.button?.at(bottom))
            },
            adButtons = source.adButtons.mapValues { (_, t) ->
                t.at(if (t.box.center.y < source.screenHeight / 2) top else bottom)
            },
            storeAd = source.storeAd?.let { store ->
                // Both targets scroll together. Runtime matching adds the same offset to the pair.
                val area = store.area.at(Anchor.RELATIVE)
                val offer = store.offer.at(top)
                val video = store.video.at(top)
                val pair = offer.box.union(video.box)
                require(pair.height <= area.height)
                val dy = 0.coerceIn(area.top - pair.top, area.bottom - pair.bottom)
                store.copy(tab = store.tab.at(bottom), battleTab = store.battleTab.at(bottom),
                    area = area, offer = offer.shifted(dy), video = video.shifted(dy),
                    claim = store.claim?.at(top)?.shifted(dy), gemBalance = store.gemBalance?.at(top))
            },
            cards = source.cards?.let { layout ->
                layout.copy(tab = layout.tab.at(bottom), battleTab = layout.battleTab.at(bottom),
                    area = layout.area.at(Anchor.RELATIVE), countBox = layout.countBox.at(top),
                    activeTitles = layout.activeTitles.map { it.at(top) },
                    owned = layout.owned.map { it.copy(look = it.look.at(Anchor.RELATIVE)) },
                    inventoryColumns = layout.inventoryColumns.map { it.at(Anchor.RELATIVE) },
                    tileHeight = x(layout.tileHeight), iconBottom = x(layout.iconBottom), starRow = x(layout.starRow))
            },
        ).also(PresetCodec::validate)
    }
}
