package io.github.abdelrahmanzaher74.karbona.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.abdelrahmanzaher74.karbona.R
import io.github.abdelrahmanzaher74.karbona.core.Problem
import io.github.abdelrahmanzaher74.karbona.core.VisitState
import io.github.abdelrahmanzaher74.karbona.core.dayOf
import io.github.abdelrahmanzaher74.karbona.core.dayText
import io.github.abdelrahmanzaher74.karbona.core.timeText
import io.github.abdelrahmanzaher74.karbona.data.Account
import io.github.abdelrahmanzaher74.karbona.data.Connection
import io.github.abdelrahmanzaher74.karbona.data.PhoneData
import io.github.abdelrahmanzaher74.karbona.data.Sender
import io.github.abdelrahmanzaher74.karbona.data.Unsent
import io.github.abdelrahmanzaher74.karbona.data.VisitRow
import io.github.abdelrahmanzaher74.karbona.data.byDay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject

data class TodayState(
    val account: Account,
    val visits: List<VisitRow>,
    val unsent: Map<String, Unsent> = emptyMap(),
    val online: Boolean = true,
    val sending: Boolean = false,
)

@HiltViewModel
class TodayViewModel @Inject constructor(data: PhoneData, connection: Connection, private val sender: Sender) : ViewModel() {
    val state = combine(data.account, data.visits, data.unsent, connection.changes, sender.sending) { account, visits, unsent, online, sending ->
        account?.let { TodayState(it, visits, unsent, online, sending) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun send() = sender.soon()
}

@Composable
fun TodayScreen(onVisit: (String) -> Unit, onUnsent: () -> Unit, onSettings: () -> Unit, onNewCode: () -> Unit, model: TodayViewModel = hiltViewModel()) {
    val state by model.state.collectAsStateWithLifecycle()
    var today by remember { mutableStateOf(LocalDate.now()) }
    // The day can change while the phone is in a pocket
    LifecycleResumeEffect(Unit) {
        today = LocalDate.now()
        onPauseOrDispose { }
    }
    state?.let { TodayContent(it, today, ZoneId.systemDefault(), onVisit, onUnsent, onSettings, onNewCode) }
}

@Composable
fun TodayContent(state: TodayState, today: LocalDate, zone: ZoneId, onVisit: (String) -> Unit, onUnsent: () -> Unit, onSettings: () -> Unit, onNewCode: () -> Unit) {
    val days = state.visits.byDay(
        today.atStartOfDay(zone).toInstant().toEpochMilli(), today.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli(),
    )
    // The colours go to the edge of the glass, the words stay clear of the bars and the camera hole
    val sides = WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)
    Column(Modifier.fillMaxSize().background(Paper.ground)) {
        Row(Modifier.fillMaxWidth().background(Paper.copy).statusBarsPadding().windowInsetsPadding(sides).padding(start = 20.dp, end = 8.dp, top = 6.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.today), Modifier.semantics { heading() }, style = MaterialTheme.typography.displaySmall)
                Text(dayText(today, language), style = MaterialTheme.typography.bodyLarge)
                Text(
                    if (state.account.demo) stringResource(R.string.demo_company, state.account.technician.name) else state.account.technician.name,
                    style = MaterialTheme.typography.labelSmall,
                )
            }
            IconButton(onSettings, Modifier.size(56.dp)) { Icon(Icons.settings, stringResource(R.string.settings)) }
        }
        SendingLine(state, zone, today, sides, onUnsent, onNewCode)
        LazyColumn(Modifier.fillMaxSize().navigationBarsPadding().windowInsetsPadding(sides), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            section(days.late, R.string.late, zone, state, onVisit, withDay = true)
            if (days.today.isEmpty()) {
                item { Text(stringResource(R.string.no_visits), Modifier.padding(vertical = 24.dp), style = MaterialTheme.typography.bodyLarge) }
            }
            section(days.today, null, zone, state, onVisit, withDay = false)
            section(days.coming, R.string.coming, zone, state, onVisit, withDay = true)
        }
    }
}

private fun LazyListScope.section(visits: List<VisitRow>, title: Int?, zone: ZoneId, state: TodayState, onVisit: (String) -> Unit, withDay: Boolean) {
    if (visits.isEmpty()) return
    if (title != null) item(title) { Text(stringResource(title), Modifier.padding(top = 8.dp).semantics { heading() }, style = MaterialTheme.typography.titleLarge) }
    items(visits, { it.id }) { row -> VisitCard(row, state.unsent[row.id], zone, withDay) { onVisit(row.id) } }
}

