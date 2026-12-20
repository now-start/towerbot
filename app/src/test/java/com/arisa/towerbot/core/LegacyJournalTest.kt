package com.arisa.towerbot.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LegacyJournalTest {
    @Test fun decodesKnownTierDecisionsWithoutChangingTime() {
        val summary = "N1 2.24K/min · N2 sin datos"
        val explore = "Pruebo el Nivel 2: aún no tiene datos suficientes. Exploro el 0 % del tiempo (tope 10 %). $summary"
        assertEquals(Triple("08:03", Journal.TRY, listOf("2")), Journal.decode("08:03 $explore"))
        assertEquals(Triple("08:04", Journal.BEST, listOf("1")), Journal.decode("08:04 Nivel 1, el que más paga. $summary"))
        for (prefix in listOf("Aún no tienes el Nivel", "⚠ No llego al Nivel")) {
            assertEquals(Triple("09:15", Journal.FALLBACK, listOf("3", "2")), Journal.decode("09:15 $prefix 3: juego el 2"))
        }
    }

    @Test fun preservesUnrecognizedLegacyTextForRawDisplay() {
        assertNull(Journal.decode("08:03 Pruebo el Nivel 2: nota personal"))
        assertNull(Journal.decode("08:04 Nivel 1, el que más paga. N1 sin datos · comentario"))
        assertNull(Journal.decode("08:04 Aún no tienes el Nivel 3: juego el 2 | nota"))
    }
}
