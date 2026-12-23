package com.arisa.towerbot.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.arisa.towerbot.R
import com.arisa.towerbot.core.Journal

@Composable
internal fun journalText(raw: String): String {
    val (mark, event, args) = Journal.decode(raw) ?: return raw
    val id = when (event) {
        Journal.WAIT -> R.string.journal_wait
        Journal.BEST -> R.string.journal_best
        Journal.TRY -> R.string.journal_try
        Journal.FALLBACK -> R.string.journal_fallback
        Journal.UNLOCK -> R.string.journal_unlock
        Journal.SLOTS -> R.string.journal_slots
        Journal.CARDS -> R.string.journal_cards
        Journal.RESET -> R.string.journal_reset
        Journal.PAIRS -> R.string.journal_pairs
        Journal.MISSING -> R.string.journal_missing
        Journal.TRIAL -> R.string.journal_trial
        Journal.WIN -> R.string.journal_win
        Journal.LOSS -> R.string.journal_loss
    }
    val values = args.map {
        when (it) {
            "oleadas" -> stringResource(R.string.waves)
            "CPH" -> stringResource(R.string.rate)
            "monedas/min" -> stringResource(R.string.journal_rate)
            else -> it
        }
    }
    return (mark + " " + stringResource(id, *values.toTypedArray())).trim()
}
