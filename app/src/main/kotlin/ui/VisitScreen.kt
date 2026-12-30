package io.github.abdelrahmanzaher74.karbona.ui

import android.content.ActivityNotFoundException
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.activity.result.contract.ActivityResultContracts.TakePicture
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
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
import io.github.abdelrahmanzaher74.karbona.core.CheckLine
import io.github.abdelrahmanzaher74.karbona.core.Money
import io.github.abdelrahmanzaher74.karbona.core.Part
import io.github.abdelrahmanzaher74.karbona.core.PastVisit
import io.github.abdelrahmanzaher74.karbona.core.PhotoKind
import io.github.abdelrahmanzaher74.karbona.core.Quantity
import io.github.abdelrahmanzaher74.karbona.core.StopReason
import io.github.abdelrahmanzaher74.karbona.core.VisitState
import io.github.abdelrahmanzaher74.karbona.core.Work
import io.github.abdelrahmanzaher74.karbona.core.dayOf
import io.github.abdelrahmanzaher74.karbona.core.dayText
import io.github.abdelrahmanzaher74.karbona.core.edit
import io.github.abdelrahmanzaher74.karbona.core.leave
import io.github.abdelrahmanzaher74.karbona.core.start
import io.github.abdelrahmanzaher74.karbona.core.stop
import io.github.abdelrahmanzaher74.karbona.core.timeText
import io.github.abdelrahmanzaher74.karbona.data.PhoneData
import io.github.abdelrahmanzaher74.karbona.data.PhotoFiles
import io.github.abdelrahmanzaher74.karbona.data.Sender
import io.github.abdelrahmanzaher74.karbona.data.Unsent
import io.github.abdelrahmanzaher74.karbona.data.VisitRow
import java.time.ZoneId
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** [photoProblem] is what went wrong with the last photo, and in which part of the visit. */
data class VisitScreenState(val row: VisitRow, val unsent: Unsent? = null, val last: PastVisit? = null, val photoProblem: Pair<PhotoKind, Int>? = null)

