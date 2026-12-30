package io.github.abdelrahmanzaher74.karbona.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.background
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.abdelrahmanzaher74.karbona.R
import io.github.abdelrahmanzaher74.karbona.core.Problem

@Composable
fun UnsentScreen(onBack: () -> Unit, onVisit: (String) -> Unit, model: TodayViewModel = hiltViewModel()) {
    val state by model.state.collectAsStateWithLifecycle()
    state?.let { UnsentContent(it, onBack, onVisit, model::send) }
}

/** The outbox in plain words: which visits, and what of each. */
@Composable
fun UnsentContent(state: TodayState, onBack: () -> Unit, onVisit: (String) -> Unit, onSend: () -> Unit) = Screen(
    stringResource(R.string.unsent_title), onBack,
    bottom = if (state.unsent.isEmpty()) null else {
        { BigButton(stringResource(if (state.sending) R.string.sending else R.string.send_now), onSend, enabled = !state.sending) }
    },
) {
    if (state.unsent.isEmpty()) {
        Sheet(stringResource(R.string.nothing_unsent)) { Text(stringResource(R.string.nothing_unsent_text)) }
        return@Screen
    }
    Notice(
        stringResource(
            when {
                !state.online -> R.string.safe_no_network
                state.account.problem == Problem.OFFICE_ERROR -> R.string.safe_office_error
                state.account.problem != null -> R.string.safe_no_answer
                else -> R.string.safe
            },
        ),
    )
    for (row in state.visits.filter { it.id in state.unsent }) {
        val unsent = state.unsent.getValue(row.id)
        Column(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).background(Paper.white).clickable { onVisit(row.id) }) {
            Column(Modifier.padding(16.dp), Arrangement.spacedBy(4.dp)) {
                Text(row.visit.customer.name, style = MaterialTheme.typography.titleMedium)
                Label("${stringResource(R.string.visit_number, row.visit.number)} · ${row.visit.job.words[language]}")
            }
            OfficeCopy(unsent)
        }
    }
}
