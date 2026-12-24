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

    @Test fun goldEventKeepsTimerAndPaidButtonsOutOfTheClaimPath() {
        val store = requireNotNull(tablet.storeAd)
        val dy = -534
        val gold = GoldStoreOffer.card.shifted(dy)
        val timer = Template(store.video.box.shifted(dy), 12, 7, intArrayOf(
        0x625934, 0x534926, 0x514725, 0x514725, 0x514725, 0x514725, 0x514725, 0x514725, 0x514725, 0x514725, 0x534926, 0x605632,
        0x4c4324, 0x1e1805, 0x1b1704, 0x1b1604, 0x1b1604, 0x1b1604, 0x1b1604, 0x1b1604, 0x1b1604, 0x1b1704, 0x1d1805, 0x443b1e,
        0x4f4626, 0x221c07, 0x464333, 0x423f2f, 0x312e1c, 0x1f1b09, 0x434031, 0x4d4b3c, 0x1b1704, 0x1c1704, 0x201a06, 0x493e1f,
        0x4d4525, 0x201a06, 0x5e5b4e, 0x737065, 0x8b8980, 0x484536, 0x545143, 0x767469, 0x9f9e96, 0x706d61, 0x1f1906, 0x463c1e,
        0x4e4525, 0x211b06, 0x292412, 0x2c2917, 0x302c1b, 0x262210, 0x302d1c, 0x403d2d, 0x383525, 0x2c2816, 0x1f1906, 0x473d1e,
        0x544a26, 0x2c2307, 0x271f05, 0x271f05, 0x282005, 0x271f05, 0x271f05, 0x271f05, 0x271f05, 0x271f05, 0x2a2107, 0x4e421f,
        0x6a5d29, 0x6c5d28, 0x665724, 0x685a27, 0x675825, 0x6b5d29, 0x685a26, 0x695b28, 0x675925, 0x6a5c28, 0x6a5b27, 0x675927,
        ))
        val waiting = render(gold, timer)
        val found = requireNotNull(store.locateOffer(waiting))
        assertEquals(40, found.amount)
        assertEquals(StoreAction.WAIT, found.layout.action(waiting, found.dy, 0.1))
        val claim = GoldStoreOffer.claim.shifted(dy)
        val ready = render(gold, claim)
        val available = requireNotNull(store.locateOffer(ready))
        assertEquals(StoreAction.CLAIM, available.layout.action(ready, available.dy, 0.1))
        assertNull(store.locateOffer(render(claim)))
        val otherColumn = claim.movedTo(claim.box.copy(left = 750, right = 864))
        assertEquals(StoreAction.WAIT, found.layout.action(render(gold, otherColumn), dy, 0.1))
        val edge = -169
        val actual = render(GoldStoreOffer.card.shifted(edge), GoldStoreOffer.claim.shifted(edge))
        val located = requireNotNull(store.locateOffer(actual))
        assertEquals(StoreAction.CLAIM, located.layout.action(actual, located.dy, 0.1))
        assertEquals(20, store.locateOffer(render(store.offer.shifted(dy)))?.amount)
        assertTrue(verifiedStoreReward(1563, 1603, 40))
        assertFalse(verifiedStoreReward(1563, 1583, 40))
        assertFalse(verifiedStoreReward(1563, 1603, 20))
        assertFalse(verifiedStoreReward(1563, 1604, 41))
    }

    @Test fun whiteRimReceiptNeedsBothKoreanLabelsAndGem() {
        fun solid(b: Box, rgb: Int) = Template(b, 1, 1, intArrayOf(rgb))
        val gem = solid(Box(465, 621, 735, 690), 0xff40ff)
        val white = solid(Box(465, 690, 735, 750), 0xffffff)
        val top = solid(Box(330, 1560, 870, 1572), 0xffffff)
        val bottom = solid(Box(330, 1722, 870, 1734), 0xffffff)
        val labels = arrayOf(StoreReceipt.forty, StoreReceipt.receive)
        val full = render(gem, white, top, bottom, *labels)
        assertTrue(StoreReceipt.isForty(full))
        assertEquals(Pt(600, 1647), StoreReceipt.button(full))
        assertNull(StoreReceipt.button(render(gem, white, top, *labels)))
        assertNull(StoreReceipt.button(render(white, top, bottom, *labels)))
        assertNull(StoreReceipt.button(render(gem, white, top, bottom, StoreReceipt.receive)))
        assertFalse(StoreReceipt.isForty(render(StoreReceipt.forty)))
    }

    @Test fun onlyExactGemIncreaseConfirmsReward() {
        assertTrue(verifiedStoreReward(1207, 1227))
        for (value in listOf(null, 1207, 1209, 1213, 1228)) assertFalse(verifiedStoreReward(1207, value))
    }

    @Test fun distinguishesTabletTierDigitsWithoutGuessing() {
        val home = tablet.screensOf(ScreenRole.HOME).single()
        assertEquals(setOf(1, 2, 3), home.tierDigits.keys)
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
