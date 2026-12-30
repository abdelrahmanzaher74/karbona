package io.github.abdelrahmanzaher74.karbona.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.abdelrahmanzaher74.karbona.R
import io.github.abdelrahmanzaher74.karbona.core.Language

/**
 * A carbon-copy book: the white page is the technician's, the yellow one is the office's, and what a person writes comes
 * out violet. Red is the pen that marks a problem. There is only a light look, because it is read in the sun.
 */
object Paper {
    val copy = Color(0xFFFFD93B)
    val copySoft = Color(0xFFFFF3BD)
    val white = Color.White
    val ink = Color(0xFF18131F)
    val soft = Color(0xFF5A5266)
    val carbon = Color(0xFF4A2A9E)
    val pen = Color(0xFFB3123F)
    val ground = Color(0xFFEFECF3)
    val line = Color(0xFFCFC8DA)
}

private val Body = FontFamily(
    Font(R.font.alexandria_regular, FontWeight.Normal),
    Font(R.font.alexandria_medium, FontWeight.Medium),
    Font(R.font.alexandria_bold, FontWeight.Bold),
)

private val Display = FontFamily(Font(R.font.changa_semibold, FontWeight.SemiBold), Font(R.font.changa_bold, FontWeight.Bold))

private fun body(size: Int, line: Int, weight: FontWeight = FontWeight.Normal) = TextStyle(fontFamily = Body, fontWeight = weight, fontSize = size.sp, lineHeight = line.sp)
private fun display(size: Int, line: Int, weight: FontWeight = FontWeight.Bold) = TextStyle(fontFamily = Display, fontWeight = weight, fontSize = size.sp, lineHeight = line.sp)

private val Type = Typography(
    displaySmall = display(38, 46),
    headlineMedium = display(30, 38),
    headlineSmall = display(25, 32),
    titleLarge = display(21, 28),
    titleMedium = body(18, 27, FontWeight.Bold),
    bodyLarge = body(17, 27),
    bodyMedium = body(15, 24),
    bodySmall = body(14, 21),
    labelLarge = display(20, 28),
    labelMedium = display(17, 24, FontWeight.SemiBold),
    labelSmall = body(14, 20, FontWeight.Medium),
)

private val Colors = lightColorScheme(
    primary = Paper.carbon, onPrimary = Paper.white, primaryContainer = Paper.copy, onPrimaryContainer = Paper.ink,
    secondary = Paper.ink, onSecondary = Paper.white, background = Paper.ground, onBackground = Paper.ink,
    surface = Paper.white, onSurface = Paper.ink, onSurfaceVariant = Paper.soft,
    surfaceContainerLowest = Paper.white, surfaceContainerLow = Paper.white, surfaceContainer = Paper.white,
    surfaceContainerHigh = Paper.white, surfaceContainerHighest = Paper.ground,
    outline = Paper.soft, outlineVariant = Paper.line, error = Paper.pen, onError = Paper.white,
)

/** The language the screen is in now. The words of the core module need it. */
val language: Language
    @Composable get() = if (LocalConfiguration.current.locales[0].language == "ar") Language.AR else Language.EN

@Composable
fun KarbonaTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = Colors, typography = Type,
        shapes = Shapes(extraSmall = RoundedCornerShape(3.dp), small = RoundedCornerShape(3.dp), medium = RoundedCornerShape(3.dp), large = RoundedCornerShape(3.dp), extraLarge = RoundedCornerShape(3.dp)),
    ) {
        CompositionLocalProvider(LocalContentColor provides Paper.ink, content = content)
    }
}