/** Always there, so nobody has to guess whether the office has the work. */
@Composable
private fun SendingLine(state: TodayState, zone: ZoneId, today: LocalDate, sides: WindowInsets, onUnsent: () -> Unit, onNewCode: () -> Unit) {
    val signedOut = state.account.problem == Problem.SIGNED_OUT
    val waiting = state.unsent.isNotEmpty()
    val photos = state.unsent.values.sumOf { it.photos }
    val text = when {
        signedOut -> stringResource(R.string.signed_out)
        waiting -> stringResource(R.string.not_sent, joined(listOfNotNull(plural(R.plurals.visits, state.unsent.size), plural(R.plurals.photos, photos).takeIf { photos > 0 })))
        state.account.sentAt == null -> stringResource(if (state.online) R.string.connecting else R.string.no_network)
        else -> {
            val day = dayOf(state.account.sentAt, zone)
            val time = timeText(state.account.sentAt, zone, language)
            stringResource(R.string.all_sent, if (day == today) time else "${dayText(day, language)} $time")
        }
    }
    val detail = when {
        signedOut -> stringResource(R.string.new_code)
        !waiting -> null
        state.sending -> stringResource(R.string.sending)
        !state.online -> stringResource(R.string.waits_for_network)
        state.account.problem != null -> stringResource(R.string.office_not_answering)
        else -> null
    }
    val dark = signedOut || waiting
    Row(
        Modifier.fillMaxWidth().background(if (dark) Paper.ink else Paper.white)
            .clickable(role = Role.Button, onClick = if (signedOut) onNewCode else onUnsent)
            .windowInsetsPadding(sides).heightIn(min = 52.dp).padding(horizontal = 20.dp, vertical = 10.dp),
        Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
    ) {
        if (!dark && state.account.sentAt != null) Icon(Icons.sent, null, tint = Paper.carbon)
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(text, color = if (dark) Paper.white else Paper.ink, style = if (dark) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyMedium)
            detail?.let { Text(it, color = if (dark) Paper.copy else Paper.soft, style = MaterialTheme.typography.bodyMedium) }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VisitCard(row: VisitRow, unsent: Unsent?, zone: ZoneId, withDay: Boolean, onOpen: () -> Unit) {
    val visit = row.visit
    val sentBefore = unsent == null && row.revision > 0
    Column(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).background(Paper.white).then(if (sentBefore) Modifier.tornBottom() else Modifier).clickable(onClick = onOpen)) {
        Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 14.dp), Arrangement.spacedBy(4.dp)) {
            FlowRow(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, itemVerticalAlignment = Alignment.CenterVertically) {
                val time = timeText(visit.at, zone, language)
                Text(if (withDay) "${dayText(dayOf(visit.at, zone), language)}  $time" else time, style = if (withDay) MaterialTheme.typography.titleLarge else MaterialTheme.typography.headlineMedium)
                StateStamp(row.work.state)
            }
            Text(visit.customer.name, style = MaterialTheme.typography.titleMedium)
            Text(listOfNotNull(visit.job.words[language], visit.device?.name).joinToString(" · "), style = MaterialTheme.typography.bodyLarge)
            if (visit.customer.address.isNotBlank()) Text(visit.customer.address, color = Paper.soft, style = MaterialTheme.typography.bodyMedium)
            if (!row.work.over) CustomerButtons(row, Modifier.padding(top = 8.dp))
        }
        if (unsent != null) OfficeCopy(unsent)
    }
}

@Composable
fun StateStamp(state: VisitState, modifier: Modifier = Modifier) = when (state) {
    VisitState.NEW -> Unit
    VisitState.ON_THE_WAY, VisitState.WORKING -> Stamp(state.words[language], Paper.ink, modifier, filled = true)
    VisitState.DONE -> Stamp(state.words[language], Paper.carbon, modifier)
    VisitState.STOPPED -> Stamp(state.words[language], Paper.pen, modifier)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CustomerButtons(row: VisitRow, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val customer = row.visit.customer
    FlowRow(modifier, Arrangement.spacedBy(10.dp), Arrangement.spacedBy(8.dp)) {
        if (customer.phone.isNotBlank()) SideButton(stringResource(R.string.call), { context.open(Intent.ACTION_DIAL, Uri.fromParts("tel", customer.phone, null)) }, icon = Icons.phone)
        if (customer.address.isNotBlank()) SideButton(stringResource(R.string.map), { context.open(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=${Uri.encode(customer.address)}")) }, icon = Icons.map)
    }
}

private fun Context.open(action: String, uri: Uri) = try {
    startActivity(Intent(action, uri))
} catch (_: ActivityNotFoundException) {
    Toast.makeText(this, R.string.no_app, Toast.LENGTH_LONG).show()
}
