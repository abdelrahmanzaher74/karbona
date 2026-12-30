package io.github.abdelrahmanzaher74.karbona.ui

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.abdelrahmanzaher74.karbona.R
import io.github.abdelrahmanzaher74.karbona.core.DemoCompany
import io.github.abdelrahmanzaher74.karbona.core.Language
import io.github.abdelrahmanzaher74.karbona.core.Problem
import io.github.abdelrahmanzaher74.karbona.core.SignInCode
import io.github.abdelrahmanzaher74.karbona.core.SyncAnswer
import io.github.abdelrahmanzaher74.karbona.core.ltr
import io.github.abdelrahmanzaher74.karbona.core.officeAddress
import io.github.abdelrahmanzaher74.karbona.data.Account
import io.github.abdelrahmanzaher74.karbona.data.HttpOffice
import io.github.abdelrahmanzaher74.karbona.data.PhoneData
import io.github.abdelrahmanzaher74.karbona.data.Sender
import io.github.abdelrahmanzaher74.karbona.data.SignInResult
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject

enum class EntryState { READY, ASKING, DONE, WRONG_CODE, TOO_MANY, NO_ANSWER, OFFICE_ERROR, SOMEONE_ELSE }

@HiltViewModel
class EntryViewModel @Inject constructor(private val data: PhoneData, private val sender: Sender, private val client: OkHttpClient) : ViewModel() {
    val state = MutableStateFlow(EntryState.READY)
    val account = data.account.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun demo(language: Language) {
        if (state.value == EntryState.ASKING) return
        state.value = EntryState.ASKING
        viewModelScope.launch {
            val demo = DemoCompany(language, LocalDate.now(), ZoneId.systemDefault())
            sender.between {
                data.start(Account(demo.technician, demo.company, server = null, token = ""), SyncAnswer(cursor = 1, visits = demo.visits(), past = demo.past()))
            }
            sender.soon()
        }
    }

    fun signIn(address: String, code: String) {
        val server = officeAddress(address) ?: return
        val clean = SignInCode.read(code) ?: return
        state.value = EntryState.ASKING
        viewModelScope.launch {
            state.value = when (val result = HttpOffice(client, server).signIn(clean)) {
                is SignInResult.Open -> {
                    val started = sender.between { data.start(Account(result.answer.technician, result.answer.company, server, result.answer.token)) }
                    if (started) sender.soon()
                    if (started) EntryState.DONE else EntryState.SOMEONE_ELSE
                }
                SignInResult.WrongCode -> EntryState.WRONG_CODE
                SignInResult.TooManyTries -> EntryState.TOO_MANY
                is SignInResult.Failed -> if (result.problem == Problem.NO_ANSWER) EntryState.NO_ANSWER else EntryState.OFFICE_ERROR
            }
        }
    }

    fun leave() {
        viewModelScope.launch {
            sender.stop()
            sender.between { data.leave() }
        }
    }
}

@Composable
fun WelcomeScreen(onSignIn: () -> Unit, onLanguage: (Language) -> Unit, model: EntryViewModel = hiltViewModel()) {
    val now = language
    WelcomeContent({ model.demo(now) }, onSignIn, onLanguage)
}

