package com.arisa.towerbot.core

import com.arisa.towerbot.core.preset.PresetCodec
import java.io.File
import org.junit.Assert.*
import org.junit.Test

class ReleaseChecksTest {
    private val tablet = File("src/main/assets/presets/ko-1200x1920.json").inputStream().use(PresetCodec::read)

    private fun render(vararg templates: Template): Frame {
        val pixels = IntArray(1200 * 1920)
        for (t in templates) {
            val b = t.box
            for (y in b.top until b.bottom) for (x in b.left until b.right) {
                val col = ((x - b.left + 1) * t.cols - 1) / b.width
                val row = ((y - b.top + 1) * t.rows - 1) / b.height
                pixels[y * 1200 + x] = t.rgb[row * t.cols + col]
            }
        }
        return ArrayFrame(1200, 1920, pixels)
    }

    @Test fun storeNeedsFreeCardAndVisibleAction() {
        val store = requireNotNull(tablet.storeAd)
        assertNotNull(store.gemBalance)
        val dy = -106
        val offer = store.offer.shifted(dy)
        val text = requireNotNull(store.claim).shifted(dy)
        val frame = render(offer, text)
        assertEquals(dy, BetweenRuns.locate(frame, store.offer, store.area))
        assertEquals(StoreAction.CLAIM, store.action(frame, dy, 0.1))
        assertEquals(StoreAction.WAIT, store.action(render(offer), dy, 0.1))
        assertEquals(StoreAction.SCROLL, store.action(frame, 0, 0.1))
        val buttonOnly = render(text)
        assertNull(BetweenRuns.locate(buttonOnly, store.offer, store.area))
        assertEquals(StoreAction.WAIT, store.action(buttonOnly, dy, 0.1))
        assertEquals(StoreAction.WAIT, store.action(render(store.video.shifted(dy)), dy, 0.1))
        val clipped = store.copy(area = store.area.copy(top = offer.box.top + 1))
        assertEquals(StoreAction.WAIT, clipped.action(frame, dy, 0.1))
        val adjacent = store.video.shifted(dy).movedTo(Box(700, 1556, 937, 1690))
        val wrongColumn = store.copy(video = adjacent.shifted(-dy))
        assertEquals(StoreAction.WAIT, wrongColumn.action(render(offer, adjacent), dy, 0.1))
        assertEquals(StoreAction.VIDEO, store.action(render(offer, store.video.shifted(dy)), dy, 0.1))
    }

    @Test fun onlyExactGemIncreaseConfirmsReward() {
        assertTrue(verifiedStoreReward(1207, 1227))
        for (value in listOf(null, 1207, 1209, 1213, 1228)) assertFalse(verifiedStoreReward(1207, value))
    }

    @Test fun distinguishesTabletTierDigitsWithoutGuessing() {
        val home = tablet.screensOf(ScreenRole.HOME).single()
        assertEquals(setOf(1, 2), home.tierDigits.keys)
        for ((tier, digit) in home.tierDigits) assertEquals(tier, home.visualTier(render(digit)))
        assertNull(home.visualTier(render()))
        val one = home.tierDigits.getValue(1)
        assertNull(home.copy(tierDigits = mapOf(1 to one, 2 to one)).visualTier(render(one)))
    }

    @Test fun welcomeNeedsTitleAndCloseIcon() {
        val popup = tablet.screensOf(ScreenRole.POPUP).single()
        fun identify(vararg templates: Template) = ScreenClassifier.classify(render(*templates), tablet.screens, 0.1, 0.6)
        assertEquals(Pt(951, 240), identify(*popup.anchors.toTypedArray())?.screen?.tap)
        popup.anchors.forEach { assertNull(identify(it)) }
    }

    @Test fun retryWithoutDetourWhenReady() {
        assertFalse(shouldReturnHome(true, false, false))
        assertTrue(shouldReturnHome(false, false, false))
        assertTrue(shouldReturnHome(true, true, false))
        assertTrue(shouldReturnHome(true, false, true))
    }

    @Test fun preservesLegacyJournalAndNewEvents() {
        val old = "08:00 Aún no hay datos para comparar: sigo en el Nivel 1 hasta tenerlos"
        assertEquals(Triple("08:00", Journal.WAIT, listOf("1")), Journal.decode(old))
        assertNull(Journal.decode("old entry"))
        assertNull(Journal.decode("|TRY"))
        for (event in Journal.entries) {
            val args = Array(event.count) { "value$it" }
            val record = requireNotNull(Journal.decode(event.line(*args)))
            assertEquals(event, record.second)
            assertEquals(args.toList(), record.third)
        }
    }
}