class VisitActions(
    val back: () -> Unit = {},
    val leave: () -> Unit = {},
    val start: () -> Unit = {},
    val stop: (StopReason, String) -> Unit = { _, _ -> },
    val sign: () -> Unit = {},
    val report: () -> Unit = {},
    val history: () -> Unit = {},
    val takePhoto: (PhotoKind) -> Unit = {},
    val choosePhoto: (PhotoKind) -> Unit = {},
    val removePhoto: (String) -> Unit = {},
    val edit: (Work.() -> Work) -> Unit = {},
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class VisitViewModel @Inject constructor(saved: SavedStateHandle, private val data: PhoneData, private val photos: PhotoFiles, private val sender: Sender, private val scope: CoroutineScope) : ViewModel() {
    val id = saved.toRoute<VisitRoute>().id
    private val row = data.visit(id)
    private val photoProblem = MutableStateFlow<Pair<PhotoKind, Int>?>(null)
    private val last = row.flatMapLatest { it?.let { row -> pastVisits(data, row.customer) } ?: flowOf(emptyList()) }

    val state = combine(row, data.unsent, last, photoProblem) { row, unsent, past, problem ->
        row?.let { VisitScreenState(it, unsent[id], past.lastFor(it), problem) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** The office took the visit back while it was open. */
    val gone = row.map { it == null }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    fun placeForPhoto(): Uri = photos.forCamera()

    fun change(change: Work.(now: Long) -> Work) {
        scope.launch { if (data.change(id, change)) sender.soon() }
    }

    fun keepPhoto(kind: PhotoKind, uri: Uri) {
        scope.launch {
            val name = photos.keep(uri)
            val added = name != null && data.addPhoto(id, kind, name)
            photoProblem.value = if (added) null else kind to if (name == null) R.string.bad_photo else R.string.same_photo
            if (added) sender.soon()
        }
    }

    fun removePhoto(name: String) {
        scope.launch { data.removePhoto(id, name); sender.soon() }
    }
}

/** The last time on the same device, or else the last time at this customer. */
fun List<PastVisit>.lastFor(row: VisitRow): PastVisit? {
    val before = filter { it.visit.id != row.id && it.visit.at < row.at }
    val device = row.visit.device?.id
    return before.firstOrNull { device != null && it.visit.device?.id == device } ?: before.firstOrNull()
}

@Composable
fun VisitScreen(onBack: () -> Unit, onSign: () -> Unit, onReport: () -> Unit, onHistory: (String) -> Unit, model: VisitViewModel = hiltViewModel()) {
    val state by model.state.collectAsStateWithLifecycle()
    val gone by model.gone.collectAsStateWithLifecycle()
    LaunchedEffect(gone) { if (gone) onBack() }
    // The camera app may push this one out of memory, so what it was asked for is saved
    var kind by rememberSaveable { mutableStateOf(PhotoKind.BEFORE) }
    var place by rememberSaveable { mutableStateOf<Uri?>(null) }
    val camera = rememberLauncherForActivityResult(TakePicture()) { taken -> place?.takeIf { taken }?.let { model.keepPhoto(kind, it) } }
    val gallery = rememberLauncherForActivityResult(PickVisualMedia()) { uri -> uri?.let { model.keepPhoto(kind, it) } }
    val choose = { chosen: PhotoKind -> kind = chosen; gallery.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly)) }
    val now = state ?: return
    VisitContent(
        now, ZoneId.systemDefault(),
        VisitActions(
            back = onBack, sign = onSign, report = onReport, history = { onHistory(now.row.customer) },
            leave = { model.change { leave(it) } }, start = { model.change { start(it) } }, stop = { reason, note -> model.change { stop(reason, note, it) } },
            takePhoto = {
                kind = it
                val new = model.placeForPhoto()
                place = new
                try { camera.launch(new) } catch (_: ActivityNotFoundException) { choose(it) }
            },
            choosePhoto = choose, removePhoto = model::removePhoto, edit = { change -> model.change { edit(change) } },
        ),
    )
}

@Composable
fun VisitContent(state: VisitScreenState, zone: ZoneId, actions: VisitActions) {
    val visit = state.row.visit
    val work = state.row.work
    var stopping by rememberSaveable { mutableStateOf(false) }
    if (stopping) return StopContent({ stopping = false }) { reason, note -> stopping = false; actions.stop(reason, note) }
    Screen(
        stringResource(R.string.visit_number, visit.number), actions.back,
        actions = { StateStamp(work.state, Modifier.padding(end = 12.dp)) },
        bottom = {
            when (work.state) {
                VisitState.NEW -> {
                    BigButton(stringResource(R.string.on_my_way), actions.leave)
                    TwoChoices { QuietButton(stringResource(R.string.start_now), actions.start, color = Paper.carbon); QuietButton(stringResource(R.string.cannot_do), { stopping = true }) }
                }
                VisitState.ON_THE_WAY -> {
                    BigButton(stringResource(R.string.arrived), actions.start)
                    QuietButton(stringResource(R.string.cannot_do), { stopping = true })
                }
                VisitState.WORKING -> {
                    BigButton(stringResource(R.string.to_sign), actions.sign)
                    QuietButton(stringResource(R.string.cannot_finish), { stopping = true })
                }
                VisitState.STOPPED -> {
                    BigButton(stringResource(R.string.go_on), actions.start)
                    QuietButton(stringResource(R.string.open_report), actions.report, color = Paper.carbon)
                }
                VisitState.DONE -> BigButton(stringResource(R.string.open_report), actions.report, icon = Icons.share)
            }
        },
    ) {
        if (state.unsent != null) OfficeCopy(state.unsent)
        if (state.row.away) Notice(stringResource(R.string.taken_away))
        Sheet {
            Text(visit.customer.name, style = MaterialTheme.typography.titleLarge)
            Text(listOfNotNull(visit.job.words[language], visit.device?.name, visit.device?.place).filter(String::isNotBlank).joinToString(" · "))
            Text("${dayText(dayOf(visit.at, zone), language)}  ${timeText(visit.at, zone, language)}")
            if (visit.customer.address.isNotBlank()) Text(visit.customer.address, color = Paper.soft)
            CustomerButtons(state.row)
            if (visit.note.isNotBlank()) {
                HorizontalDivider(color = Paper.line)
                Label(stringResource(R.string.office_says))
                Text(visit.note, style = MaterialTheme.typography.bodyLarge)
            }
        }
        val reason = work.reason
        if (work.state == VisitState.STOPPED && reason != null) {
            Notice(reason.words[language]) { if (work.reasonNote.isNotBlank()) Text(work.reasonNote) }
        }
        LastTime(state.last, zone, actions.history)
        if (work.state == VisitState.WORKING) {
            Checks(state.row, actions.edit)
            for (kind in PhotoKind.entries) Photos(kind, work, state.photoProblem?.takeIf { it.first == kind }?.second, actions)
            Readings(state.row, actions.edit)
            Parts(work, actions.edit)
            Sheet(stringResource(R.string.notes)) {
                SavedField(stringResource(R.string.notes_label), work.notes, { text -> actions.edit { copy(notes = text) } }, lines = 3)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TwoChoices(content: @Composable RowScope.() -> Unit) = FlowRow(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) { content() }

/** What a technician asks first on the phone: who was here before me, and what did they do? */
@Composable
private fun LastTime(last: PastVisit?, zone: ZoneId, onHistory: () -> Unit) = Column(
    Modifier.fillMaxWidth().background(Paper.white, MaterialTheme.shapes.medium).clickable(role = Role.Button, onClick = onHistory).padding(16.dp), Arrangement.spacedBy(4.dp),
) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Icon(Icons.history, null)
        Text(stringResource(if (last == null) R.string.no_last_time else R.string.last_time), style = MaterialTheme.typography.titleLarge)
    }
    if (last == null) return@Column
    Label("${dayText(dayOf(last.visit.at, zone), language, year = true)} · ${last.technician}")
    Text(last.summary(), maxLines = 3)
    Text(stringResource(R.string.whole_history), color = Paper.carbon, style = MaterialTheme.typography.labelMedium)
}

@Composable
private fun Checks(row: VisitRow, edit: (Work.() -> Work) -> Unit) = Sheet(stringResource(R.string.checklist)) {
    row.visit.job.checks.forEachIndexed { index, line ->
        if (index > 0) HorizontalDivider(color = Paper.line)
        val answer = row.work.checks[line.id]
        val choose = { chosen: CheckAnswer -> edit { copy(checks = if (answer == chosen) checks - line.id else checks + (line.id to chosen)) } }
        // Large letters need the whole width for the words
        if (LocalDensity.current.fontScale > 1.25f) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(line.words[language], style = MaterialTheme.typography.bodyLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Answers(line, answer, choose) }
            }
        } else {
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                Text(line.words[language], Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                Answers(line, answer, choose)
            }
        }
    }
}

@Composable
private fun Answers(line: CheckLine, answer: CheckAnswer?, choose: (CheckAnswer) -> Unit) {
    for (option in CheckAnswer.entries) {
        val on = option == answer
        val ink = if (option == CheckAnswer.OK) Paper.carbon else Paper.pen
        val name = "${line.words[language]}: ${option.words[language]}"
        Box(
            Modifier.heightIn(min = 52.dp).background(if (on) ink else Paper.white, MaterialTheme.shapes.small).border(2.dp, if (on) ink else Paper.line, MaterialTheme.shapes.small)
                .toggleable(on, role = Role.Checkbox) { choose(option) }.semantics { contentDescription = name }.padding(horizontal = 14.dp),
            Alignment.Center,
        ) { Text(option.words[language], color = if (on) Paper.white else Paper.ink, style = MaterialTheme.typography.labelMedium) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Photos(kind: PhotoKind, work: Work, @StringRes problem: Int?, actions: VisitActions) = Sheet(kind.words[language]) {
    val photos = work.photos.filter { it.kind == kind }
    if (photos.isNotEmpty()) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            photos.forEachIndexed { index, photo ->
                Box {
                    Picture(photo.file, "${kind.words[language]} ${index + 1}", Modifier.size(132.dp, 99.dp))
                    IconButton({ actions.removePhoto(photo.file) }, Modifier.align(Alignment.TopEnd).padding(4.dp).size(48.dp).background(Paper.white.copy(alpha = 0.9f), MaterialTheme.shapes.small)) {
                        Icon(Icons.close, stringResource(R.string.remove_photo, index + 1), tint = Paper.pen)
                    }
                }
            }
        }
    }
    problem?.let { Text(stringResource(it), color = Paper.pen) }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SideButton(stringResource(if (kind == PhotoKind.BEFORE) R.string.take_before else R.string.take_after), { actions.takePhoto(kind) }, icon = Icons.camera)
        SideButton(stringResource(R.string.from_gallery), { actions.choosePhoto(kind) }, icon = Icons.picture)
    }
}

@Composable
private fun Readings(row: VisitRow, edit: (Work.() -> Work) -> Unit) {
    val lines = row.visit.job.readings
    if (lines.isEmpty()) return
    Sheet(stringResource(R.string.readings)) {
        for (line in lines) {
            SavedField(line.words[language], row.work.readings[line.id].orEmpty(), { text -> edit { copy(readings = readings + (line.id to text.trim())) } }, number = true, unit = line.unit)
        }
    }
}

@Composable
private fun Parts(work: Work, edit: (Work.() -> Work) -> Unit) = Sheet(stringResource(R.string.parts_and_price)) {
    var adding by rememberSaveable { mutableStateOf(false) }
    for (part in work.parts) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Written(part.name)
                Label("${part.quantity.number()} × ${part.price.number()} = ${part.total.text(language)}")
            }
            IconButton({ edit { copy(parts = parts.filterNot { it.id == part.id }) } }, Modifier.size(52.dp)) { Icon(Icons.close, stringResource(R.string.remove_part, part.name), tint = Paper.pen) }
        }
        HorizontalDivider(color = Paper.line)
    }
    if (adding) {
        NewPart(onCancel = { adding = false }) { part -> adding = false; edit { copy(parts = parts + part) } }
    } else {
        SideButton(stringResource(R.string.add_part), { adding = true }, icon = Icons.plus)
    }
    MoneyField(stringResource(R.string.labour), work.labour) { amount -> edit { copy(labour = amount) } }
    if (work.total > Money.ZERO) TotalLine(stringResource(R.string.total), work.total)
}

