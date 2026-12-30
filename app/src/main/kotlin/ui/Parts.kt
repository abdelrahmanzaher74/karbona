package io.github.abdelrahmanzaher74.karbona.ui

import android.graphics.Bitmap
import androidx.annotation.PluralsRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import io.github.abdelrahmanzaher74.karbona.R
import io.github.abdelrahmanzaher74.karbona.core.Language
import io.github.abdelrahmanzaher74.karbona.data.Unsent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** Reads a kept photo, with its longest side near the given number of dots. */
val LocalPhotos = staticCompositionLocalOf<(name: String, longest: Int) -> Bitmap?> { { _, _ -> null } }

@Composable
fun Screen(
    title: String,
    onBack: (() -> Unit)?,
    actions: @Composable RowScope.() -> Unit = {},
    bottom: (@Composable ColumnScope.() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(Modifier.fillMaxSize().background(Paper.ground).statusBarsPadding().windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime))) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            if (onBack != null) {
                IconButton(onBack, Modifier.size(56.dp)) { Icon(Icons.back, stringResource(R.string.back)) }
            } else {
                Spacer(Modifier.width(12.dp))
            }
            Text(title, Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.headlineSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            actions()
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 24.dp), Arrangement.spacedBy(12.dp), content = content)
        if (bottom != null) {
            Column(Modifier.fillMaxWidth().background(Paper.white).padding(horizontal = 16.dp, vertical = 10.dp), Arrangement.spacedBy(4.dp), content = bottom)
        }
    }
}

/** A white page. */
@Composable
fun Sheet(title: String? = null, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.fillMaxWidth().background(Paper.white, MaterialTheme.shapes.medium).padding(16.dp), Arrangement.spacedBy(10.dp)) {
        if (title != null) Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge)
        content()
    }
}

@Composable
fun BigButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, icon: ImageVector? = null) = Button(
    onClick, modifier.fillMaxWidth().heightIn(min = 60.dp), enabled, shape = MaterialTheme.shapes.small,
    colors = ButtonDefaults.buttonColors(disabledContainerColor = Paper.line, disabledContentColor = Paper.soft),
) { IconAndText(icon, text) }

@Composable
fun SideButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, icon: ImageVector? = null, enabled: Boolean = true) = OutlinedButton(
    onClick, modifier.heightIn(min = 54.dp), enabled, shape = MaterialTheme.shapes.small,
    colors = ButtonDefaults.outlinedButtonColors(contentColor = Paper.ink), border = BorderStroke(2.dp, if (enabled) Paper.ink else Paper.line),
    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
) { IconAndText(icon, text) }

@Composable
fun QuietButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, color: Color = Paper.pen) =
    TextButton(onClick, modifier.heightIn(min = 52.dp), shape = MaterialTheme.shapes.small, colors = ButtonDefaults.textButtonColors(contentColor = color)) {
        Text(text, style = MaterialTheme.typography.labelMedium)
    }

@Composable
private fun IconAndText(icon: ImageVector?, text: String) {
    if (icon != null) {
        Icon(icon, null, Modifier.size(24.dp))
        Spacer(Modifier.width(8.dp))
    }
    Text(text, style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center)
}

@Composable
fun Stamp(text: String, color: Color, modifier: Modifier = Modifier, filled: Boolean = false) = Text(
    text,
    modifier.then(if (filled) Modifier.background(Paper.copy, MaterialTheme.shapes.small) else Modifier.border(2.5.dp, color, MaterialTheme.shapes.small)).padding(horizontal = 10.dp, vertical = 1.dp),
    color = color, style = MaterialTheme.typography.labelMedium, maxLines = 1,
)

@Composable
fun Notice(text: String, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit = {}) =
    Column(modifier.fillMaxWidth().background(Paper.copySoft, MaterialTheme.shapes.medium).drawBehind {
        val left = if (layoutDirection == LayoutDirection.Rtl) size.width - 6.dp.toPx() else 0f
        drawRect(Paper.copy, Offset(left, 0f), Size(6.dp.toPx(), size.height))
    }.padding(horizontal = 18.dp, vertical = 12.dp), Arrangement.spacedBy(6.dp)) {
        Text(text, style = MaterialTheme.typography.bodyLarge)
        content()
    }

/** The holes between two pages of the book. They let the ground show through. */
fun Modifier.holesOnTop(): Modifier = drawWithContent {
    drawContent()
    holes(0f)
}

/** The edge that is left after a page was torn off. */
fun Modifier.tornBottom(): Modifier = drawWithContent {
    drawContent()
    holes(size.height)
}

