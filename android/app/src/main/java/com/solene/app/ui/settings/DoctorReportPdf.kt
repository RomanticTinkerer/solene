package com.solene.app.ui.settings

import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.solene.app.R
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.solene.app.data.datastore.UserPreferencesRepository
import com.solene.app.domain.repository.CycleRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.OutputStream
import java.time.Clock
import java.time.LocalDate
import java.util.Locale
import javax.inject.Inject

// A4 in PDF points.
private const val PAGE_WIDTH = 595
private const val PAGE_HEIGHT = 842
private const val MARGIN = 48f

/** Default strings, so the shared PDF stays English until the report wording is translated. */
internal fun englishResources(context: Context): Resources {
    val config = Configuration(context.resources.configuration)
    config.setLocale(Locale.ROOT)
    return context.createConfigurationContext(config).resources
}

internal fun fitPdfText(text: String, fit: Int): String =
    if (fit < text.length) text.take((fit - 3).coerceAtLeast(0)) + "..." else text

/** Draws [lines] onto A4 pages, adding pages as needed, with the footer and page number on each. */
internal fun writeDoctorReportPdf(lines: List<ReportLine>, out: OutputStream, resources: Resources) {
    val doc = PdfDocument()
    val body = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; textSize = 10f }
    val bold = Paint(body).apply { typeface = Typeface.DEFAULT_BOLD }
    val heading = Paint(bold).apply { textSize = 13f }
    val title = Paint(bold).apply { textSize = 20f }
    val small = Paint(body).apply { textSize = 8f }
    val width = PAGE_WIDTH - 2 * MARGIN
    val columnWidth = width / 4
    var page: PdfDocument.Page? = null
    var y = 0f

    fun finishPage() {
        val current = page ?: return
        val footerY = PAGE_HEIGHT - 24f
        val number = resources.getString(R.string.settings_report_page, current.info.pageNumber)
        current.canvas.drawText(resources.getString(R.string.settings_report_footer), MARGIN, footerY, small)
        current.canvas.drawText(number, PAGE_WIDTH - MARGIN - small.measureText(number), footerY, small)
        doc.finishPage(current)
    }

    // Moves down by [height] and returns the canvas to draw on at baseline y.
    fun nextLine(height: Float): Canvas {
        if (page == null || y + height > PAGE_HEIGHT - 56f) {
            finishPage()
            page = doc.startPage(PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, doc.pages.size + 1).create())
            y = MARGIN
        }
        y += height
        return page!!.canvas
    }

    fun Canvas.drawFitted(text: String, x: Float, maxWidth: Float, paint: Paint) {
        val fit = paint.breakText(text, true, maxWidth, null)
        drawText(fitPdfText(text, fit), x, y, paint)
    }

    try {
        lines.forEach { line ->
            when (line) {
                is ReportLine.Title -> nextLine(28f).drawFitted(line.text.resolve(resources), MARGIN, width, title)
                is ReportLine.Heading -> nextLine(30f).drawFitted(line.text.resolve(resources), MARGIN, width, heading)
                is ReportLine.Text -> nextLine(15f).drawFitted(line.text.resolve(resources), MARGIN, width, body)
                is ReportLine.Row -> {
                    val canvas = nextLine(15f)
                    line.cells.forEachIndexed { i, cell ->
                        canvas.drawFitted(cell.resolve(resources), MARGIN + i * columnWidth, columnWidth - 8f, if (line.header) bold else body)
                    }
                }
            }
        }
        finishPage()
        doc.writeTo(out)
    } finally {
        doc.close()
    }
}

@HiltViewModel
class DoctorReportViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val cycleRepository: CycleRepository,
    private val userPreferencesRepository: UserPreferencesRepository,
    private val clock: Clock,
) : ViewModel() {
    val message = MutableStateFlow<String?>(null)

    fun today(): LocalDate = LocalDate.now(clock)

    fun save(uri: Uri, months: Int) {
        viewModelScope.launch {
            cycleRepository.updates.first()
            val today = today()
            val lines = buildDoctorReport(
                days = cycleRepository.getLoggedDays(),
                cycles = cycleRepository.getCycleStats()?.cycles.orEmpty(),
                from = today.minusMonths(months.toLong()),
                today = today,
                nextPeriod = cycleRepository.getFertilityStatus().predictedNextPeriod,
                periodStarts = cycleRepository.getPeriodStarts(),
                pregnancies = userPreferencesRepository.realPregnancyRecords(),
                kickSessions = userPreferencesRepository.kickSessions.first(),
                contractionSessions = userPreferencesRepository.contractionSessions.first(),
                // Stored lists, not the pregnancy preview copy.
                appointments = userPreferencesRepository.appointments.first(),
                appointmentQuestions = userPreferencesRepository.appointmentQuestions.first(),
            )
            val saved = runCatching {
                withContext(Dispatchers.IO) {
                    val out = context.contentResolver.openOutputStream(uri, "wt") ?: error("No output stream")
                    // Doctor report stays in English until the wording is translated.
                    out.use { writeDoctorReportPdf(lines, it, englishResources(context)) }
                }
            }.isSuccess
            val resources = englishResources(context)
            message.value = resources.getString(
                if (saved) R.string.settings_report_saved else R.string.settings_report_save_failed,
            )
        }
    }
}

/** Settings row that asks for a range, then lets the user pick where to save the PDF. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun DoctorReportRow(viewModel: DoctorReportViewModel = hiltViewModel()) {
    val context = LocalContext.current
    var months by rememberSaveable { mutableIntStateOf(3) }
    var choosingRange by rememberSaveable { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
        if (uri != null) viewModel.save(uri, months)
    }
    val message by viewModel.message.collectAsStateWithLifecycle()
    LaunchedEffect(message) {
        val text = message ?: return@LaunchedEffect
        Toast.makeText(context, text, Toast.LENGTH_SHORT).show()
        viewModel.message.value = null
    }

    SettingsRow(
        icon = Icons.Outlined.Description,
        title = stringResource(R.string.settings_report_title),
        subtitle = stringResource(R.string.settings_report_subtitle),
        badgeShape = MaterialShapes.Bun,
        onClick = { choosingRange = true },
    )

    if (choosingRange) {
        AlertDialog(
            onDismissRequest = { choosingRange = false },
            title = { Text(stringResource(R.string.settings_report_dialog)) },
            text = {
                Column {
                    listOf(3, 6, 12).forEach { n ->
                        TextButton(onClick = {
                            choosingRange = false
                            months = n
                            launcher.launch("solene-report-${viewModel.today()}.pdf")
                        }) { Text(stringResource(R.string.settings_report_last_months, n)) }
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { choosingRange = false }) { Text(stringResource(R.string.settings_cancel)) } },
        )
    }
}