@Composable
fun TotalLine(label: String, amount: Money, color: Color = Paper.carbon) = Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
    Text(label, style = MaterialTheme.typography.titleMedium)
    Text(amount.text(language), color = color, style = MaterialTheme.typography.headlineSmall)
}

@Composable
private fun MoneyField(label: String, saved: Money, onSave: (Money) -> Unit) =
    SavedField(
        label, saved.takeIf { it > Money.ZERO }?.number().orEmpty(), { text -> (if (text.isBlank()) Money.ZERO else Money.parse(text))?.let(onSave) },
        number = true, unit = stringResource(R.string.pounds), right = { it.isBlank() || Money.parse(it) != null },
    )

@Composable
private fun NewPart(onCancel: () -> Unit, onAdd: (Part) -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    var count by rememberSaveable { mutableStateOf("1") }
    var price by rememberSaveable { mutableStateOf("") }
    val quantity = Quantity.parse(count)
    val amount = Money.parse(price)
    Field(stringResource(R.string.part_name), name, { name = it })
    // Side by side, unless the letters are so large that half a line is too short
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp),
        maxItemsInEachRow = if (LocalDensity.current.fontScale > 1.3f) 1 else 2,
    ) {
        Field(stringResource(R.string.part_count), count, { count = it }, Modifier.weight(1f), number = true, wrong = count.isNotEmpty() && quantity == null)
        Field(stringResource(R.string.part_price), price, { price = it }, Modifier.weight(1f), number = true, wrong = price.isNotEmpty() && amount == null)
    }
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        SideButton(
            stringResource(R.string.add), { if (quantity != null && amount != null) onAdd(Part(UUID.randomUUID().toString(), name.trim(), quantity, amount)) },
            icon = Icons.check, enabled = name.isNotBlank() && quantity != null && amount != null,
        )
        QuietButton(stringResource(R.string.cancel), onCancel)
    }
    HorizontalDivider(color = Paper.line)
}

