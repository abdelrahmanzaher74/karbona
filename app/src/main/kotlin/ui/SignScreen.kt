package io.github.abdelrahmanzaher74.karbona.ui

import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.Canvas as BitmapCanvas
import android.graphics.Path as BitmapPath
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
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
import io.github.abdelrahmanzaher74.karbona.core.Forgotten
import io.github.abdelrahmanzaher74.karbona.core.Money
import io.github.abdelrahmanzaher74.karbona.core.VisitState
import io.github.abdelrahmanzaher74.karbona.core.forgotten
import io.github.abdelrahmanzaher74.karbona.data.PhoneData
import io.github.abdelrahmanzaher74.karbona.data.PhotoFiles
import io.github.abdelrahmanzaher74.karbona.data.Sender
import io.github.abdelrahmanzaher74.karbona.data.VisitRow
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** What the customer drew, in parts of the pad's width and height. */
class Drawing(val lines: SnapshotStateList<List<Offset>> = mutableStateListOf()) {
    /** A single touch is not a signature. */
    val enough get() = lines.sumOf { it.size } >= 8

    fun bitmap(): Bitmap {
        val bitmap = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Paper.carbon.toArgb()
            style = Paint.Style.STROKE
            strokeWidth = 7f
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        val canvas = BitmapCanvas(bitmap)
        for (line in lines) {
            val path = BitmapPath()
            line.forEachIndexed { index, point -> if (index == 0) path.moveTo(point.x * WIDTH, point.y * HEIGHT) else path.lineTo(point.x * WIDTH, point.y * HEIGHT) }
            canvas.drawPath(path, paint)
        }
        return bitmap
    }

    private companion object {
        const val WIDTH = 900
        const val HEIGHT = 450
    }
}

@HiltViewModel
class SignViewModel @Inject constructor(saved: SavedStateHandle, private val data: PhoneData, private val photos: PhotoFiles, private val sender: Sender, private val scope: CoroutineScope) : ViewModel() {
    private val id = saved.toRoute<SignRoute>().id
    val row = data.visit(id).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun finish(collected: Money, signer: String, drawing: Bitmap?, unsigned: String) {
        scope.launch {
            val file = drawing?.let { photos.keepSignature(it) }
            if (data.finish(id, collected, signer, file, unsigned)) sender.soon()
        }
    }
}

@Composable
fun SignScreen(onBack: () -> Unit, onDone: () -> Unit, model: SignViewModel = hiltViewModel()) {
    val row by model.row.collectAsStateWithLifecycle()
    val now = row ?: return
    // The report opens when the visit really is saved as done, not when the button is pressed
    LaunchedEffect(now.work.state) { if (now.work.state == VisitState.DONE) onDone() }
    if (now.work.state == VisitState.WORKING) SignContent(now, remember { Drawing() }, onBack, model::finish)
}

@Composable
fun SignContent(row: VisitRow, drawing: Drawing, onBack: () -> Unit, onFinish: (collected: Money, signer: String, drawing: Bitmap?, unsigned: String) -> Unit) {
    val work = row.work
    var paid by rememberSaveable { mutableStateOf(work.collected.takeIf { it > Money.ZERO }?.number().orEmpty()) }
    var signer by rememberSaveable { mutableStateOf(row.visit.customer.name) }
    var without by rememberSaveable { mutableStateOf(false) }
    var why by rememberSaveable { mutableStateOf("") }
    val collected = if (paid.isBlank()) Money.ZERO else Money.parse(paid)
    val ready = collected != null && if (without) why.isNotBlank() else drawing.enough && signer.isNotBlank()

    Screen(
        stringResource(R.string.sign_title), onBack,
        bottom = {
            BigButton(stringResource(R.string.sign_done), { onFinish(collected ?: Money.ZERO, signer, if (without) null else drawing.bitmap(), why) }, enabled = ready, icon = Icons.check)
        },
    ) {
        val forgotten = work.forgotten(row.visit.job)
        if (forgotten.isNotEmpty()) {
            Notice(stringResource(R.string.before_signing)) {
                forgotten.forEach { Text("• " + stringResource(it.text)) }
            }
        }
        Sheet(stringResource(R.string.payment)) {
            TotalLine(stringResource(R.string.total), work.total)
            Field(stringResource(R.string.collected), paid, { paid = it }, number = true, unit = stringResource(R.string.pounds), wrong = collected == null)
            if (work.total > Money.ZERO && collected != work.total) QuietButton(stringResource(R.string.paid_all), { paid = work.total.number() }, color = Paper.carbon)
            if (collected != null && work.total > collected && collected > Money.ZERO) TotalLine(stringResource(R.string.still_to_pay), work.total - collected, Paper.pen)
        }
        Sheet(stringResource(R.string.signature)) {
            if (without) {
                Field(stringResource(R.string.why_unsigned), why, { why = it }, lines = 2)
                QuietButton(stringResource(R.string.will_sign), { without = false }, color = Paper.carbon)
            } else {
                Field(stringResource(R.string.signer), signer, { signer = it })
                SignaturePad(drawing)
                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                    QuietButton(stringResource(R.string.clear), { drawing.lines.clear() })
                    QuietButton(stringResource(R.string.will_not_sign), { without = true }, color = Paper.ink)
                }
            }
        }
    }
}

private val Forgotten.text get() = when (this) {
    Forgotten.CHECKS -> R.string.forgot_checks
    Forgotten.BEFORE_PHOTO -> R.string.forgot_before
    Forgotten.AFTER_PHOTO -> R.string.forgot_after
    Forgotten.PRICE -> R.string.forgot_price
}

@Composable
private fun SignaturePad(drawing: Drawing) {
    val name = stringResource(R.string.sign_here)
    Box(Modifier.fillMaxWidth().height(200.dp).background(Paper.white).border(2.dp, Paper.soft, MaterialTheme.shapes.small).clipToBounds().testTag("signature").semantics { contentDescription = name }) {
        if (drawing.lines.isEmpty()) Text(name, Modifier.align(Alignment.Center), color = Paper.soft, style = MaterialTheme.typography.titleLarge)
        Canvas(
            Modifier.matchParentSize().pointerInput(drawing) {
                fun part(point: Offset) = Offset((point.x / size.width).coerceIn(0f, 1f), (point.y / size.height).coerceIn(0f, 1f))
                awaitEachGesture {
                    val down = awaitFirstDown()
                    down.consume() // or the page would scroll under the finger
                    drawing.lines += listOf(part(down.position))
                    while (true) {
                        val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) break
                        drawing.lines[drawing.lines.lastIndex] = drawing.lines.last() + change.historical.map { part(it.position) } + part(change.position)
                        change.consume()
                    }
                }
            },
        ) {
            drawLine(Paper.line, Offset(24.dp.toPx(), size.height * 0.78f), Offset(size.width - 24.dp.toPx(), size.height * 0.78f), 1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 10f)))
            for (line in drawing.lines) drawPath(line.path(size), Paper.carbon, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}

private fun List<Offset>.path(size: Size) = Path().apply {
    this@path.forEachIndexed { index, point -> if (index == 0) moveTo(point.x * size.width, point.y * size.height) else lineTo(point.x * size.width, point.y * size.height) }
}
