package io.github.abdelrahmanzaher74.karbona

import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.CompositionLocalProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import dagger.hilt.android.AndroidEntryPoint
import io.github.abdelrahmanzaher74.karbona.core.Language
import io.github.abdelrahmanzaher74.karbona.data.Connection
import io.github.abdelrahmanzaher74.karbona.data.PhotoFiles
import io.github.abdelrahmanzaher74.karbona.data.Sender
import io.github.abdelrahmanzaher74.karbona.ui.KarbonaNavigation
import io.github.abdelrahmanzaher74.karbona.ui.KarbonaTheme
import io.github.abdelrahmanzaher74.karbona.ui.LocalPhotos
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch
import java.util.Locale
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    @Inject lateinit var photos: PhotoFiles
    @Inject lateinit var connection: Connection
    @Inject lateinit var sender: Sender

    /** The app is Arabic until someone chooses English in it, whatever language the phone is in. */
    override fun attachBaseContext(base: Context) {
        val locale = Locale.forLanguageTag(choice(base).getString(LANGUAGE, null) ?: "ar-EG")
        super.attachBaseContext(base.createConfigurationContext(Configuration(base.resources.configuration).apply { setLocale(locale) }))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        val bars = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
        enableEdgeToEdge(bars, bars)
        super.onCreate(savedInstanceState)
        // While the app is open it does not wait for the worker: it asks the office when it comes to the front and when a network appears
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) { connection.changes.filter { it }.collect { sender.wake() } }
        }
        setContent {
            CompositionLocalProvider(LocalPhotos provides photos::bitmap) {
                KarbonaTheme { KarbonaNavigation(::changeLanguage) }
            }
        }
    }

    private fun changeLanguage(language: Language) {
        choice(this).edit().putString(LANGUAGE, if (language == Language.AR) "ar-EG" else "en").apply()
        recreate()
    }

    private fun choice(context: Context) = context.getSharedPreferences("choices", MODE_PRIVATE)

    private companion object {
        const val LANGUAGE = "language"
    }
}
