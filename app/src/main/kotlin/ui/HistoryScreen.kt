package io.github.abdelrahmanzaher74.karbona.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.abdelrahmanzaher74.karbona.R
import io.github.abdelrahmanzaher74.karbona.core.CheckAnswer
import io.github.abdelrahmanzaher74.karbona.core.Language
import io.github.abdelrahmanzaher74.karbona.core.PastVisit
import io.github.abdelrahmanzaher74.karbona.core.VisitState
import io.github.abdelrahmanzaher74.karbona.core.dayOf
import io.github.abdelrahmanzaher74.karbona.core.dayText
import io.github.abdelrahmanzaher74.karbona.core.ltr
import io.github.abdelrahmanzaher74.karbona.data.PhoneData
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import java.time.ZoneId
import javax.inject.Inject

/** What the office sent about the past, and this technician's own finished visits, also the ones that were not sent yet. Newest first. */
fun pastVisits(data: PhoneData, customer: String): Flow<List<PastVisit>> = combine(data.past(customer), data.visitsOf(customer), data.account) { past, own, account ->
    val mine = own.filter { it.work.over }.map { PastVisit(it.visit, account?.technician?.name.orEmpty(), it.work) }
    val ids = mine.map { it.visit.id }.toSet()
    (mine + past.map { it.past }.filter { it.visit.id !in ids }).sortedByDescending { it.visit.at }
}

@HiltViewModel
class HistoryViewModel @Inject constructor(saved: SavedStateHandle, data: PhoneData) : ViewModel() {
    val past = pastVisits(data, saved.toRoute<HistoryRoute>().customer).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
}

@Composable
fun HistoryScreen(onBack: () -> Unit, model: HistoryViewModel = hiltViewModel()) {
    val past by model.past.collectAsStateWithLifecycle()
    past?.let { HistoryContent(it, ZoneId.systemDefault(), onBack) }
}

@Composable
fun HistoryContent(past: List<PastVisit>, zone: ZoneId, onBack: () -> Unit) = Screen(past.firstOrNull()?.visit?.customer?.name ?: stringResource(R.string.history), onBack) {
    if (past.isEmpty()) Text(stringResource(R.string.no_last_time), Modifier.padding(vertical = 24.dp))
    past.groupBy { it.visit.device }.forEach { (device, visits) ->
        Text(
            device?.let { listOf(it.name, it.place).filter(String::isNotBlank).joinToString(" · ") } ?: stringResource(R.string.no_device),
            Modifier.padding(top = 8.dp).semantics { heading() }, style = MaterialTheme.typography.titleLarge,
        )
        if (!device?.serial.isNullOrBlank()) Label("${stringResource(R.string.serial)} ${ltr(device.serial)}")
        visits.forEachIndexed { index, visit -> PastCard(visit, zone, openFirst = index == 0) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PastCard(past: PastVisit, zone: ZoneId, openFirst: Boolean) {
    var open by rememberSaveable(past.visit.id) { mutableStateOf(openFirst) }
    val work = past.work
    val reason = work.reason
    val language = language
    Column(Modifier.fillMaxWidth().background(Paper.white, MaterialTheme.shapes.medium).clickable { open = !open }.padding(16.dp), Arrangement.spacedBy(6.dp)) {
        FlowRow(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, itemVerticalAlignment = Alignment.CenterVertically) {
            Text(dayText(dayOf(past.visit.at, zone), language, year = true), style = MaterialTheme.typography.titleMedium)
            StateStamp(work.state)
        }
        Text("${past.visit.job.words[language]} · ${past.technician}")
        if (!open) return@Column
        val problems = past.visit.job.checks.filter { work.checks[it.id] == CheckAnswer.PROBLEM }
        if (work.state == VisitState.STOPPED && reason != null) Entry(stringResource(R.string.why_stop), listOf(reason.words[language], work.reasonNote).filter(String::isNotBlank).joinToString(". "))
        if (work.notes.isNotBlank()) Entry(stringResource(R.string.notes), work.notes)
        if (problems.isNotEmpty()) Entry(stringResource(R.string.problems), problems.joinToString("\n") { it.words[language] })
        val readings = past.visit.job.readings.filter { !work.readings[it.id].isNullOrBlank() }
        if (readings.isNotEmpty()) Entry(stringResource(R.string.readings), readings.joinToString("\n") { "${it.words[language]}: ${ltr("${work.readings[it.id]} ${it.unit}".trim())}" })
        if (work.parts.isNotEmpty()) Entry(stringResource(R.string.parts), work.parts.joinToString("\n") { "${it.name} × ${it.quantity.number()}" })
    }
}

@Composable
private fun Entry(label: String, text: String) {
    HorizontalDivider(color = Paper.line)
    Label(label)
    Written(text)
}

/** The most useful line about a past visit. */
@Composable
fun PastVisit.summary(): String {
    val language = language
    val problems = visit.job.checks.filter { work.checks[it.id] == CheckAnswer.PROBLEM }.joinToString(if (language == Language.AR) "، " else ", ") { it.words[language] }
    return listOf(work.reason?.words?.get(language).orEmpty(), work.reasonNote, work.notes, problems).firstOrNull(String::isNotBlank) ?: stringResource(R.string.all_fine, visit.job.words[language])
}
