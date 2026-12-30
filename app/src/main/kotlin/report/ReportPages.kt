package io.github.abdelrahmanzaher74.karbona.report

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import android.text.TextUtils
import io.github.abdelrahmanzaher74.karbona.R
import io.github.abdelrahmanzaher74.karbona.core.CheckAnswer
import io.github.abdelrahmanzaher74.karbona.core.Language
import io.github.abdelrahmanzaher74.karbona.core.Line
import io.github.abdelrahmanzaher74.karbona.core.Report
import io.github.abdelrahmanzaher74.karbona.core.Section
import io.github.abdelrahmanzaher74.karbona.core.ltr
import java.io.OutputStream
import kotlin.math.max

/**
 * Draws a report on A4 pages. Android itself joins the Arabic letters and orders the words, so the PDF holds real text.
 * The screen shows these same pages, so what the technician sees is what the customer gets.
 *
 * Printed words are black and what the technician wrote is violet, like carbon paper.
 */
class ReportPages(context: Context, private val report: Report, private val photo: (String) -> Bitmap?) {
    private class Block(val height: Float, val draw: (Canvas, top: Float) -> Unit)

    private val rtl = report.language == Language.AR
    private val regular = context.resources.getFont(R.font.alexandria_regular)
    private val bold = context.resources.getFont(R.font.alexandria_bold)
    private val display = context.resources.getFont(R.font.changa_bold)
    private val line = Paint().apply { color = LINE; strokeWidth = 0.7f }
    private val pages: List<List<Block>> = paginate(blocks())

    val count get() = pages.size

    fun write(out: OutputStream) {
        val pdf = PdfDocument()
        try {
            for (index in pages.indices) {
                val page = pdf.startPage(PdfDocument.PageInfo.Builder(WIDTH, HEIGHT, index + 1).create())
                draw(page.canvas, index)
                pdf.finishPage(page)
            }
            pdf.writeTo(out)
        } finally {
            pdf.close()
        }
    }

    fun bitmap(index: Int, width: Int): Bitmap {
        val scale = width.toFloat() / WIDTH
        val bitmap = Bitmap.createBitmap(width, (HEIGHT * scale).toInt(), Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.WHITE)
        draw(Canvas(bitmap).apply { scale(scale, scale) }, index)
        return bitmap
    }

    private fun draw(canvas: Canvas, index: Int) {
        var top = header(canvas, first = index == 0)
        for (block in pages[index]) {
            block.draw(canvas, top)
            top += block.height
        }
        val page = text(ltr("${index + 1} / $count"), 9f, regular, SOFT, CONTENT.toInt(), Layout.Alignment.ALIGN_CENTER)
        page.at(canvas, MARGIN, HEIGHT - 30f)
    }

    private fun paginate(blocks: List<Block>): List<List<Block>> {
        val pages = mutableListOf(mutableListOf<Block>())
        var room = HEIGHT - HEADER_FIRST - FOOTER
        for (block in blocks) {
            if (block.height > room && pages.last().isNotEmpty()) {
                pages += mutableListOf<Block>()
                room = HEIGHT - HEADER_NEXT - FOOTER
            }
            pages.last() += block
            room -= block.height
        }
        return pages
    }

    private fun header(canvas: Canvas, first: Boolean): Float {
        val height = if (first) HEADER_FIRST else HEADER_NEXT
        canvas.drawRect(0f, 0f, WIDTH.toFloat(), height - 18, Paint().apply { color = COPY })
        val half = CONTENT * 0.6f
        val number = text("${report.title} ${report.number}", if (first) 17f else 12f, display, INK, (CONTENT * 0.38f).toInt(), Layout.Alignment.ALIGN_OPPOSITE)
        if (!first) {
            text(report.company.name, 12f, display, INK, half.toInt()).at(canvas, start(half), 8f)
            number.at(canvas, end(CONTENT * 0.38f), 8f)
            return height
        }
        text(report.company.name, 22f, display, INK, half.toInt(), lines = 1).at(canvas, start(half), 14f)
        val contact = listOf(ltr(report.company.phone), report.company.address).filter(String::isNotBlank).joinToString("  ")
        text(contact, 9.5f, regular, INK, half.toInt(), lines = 2).at(canvas, start(half), 48f)
        number.at(canvas, end(CONTENT * 0.38f), 12f)
        stamp(canvas)
        return height
    }

