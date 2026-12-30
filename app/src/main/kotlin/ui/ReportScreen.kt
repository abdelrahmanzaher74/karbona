package io.github.abdelrahmanzaher74.karbona.ui

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.abdelrahmanzaher74.karbona.R
import io.github.abdelrahmanzaher74.karbona.core.Language
import io.github.abdelrahmanzaher74.karbona.core.buildReport
import io.github.abdelrahmanzaher74.karbona.data.PhoneData
import io.github.abdelrahmanzaher74.karbona.data.PhotoFiles
import io.github.abdelrahmanzaher74.karbona.data.Unsent
import io.github.abdelrahmanzaher74.karbona.report.ReportPages
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.ZoneId
import javax.inject.Inject

data class ReportState(val number: Int, val language: Language, val pages: List<Bitmap>, val unsent: Unsent? = null)

@HiltViewModel
class ReportViewModel @Inject constructor(saved: SavedStateHandle, data: PhoneData, private val photos: PhotoFiles, @ApplicationContext private val context: Context) : ViewModel() {
    private val id = saved.toRoute<ReportRoute>().id

    /** Customers read Arabic, whatever language the technician's screen is in. */
    private val language = MutableStateFlow(Language.AR)

    private val report = combine(data.account.filterNotNull(), data.visit(id).filterNotNull(), language) { account, row, language ->
        buildReport(account.company, account.technician.name, row.visit, row.work, language, ZoneId.systemDefault())
    }.distinctUntilChanged()

    private val drawn = report.map { report ->
        val pages = ReportPages(context, report) { photos.bitmap(it, ReportPages.PHOTO_DOTS) }
        report to List(pages.count) { pages.bitmap(it, 1000) }
    }.flowOn(Dispatchers.Default)

    val state = combine(drawn, data.unsent) { (report, pages), unsent -> ReportState(report.number.toInt(), report.language, pages, unsent[id]) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val files = Channel<Uri>(Channel.CONFLATED)
    val ready = files.receiveAsFlow()

    fun changeLanguage() {
        language.value = if (language.value == Language.AR) Language.EN else Language.AR
    }

    fun share() {
        viewModelScope.launch {
            val report = report.first()
            val file = withContext(Dispatchers.Default) {
                File(context.cacheDir, "reports/Karbona-${report.number}.pdf").also { file ->
                    file.parentFile?.mkdirs()
                    file.outputStream().use { ReportPages(context, report) { photos.bitmap(it, ReportPages.PHOTO_DOTS) }.write(it) }
                }
            }
            files.send(FileProvider.getUriForFile(context, "${context.packageName}.files", file))
        }
    }
}

@Composable
fun ReportScreen(onBack: () -> Unit, model: ReportViewModel = hiltViewModel()) {
    val state by model.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val title = stringResource(R.string.send_report)
    LaunchedEffect(model) {
        model.ready.collect { uri ->
            val send = Intent(Intent.ACTION_SEND).setType("application/pdf").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            send.clipData = ClipData.newRawUri(null, uri)
            context.startActivity(Intent.createChooser(send, title))
        }
    }
    ReportContent(state, onBack, model::changeLanguage, model::share)
}

@Composable
fun ReportContent(state: ReportState?, onBack: () -> Unit, onLanguage: () -> Unit, onShare: () -> Unit) = Screen(
    if (state == null) stringResource(R.string.report) else stringResource(R.string.report_number, state.number), onBack,
    actions = {
        if (state != null) QuietButton(if (state.language == Language.AR) "English" else "العربية", onLanguage, color = Paper.carbon)
    },
    bottom = {
        Text(stringResource(R.string.share_note), color = Paper.soft, style = MaterialTheme.typography.bodySmall)
        BigButton(stringResource(R.string.send_report), onShare, enabled = state != null, icon = Icons.share)
    },
) {
    if (state?.unsent != null) OfficeCopy(state.unsent)
    if (state == null) Text(stringResource(R.string.drawing_report), Modifier.padding(vertical = 24.dp))
    state?.pages?.forEachIndexed { index, page ->
        Image(page.asImageBitmap(), stringResource(R.string.report_page, index + 1, state.pages.size), Modifier.fillMaxWidth().background(Paper.white), contentScale = ContentScale.FillWidth)
    }
}
