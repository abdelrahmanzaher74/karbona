package io.github.abdelrahmanzaher74.karbona.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/** The few icons of the app, drawn with one thick line so they can be seen in the sun. */
object Icons {
    /** Points to where the screen came from, so it turns around in Arabic. */
    val back = icon("M15,5l-7,7l7,7", turns = true)
    val phone = icon("M6,3.5h3l1.8,4.6l-2.3,1.6c1.1,2.4 3.2,4.5 5.7,5.7l1.6,-2.3l4.6,1.8v3c0,1.4 -1.2,2.6 -2.6,2.5C10.300,19.8 4.2,13.700 3.6,6.1C3.5,4.7 4.600,3.500 6,3.500z")
    val map = icon("M12,21.5c-4.300,-4.600 -6.500,-8.300 -6.500,-11.500a6.500,6.500 0,0 1,13 0c0,3.200 -2.200,6.900 -6.500,11.500zM12,7.700a2.400,2.400 0,1 0,0.010 0z")
    val camera = icon("M3.500,7.500h4l1.600,-2.500h5.800l1.600,2.500h4v12h-17zM12,9.700a3.500,3.500 0,1 0,0.010 0z")
    val picture = icon("M4,5h16v14h-16zM4.500,16.500l4.500,-4.500l3.500,3.500l2.500,-2.500l4.500,4.500M15.500,8.500h0.010")
    val plus = icon("M12,5v14M5,12h14")
    val check = icon("M4.500,12.500l5,5l10,-11")
    val close = icon("M6,6l12,12M18,6l-12,12")
    val share = icon("M12,15v-11M7.500,8l4.500,-4.500l4.500,4.500M5,13v7h14v-7")
    val history = icon("M12,4a8,8 0,1 1,-7.500 5.200M4,4.500v5h5M12,8v4.500l3,2")
    val settings = icon("M4,7h9M17,7h3M15,5v4M4,17h3M11,17h9M9,15v4")
    val sent = icon("M3,12.500l4,4l8,-9M11,15.500l1.500,1l8,-9")

    private fun icon(path: String, turns: Boolean = false) = ImageVector.Builder(defaultWidth = 28.dp, defaultHeight = 28.dp, viewportWidth = 24f, viewportHeight = 24f, autoMirror = turns)
        .addPath(addPathNodes(path), stroke = SolidColor(Color.Black), strokeLineWidth = 2.2f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
        .build()
}