    /** Pressed on by hand, so it is never quite straight. */
    private fun stamp(canvas: Canvas) {
        val ink = if (report.finished) CARBON else PEN
        val paint = paint(16f, display, ink)
        val width = paint.measureText(report.stamp) + 26
        val left = if (rtl) MARGIN else WIDTH - MARGIN - width
        val box = RectF(left, 47f, left + width, 75f)
        canvas.save()
        canvas.rotate(-4f, box.centerX(), box.centerY())
        canvas.drawRoundRect(box, 3f, 3f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE })
        canvas.drawRoundRect(box, 3f, 3f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ink; style = Paint.Style.STROKE; strokeWidth = 2f })
        paint.textAlign = Paint.Align.CENTER
        canvas.drawText(report.stamp, box.centerX(), box.centerY() - (paint.ascent() + paint.descent()) / 2, paint)
        canvas.restore()
    }

    private fun blocks(): List<Block> = buildList {
        val photos = report.sections.filterIsInstance<Section.Photos>()
        val paired = photos.size == 2 && photos.maxOf { it.files.size } <= photos.sumOf { (it.files.size + 1) / 2 }
        for (section in report.sections) {
            if (paired && section == photos[0]) addAll(beforeAndAfter(photos[0], photos[1]))
            if (paired && section in photos) continue
            val title = text(section.title, 13f, display, INK, CONTENT.toInt())
            val body = body(section)
            // A title never stays alone at the end of a page
            val first = body.first()
            add(Block(title.height + 14f + first.height) { canvas, top ->
                title.at(canvas, MARGIN, top + 10)
                first.draw(canvas, top + title.height + 14)
            })
            addAll(body.drop(1))
        }
    }

    private fun body(section: Section): List<Block> = when (section) {
        is Section.Lines -> section.lines.map { row(it) }
        is Section.Amounts -> section.lines.map { row(it, valueAtEnd = true) }
        is Section.Text -> section.text.lines().map { paragraph(it) }
        is Section.Checks -> section.rows.map { check(it) }
        is Section.Parts -> listOf(columns(section.columns, SOFT)) + section.rows.map { columns(it, CARBON) }
        is Section.Photos -> section.files.chunked(2).map(::photoRow)
        is Section.Sign -> listOf(sign(section))
    }

    private fun paragraph(words: String) = text(words, 11f, regular, CARBON, CONTENT.toInt()).let { layout ->
        Block(layout.height + 3f) { canvas, top -> layout.at(canvas, MARGIN, top) }
    }

    private fun row(line: Line, valueAtEnd: Boolean = false): Block {
        val label = text(line.label, 10.5f, regular, SOFT, LABEL.toInt())
        val width = CONTENT - LABEL
        val value = text(line.value, 11f, if (valueAtEnd) bold else regular, CARBON, width.toInt(), if (valueAtEnd) Layout.Alignment.ALIGN_OPPOSITE else Layout.Alignment.ALIGN_NORMAL)
        return ruled(max(label.height, value.height).toFloat()) { canvas, top ->
            label.at(canvas, start(LABEL), top)
            value.at(canvas, end(width), top)
        }
    }

    private fun check(row: Section.Checks.Row): Block {
        val ink = when (row.answer) { CheckAnswer.OK -> CARBON; CheckAnswer.PROBLEM -> PEN; null -> SOFT }
        val words = text(row.text, 11f, regular, INK, (CONTENT * 0.75f).toInt())
        val answer = text(row.answerText, 11f, if (row.answer == null) regular else bold, ink, (CONTENT * 0.24f).toInt(), Layout.Alignment.ALIGN_OPPOSITE)
        return ruled(max(words.height, answer.height).toFloat()) { canvas, top ->
            words.at(canvas, start(CONTENT * 0.75f), top)
            answer.at(canvas, end(CONTENT * 0.24f), top)
        }
    }

    private fun columns(cells: List<String>, ink: Int): Block {
        val widths = listOf(0.46f, 0.14f, 0.2f, 0.2f).map { it * CONTENT }
        val layouts = cells.zip(widths) { cell, width -> text(cell, 10.5f, regular, ink, width.toInt() - 6) }
        return ruled(layouts.maxOf { it.height }.toFloat()) { canvas, top ->
            var passed = 0f
            layouts.zip(widths) { layout, width ->
                layout.at(canvas, if (rtl) WIDTH - MARGIN - passed - width + 6 else MARGIN + passed, top)
                passed += width
            }
        }
    }

    /** One column of photos before the work and one after it, so each pair is easy to compare. */
    private fun beforeAndAfter(before: Section.Photos, after: Section.Photos): List<Block> {
        val titles = listOf(before, after).map { text(it.title, 13f, display, INK, PHOTO.toInt()) }
        val rows = List(max(before.files.size, after.files.size)) { photoRow(listOf(before.files.getOrNull(it), after.files.getOrNull(it))) }
        val height = titles.maxOf { it.height } + 14f
        val first = Block(height + rows[0].height) { canvas, top ->
            titles.forEachIndexed { index, title -> title.at(canvas, column(index), top + 10) }
            rows[0].draw(canvas, top + height)
        }
        return listOf(first) + rows.drop(1)
    }

    private fun photoRow(files: List<String?>): Block {
        val height = PHOTO * 0.75f
        return Block(height + GAP) { canvas, top ->
            files.forEachIndexed { index, name ->
                if (name == null) return@forEachIndexed
                val box = RectF(column(index), top, column(index) + PHOTO, top + height)
                canvas.drawRect(box, Paint().apply { color = GROUND })
                photo(name)?.let { canvas.drawInside(it, box) }
            }
        }
    }

    /** Where a photo column starts from the left. The first one is on the side where reading starts. */
    private fun column(index: Int) = (index * (PHOTO + GAP)).let { if (rtl) WIDTH - MARGIN - it - PHOTO else MARGIN + it }

    private fun sign(section: Section.Sign): Block {
        val name = text(section.name, 11f, regular, CARBON, CONTENT.toInt())
        val picture = section.file?.let(photo)
        val height = if (section.file == null) 0f else 74f
        return Block(name.height + height + 8f) { canvas, top ->
            name.at(canvas, MARGIN, top)
            if (section.file == null) return@Block
            val width = 210f
            val box = RectF(start(width), top + name.height, start(width) + width, top + name.height + height - 6)
            picture?.let { canvas.drawInside(it, box) }
            val dashes = Paint(line).apply { pathEffect = DashPathEffect(floatArrayOf(3f, 3f), 0f); color = SOFT }
            canvas.drawLine(box.left, box.bottom, box.right, box.bottom, dashes)
        }
    }

    private fun ruled(height: Float, draw: (Canvas, Float) -> Unit) = Block(height + 7f) { canvas, top ->
        draw(canvas, top + 2)
        canvas.drawLine(MARGIN, top + height + 5, WIDTH - MARGIN, top + height + 5, line)
    }

    /** The whole picture, never cut, because the important part may be at its edge. */
    private fun Canvas.drawInside(bitmap: Bitmap, box: RectF) {
        val scale = minOf(box.width() / bitmap.width, box.height() / bitmap.height)
        val width = bitmap.width * scale
        val height = bitmap.height * scale
        val left = box.centerX() - width / 2
        val top = box.centerY() - height / 2
        drawBitmap(bitmap, null, RectF(left, top, left + width, top + height), Paint(Paint.FILTER_BITMAP_FLAG))
    }

    private fun start(width: Float) = if (rtl) WIDTH - MARGIN - width else MARGIN
    private fun end(width: Float) = if (rtl) MARGIN else WIDTH - MARGIN - width

    private fun paint(size: Float, face: Typeface, ink: Int) = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG or Paint.LINEAR_TEXT_FLAG).apply {
        textSize = size
        typeface = face
        color = ink
    }

    private fun text(words: String, size: Float, face: Typeface, ink: Int, width: Int, side: Layout.Alignment = Layout.Alignment.ALIGN_NORMAL, lines: Int = Int.MAX_VALUE): StaticLayout =
        StaticLayout.Builder.obtain(words, 0, words.length, paint(size, face, ink), width)
            .setTextDirection(if (rtl) TextDirectionHeuristics.RTL else TextDirectionHeuristics.LTR)
            .setAlignment(side).setIncludePad(false).setMaxLines(lines).setEllipsize(TextUtils.TruncateAt.END.takeIf { lines < Int.MAX_VALUE })
            .build()

    private fun StaticLayout.at(canvas: Canvas, left: Float, top: Float) {
        canvas.save()
        canvas.translate(left, top)
        draw(canvas)
        canvas.restore()
    }

    companion object {
        /** A4 in points. */
        const val WIDTH = 595
        const val HEIGHT = 842

        /** A photo in the report is about 8 cm wide, so more dots than this only make the file heavier. */
        const val PHOTO_DOTS = 560

        private const val MARGIN = 40f
        private const val CONTENT = WIDTH - 2 * MARGIN
        private const val LABEL = 120f
        private const val HEADER_FIRST = 104f
        private const val HEADER_NEXT = 50f
        private const val FOOTER = 40f
        private const val GAP = 10f
        private const val PHOTO = (CONTENT - GAP) / 2

        private const val COPY = 0xFFFFD93B.toInt()
        private const val INK = 0xFF18131F.toInt()
        private const val SOFT = 0xFF5A5266.toInt()
        private const val CARBON = 0xFF4A2A9E.toInt()
        private const val PEN = 0xFFB3123F.toInt()
        private const val LINE = 0xFFCFC8DA.toInt()
        private const val GROUND = 0xFFEFECF3.toInt()
    }
}
