package com.arisa.towerbot.android.updates

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.arisa.towerbot.R
import com.arisa.towerbot.core.updates.RevisionKind
import com.arisa.towerbot.ui.Section
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date

@Composable
internal fun RevisionPanel() {
    val context = LocalContext.current
    LaunchedEffect(context) {
        withContext(Dispatchers.IO) { RevisionMonitor.refresh(context) }
    }
    val ledger by RevisionMonitor.state.collectAsState()
    Section(stringResource(R.string.revision_title)) {
        Text(stringResource(R.string.revision_summary, ledger.game.ifEmpty { "—" }, ledger.knowledge.take(12).ifEmpty { "—" }))
        for (event in ledger.events.takeLast(5).asReversed()) {
            val message = when (event.kind) {
                RevisionKind.GAME -> stringResource(R.string.revision_game, event.previous, event.current)
                RevisionKind.KNOWLEDGE -> stringResource(R.string.revision_data, event.previous.take(8), event.current.take(8))
                RevisionKind.UNRECOGNIZED -> stringResource(R.string.revision_unknown, event.current.substringAfter('/'))
            }
            Text(DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(event.at)) +
                " · " + message, style = MaterialTheme.typography.bodySmall)
        }
    }
}