@Composable
fun WelcomeContent(onDemo: () -> Unit, onSignIn: () -> Unit, onLanguage: (Language) -> Unit) {
    val other = if (language == Language.AR) Language.EN else Language.AR
    Column(Modifier.fillMaxSize().background(Paper.copy).statusBarsPadding().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(20.dp), Arrangement.spacedBy(14.dp)) {
        QuietButton(if (other == Language.EN) "English" else "العربية", { onLanguage(other) }, Modifier.align(Alignment.End), color = Paper.ink)
        // Two pages of the book: what is written on the first one comes through on the second
        Box(Modifier.fillMaxWidth().padding(end = 14.dp, bottom = 14.dp)) {
            Box(Modifier.matchParentSize().offset(14.dp, 14.dp).background(Paper.carbon, MaterialTheme.shapes.medium))
            Column(Modifier.fillMaxWidth().background(Paper.white, MaterialTheme.shapes.medium).holesOnTop().padding(start = 20.dp, end = 20.dp, top = 28.dp, bottom = 24.dp), Arrangement.spacedBy(10.dp)) {
                Text(stringResource(R.string.app_name), color = Paper.carbon, style = MaterialTheme.typography.displaySmall)
                Text(stringResource(R.string.welcome_title), style = MaterialTheme.typography.headlineSmall)
                Text(stringResource(R.string.welcome_text))
            }
        }
        BigButton(stringResource(R.string.open_demo), onDemo)
        SideButton(stringResource(R.string.have_code), onSignIn, Modifier.fillMaxWidth())
        Text(stringResource(R.string.demo_note), style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
fun SignInScreen(onBack: () -> Unit, model: EntryViewModel = hiltViewModel()) {
    val state by model.state.collectAsStateWithLifecycle()
    val account by model.account.collectAsStateWithLifecycle()
    // Coming back with a new code: the app is already behind this screen
    LaunchedEffect(state) { if (state == EntryState.DONE) onBack() }
    key(account?.server) { SignInContent(state, account?.server.orEmpty(), onBack, model::signIn) }
}

@Composable
fun SignInContent(state: EntryState, server: String, onBack: () -> Unit, onSignIn: (String, String) -> Unit) {
    var address by rememberSaveable { mutableStateOf(server) }
    var code by rememberSaveable { mutableStateOf("") }
    val goodAddress = officeAddress(address) != null
    val asking = state == EntryState.ASKING
    Screen(
        stringResource(R.string.sign_in), onBack,
        bottom = { BigButton(stringResource(if (asking) R.string.signing_in else R.string.sign_in), { onSignIn(address, code) }, enabled = goodAddress && SignInCode.read(code) != null && !asking) },
    ) {
        Text(stringResource(R.string.sign_in_text))
        Sheet {
            Field(stringResource(R.string.office_address), address, { address = it }, type = KeyboardType.Uri, ltr = true, wrong = address.length > 6 && !goodAddress)
            Text(stringResource(if (address.length > 6 && !goodAddress) R.string.bad_address else R.string.address_hint), color = if (address.length > 6 && !goodAddress) Paper.pen else Paper.soft, style = MaterialTheme.typography.bodyMedium)
            Field(stringResource(R.string.code), code, { code = it }, type = KeyboardType.Password, ltr = true)
        }
        val problem = when (state) {
            EntryState.WRONG_CODE -> R.string.wrong_code
            EntryState.TOO_MANY -> R.string.too_many
            EntryState.NO_ANSWER -> R.string.no_answer
            EntryState.OFFICE_ERROR -> R.string.strange_answer
            EntryState.SOMEONE_ELSE -> R.string.someone_else
            else -> null
        }
        if (problem != null) Notice(stringResource(problem))
    }
}

@Composable
fun SettingsScreen(onBack: () -> Unit, onLanguage: (Language) -> Unit, today: TodayViewModel = hiltViewModel(), model: EntryViewModel = hiltViewModel()) {
    val state by today.state.collectAsStateWithLifecycle()
    state?.let { SettingsContent(it, LocalContext.current.version(), onBack, onLanguage, model::leave) }
}

private fun Context.version() = packageManager.getPackageInfo(packageName, 0).versionName.orEmpty()

@Composable
fun SettingsContent(state: TodayState, version: String, onBack: () -> Unit, onLanguage: (Language) -> Unit, onLeave: () -> Unit) {
    var sure by rememberSaveable { mutableStateOf(false) }
    val account = state.account
    val lost = !account.demo && state.unsent.isNotEmpty()
    Screen(stringResource(R.string.settings), onBack) {
        Sheet(account.technician.name) {
            Text(account.company.name)
            if (account.server != null) Text(ltr(account.server), color = Paper.soft) else Text(stringResource(R.string.demo_explained))
        }
        Sheet(stringResource(R.string.language)) {
            for (option in Language.entries) {
                val name = if (option == Language.AR) "العربية" else "English"
                if (option == language) BigButton(name, {}, icon = Icons.check) else SideButton(name, { onLanguage(option) }, Modifier.fillMaxWidth())
            }
        }
        Sheet(stringResource(if (account.demo) R.string.leave_demo else R.string.sign_out)) {
            Text(stringResource(if (account.demo) R.string.leave_demo_text else if (lost) R.string.sign_out_lost else R.string.sign_out_text), color = if (lost) Paper.pen else Paper.ink)
            if (sure || account.demo) {
                QuietButton(stringResource(if (account.demo) R.string.leave_demo else R.string.sign_out_sure), onLeave)
            } else {
                QuietButton(stringResource(R.string.sign_out), { sure = true })
            }
        }
        Label(stringResource(R.string.version, version))
    }
}