/** A whole screen instead of a small window, because it is used with dirty hands and in the sun. */
@Composable
private fun StopContent(onClose: () -> Unit, onStop: (StopReason, String) -> Unit) {
    var reason by rememberSaveable { mutableStateOf<StopReason?>(null) }
    var note by rememberSaveable { mutableStateOf("") }
    BackHandler(onBack = onClose)
    Screen(
        stringResource(R.string.why_stop), onClose,
        bottom = { BigButton(stringResource(R.string.stop_save), { reason?.let { onStop(it, note) } }, enabled = reason != null) },
    ) {
        Column(Modifier.selectableGroup(), Arrangement.spacedBy(8.dp)) {
            for (option in StopReason.entries) {
                val on = option == reason
                Box(
                    Modifier.fillMaxWidth().heightIn(min = 60.dp)
                        .background(if (on) Paper.pen else Paper.white, MaterialTheme.shapes.small)
                        .border(2.dp, if (on) Paper.pen else Paper.line, MaterialTheme.shapes.small)
                        .selectable(on, role = Role.RadioButton) { reason = option }.padding(horizontal = 16.dp, vertical = 8.dp),
                    Alignment.CenterStart,
                ) { Text(option.words[language], color = if (on) Paper.white else Paper.ink, style = MaterialTheme.typography.bodyLarge) }
            }
        }
        Sheet { Field(stringResource(R.string.stop_note), note, { note = it }, lines = 2) }
    }
}
