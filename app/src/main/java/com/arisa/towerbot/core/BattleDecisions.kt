package com.arisa.towerbot.core

internal fun verifiedStoreReward(before: Int, after: Int?) =
    before >= 0 && after != null && after.toLong() - before == 20L

internal enum class StoreAction { SCROLL, WAIT, CLAIM, VIDEO }

internal fun StoreAdLayout.action(frame: Frame, dy: Int, threshold: Double): StoreAction {
    val button = video.shifted(dy)
    if (button.box.bottom > area.bottom) return StoreAction.SCROLL
    // Recheck the free card in this frame. A stale scroll offset must never authorize a tap.
    val card = offer.shifted(dy)
    val visible = area.clampTo(frame.width, frame.height)
    val pair = card.box.union(button.box)
    if (visible.union(pair) != visible || button.box.center.x !in card.box.left until card.box.right) {
        return StoreAction.WAIT
    }
    if (card.distance(frame) > 0.13 || card.similarity(frame) < 0.88) return StoreAction.WAIT
    fun matches(t: Template) = t.distance(frame) <= threshold && t.similarity(frame) >= 0.85
    val text = claim?.shifted(dy)
    return when {
        text != null && text.box.left >= button.box.left && text.box.right <= button.box.right &&
            text.box.top >= button.box.top && text.box.bottom <= button.box.bottom && matches(text) -> StoreAction.CLAIM
        matches(button) -> StoreAction.VIDEO
        else -> StoreAction.WAIT
    }
}

internal fun shouldReturnHome(sameTier: Boolean, checkStore: Boolean, prepareCards: Boolean) =
    !sameTier || checkStore || prepareCards