private fun DrawScope.holes(y: Float) {
    val step = 11.dp.toPx()
    val count = (size.width / step).toInt()
    val rest = (size.width - count * step) / 2
    for (index in 0..count) drawCircle(Paper.ground, 3.dp.toPx(), Offset(rest + index * step, y))
}

/** The office's yellow page. It hangs on the visit until the office has everything. */
@Composable
fun OfficeCopy(unsent: Unsent, modifier: Modifier = Modifier) = Row(
    modifier.fillMaxWidth().background(Paper.copy).holesOnTop().padding(horizontal = 16.dp).padding(top = 12.dp, bottom = 10.dp),
) {
    Text(
        if (unsent.refused) stringResource(R.string.copy_refused) else stringResource(R.string.copy_waiting, unsent.words()),
        style = MaterialTheme.typography.labelSmall,
    )
}

/** "the text, 3 photos and the signature" */
@Composable
fun Unsent.words(): String = joined(
    listOfNotNull(
        stringResource(R.string.unsent_text).takeIf { text },
        plural(R.plurals.photos, photos).takeIf { photos > 0 },
        stringResource(R.string.unsent_signature).takeIf { signature },
    ),
)

@Composable
fun joined(parts: List<String>): String = when {
    parts.size < 2 -> parts.firstOrNull().orEmpty()
    language == Language.AR -> parts.joinToString(" و")
    else -> parts.dropLast(1).joinToString(", ") + " and " + parts.last()
}

@Composable
fun plural(@PluralsRes id: Int, count: Int) = pluralStringResource(id, count, count)

@Composable
fun Label(text: String) = Text(text, color = Paper.soft, style = MaterialTheme.typography.labelSmall)

/** Something that a person wrote. */
@Composable
fun Written(text: String, modifier: Modifier = Modifier) = Text(text, modifier, color = Paper.carbon, style = MaterialTheme.typography.bodyLarge)

/**
 * A field that saves itself. It waits for a short pause in the typing, and also saves when the screen goes away,
 * so nobody has to look for a save button.
 */
@Composable
fun SavedField(label: String, saved: String, onSave: (String) -> Unit, modifier: Modifier = Modifier, number: Boolean = false, unit: String = "", lines: Int = 1, right: (String) -> Boolean = { true }) {
    var text by rememberSaveable { mutableStateOf(saved) }
    var last by rememberSaveable { mutableStateOf(saved) }
    val save by rememberUpdatedState { if (text != last) { last = text; onSave(text) } }
    LaunchedEffect(text) { delay(400); save() }
    LifecycleResumeEffect(Unit) { onPauseOrDispose { save() } }
    Field(label, text, { text = it }, modifier, number = number, unit = unit, lines = lines, wrong = !right(text))
}

@Composable
fun Field(
    label: String, value: String, onChange: (String) -> Unit, modifier: Modifier = Modifier,
    number: Boolean = false, unit: String = "", lines: Int = 1, wrong: Boolean = false, type: KeyboardType = if (number) KeyboardType.Decimal else KeyboardType.Text, ltr: Boolean = false,
) = OutlinedTextField(
    value, onChange, modifier.fillMaxWidth(),
    textStyle = MaterialTheme.typography.bodyLarge.copy(color = Paper.carbon, textDirection = if (ltr) TextDirection.Ltr else TextDirection.Content),
    label = { Text(label, style = MaterialTheme.typography.labelSmall) },
    suffix = if (unit.isEmpty()) null else { { Text(unit, color = Paper.soft, style = MaterialTheme.typography.bodyMedium) } },
    isError = wrong, keyboardOptions = KeyboardOptions(keyboardType = type), singleLine = lines == 1, minLines = lines, maxLines = if (lines == 1) 1 else 12,
    shape = MaterialTheme.shapes.small,
    colors = OutlinedTextFieldDefaults.colors(unfocusedBorderColor = Paper.soft, focusedBorderColor = Paper.carbon, unfocusedContainerColor = Paper.white, focusedContainerColor = Paper.white),
)

@Composable
fun Picture(name: String, description: String, modifier: Modifier = Modifier, longest: Int = 480) {
    val read = LocalPhotos.current
    val bitmap by produceState<Bitmap?>(null, name) { value = withContext(Dispatchers.IO) { read(name, longest) } }
    Box(modifier.background(Paper.ground, MaterialTheme.shapes.small)) {
        bitmap?.let { Image(it.asImageBitmap(), description, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
    }
}
