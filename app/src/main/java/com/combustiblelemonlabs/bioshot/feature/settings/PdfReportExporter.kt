package com.combustiblelemonlabs.bioshot.feature.settings

import android.content.Context
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.pdf.PdfDocument
import android.net.Uri
import androidx.core.content.FileProvider
import com.combustiblelemonlabs.bioshot.core.database.DrugEntity
import com.combustiblelemonlabs.bioshot.core.database.InjectionLogEntity
import com.combustiblelemonlabs.bioshot.core.database.MedicationEntity
import com.combustiblelemonlabs.bioshot.core.database.SymptomEntryEntity
import com.combustiblelemonlabs.bioshot.core.pk.PkCalculator
import com.combustiblelemonlabs.bioshot.core.pk.PkCurvePolicy
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

object PdfReportExporter {

    fun generatePdfReport(
        context: Context,
        medications: List<MedicationEntity>,
        injectionLogs: List<InjectionLogEntity>,
        symptomEntries: List<SymptomEntryEntity>,
        drugs: List<DrugEntity> = emptyList()
    ): Uri? {
        val pdfDocument = PdfDocument()
        val pageInfo = PdfDocument.PageInfo.Builder(595, 842, 1).create() // A4 page dimensions
        val page = pdfDocument.startPage(pageInfo)
        val canvas = page.canvas

        val paint = Paint().apply {
            isAntiAlias = true
            color = Color.BLACK
        }

        val titlePaint = Paint().apply {
            isAntiAlias = true
            color = Color.rgb(20, 80, 160)
            textSize = 20f
            isFakeBoldText = true
        }

        val headerPaint = Paint().apply {
            isAntiAlias = true
            color = Color.rgb(40, 40, 40)
            textSize = 14f
            isFakeBoldText = true
        }

        val bodyPaint = Paint().apply {
            isAntiAlias = true
            color = Color.rgb(60, 60, 60)
            textSize = 11f
        }

        val dateFormat = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).apply {
            timeZone = TimeZone.getDefault()
        }

        var y = 40f

        // Word-wrap a line at the usable page width (505pt from x=50) and draw it,
        // advancing y. Unwrapped long lines — PK source notes, the disclaimer — clip
        // silently off the page edge.
        fun drawWrapped(text: String, paint: Paint, lineHeight: Float = 14f) {
            var line = ""
            text.split(" ").forEach { word ->
                val candidate = if (line.isEmpty()) word else "$line $word"
                if (paint.measureText(candidate) > 505f) {
                    canvas.drawText(line, 50f, y, paint)
                    y += lineHeight
                    line = word
                } else {
                    line = candidate
                }
            }
            if (line.isNotEmpty()) {
                canvas.drawText(line, 50f, y, paint)
                y += lineHeight
            }
        }

        // Title
        canvas.drawText("BIOSHOT THERAPY & SYMPTOM CLINICAL REPORT", 40f, y, titlePaint)
        y += 24f

        canvas.drawText("Generated: ${dateFormat.format(Date())}", 40f, y, bodyPaint)
        y += 20f

        paint.color = Color.LTGRAY
        paint.strokeWidth = 1f
        canvas.drawLine(40f, y, 555f, y, paint)
        y += 25f

        // Section 1: Active Biologic Medications
        canvas.drawText("1. Active Biologic Prescriptions", 40f, y, headerPaint)
        y += 18f

        // The section is titled "Active" — list only active medications.
        val activeMedications = medications.filter { it.isActive }
        if (activeMedications.isEmpty()) {
            canvas.drawText("No active medications recorded.", 50f, y, bodyPaint)
            y += 20f
        } else {
            activeMedications.forEach { med ->
                canvas.drawText("• ${med.name} | Dosage: ${med.dosage} | Freq: ${med.frequency.name} | Device: ${med.deviceType.name}", 50f, y, bodyPaint)
                y += 18f
                // Disclose the modeled PK assumption behind the curve below: linked meds
                // use the catalog drug's half-life with its source note; unlinked meds fall
                // back to the policy default. A provider must never see a modeled number
                // without its basis.
                val linkedDrug = med.drugId?.let { drugId -> drugs.firstOrNull { it.id == drugId } }
                val pkLine = if (linkedDrug != null) {
                    val tHalf = linkedDrug.halfLifeHours?.let { "t½ $it h" } ?: "t½ not specified"
                    "   PK model: ${linkedDrug.name} — $tHalf${linkedDrug.pkSourceNote?.let { " ($it)" } ?: ""}"
                } else {
                    "   PK model: default half-life (no linked drug)"
                }
                drawWrapped(pkLine, bodyPaint)
            }
        }
        y += 10f

        // Section 2: PK Concentration Curve Visual Chart
        canvas.drawText("2. Estimated Serum Pharmacokinetic (PK) Curve", 40f, y, headerPaint)
        y += 18f

        val curvePoints = PkCurvePolicy.curve(injectionLogs, medications = medications, drugs = drugs)

        if (curvePoints.isNotEmpty()) {
            val chartLeft = 50f
            val chartRight = 545f
            val chartTop = y
            val chartBottom = y + 120f
            val chartWidth = chartRight - chartLeft
            val chartHeight = chartBottom - chartTop

            val bgPaint = Paint().apply {
                color = Color.rgb(245, 247, 250)
                style = Paint.Style.FILL
            }
            canvas.drawRect(chartLeft, chartTop, chartRight, chartBottom, bgPaint)

            val maxConc = (curvePoints.maxOfOrNull { it.concentration } ?: 1.0).coerceAtLeast(10.0)
            val curvePath = Path()
            val stepX = chartWidth / (curvePoints.size - 1).coerceAtLeast(1)

            curvePoints.forEachIndexed { index, point ->
                val px = chartLeft + (index * stepX)
                val py = chartBottom - ((point.concentration / maxConc).toFloat() * chartHeight)
                if (index == 0) curvePath.moveTo(px, py) else curvePath.lineTo(px, py)
            }

            val linePaint = Paint().apply {
                color = Color.rgb(20, 120, 220)
                strokeWidth = 2.5f
                style = Paint.Style.STROKE
                isAntiAlias = true
            }
            canvas.drawPath(curvePath, linePaint)

            y = chartBottom + 15f
            canvas.drawText("Chart: 60-day serum concentration estimate (-30d to +30d)", 50f, y, bodyPaint)
            y += 20f
        } else {
            canvas.drawText("No injection history available for PK curve calculation.", 50f, y, bodyPaint)
            y += 20f
        }

        // ESTIMATE ONLY disclaimer — mirrors the in-app chart card, word-wrapped to the page.
        val disclaimerPaint = Paint().apply {
            isAntiAlias = true
            color = Color.rgb(120, 40, 40)
            textSize = 9f
        }
        drawWrapped(PkCalculator.DISCLAIMER_TEXT, disclaimerPaint, lineHeight = 12f)
        y += 8f

        // Section 3: Recent Injection History
        canvas.drawText("3. Recent Injection History & Site Rotation", 40f, y, headerPaint)
        y += 18f

        if (injectionLogs.isEmpty()) {
            canvas.drawText("No injection records logged.", 50f, y, bodyPaint)
            y += 20f
        } else {
            injectionLogs.take(8).forEach { log ->
                val dateStr = dateFormat.format(Date(log.timestamp))
                // Never print a pain score that was never recorded (IV logs store null).
                val pain = log.painLevel?.let { " | Pain: $it/10" } ?: ""
                canvas.drawText("• $dateStr | Site: ${log.site.name} | Dose: ${log.dosageGiven}$pain | Lot: ${log.lotNumber ?: "N/A"}", 50f, y, bodyPaint)
                y += 16f
            }
        }
        y += 10f

        // Section 4: Symptom Diary
        canvas.drawText("4. Symptom Diary & Flare-up Correlation Log", 40f, y, headerPaint)
        y += 18f

        if (symptomEntries.isEmpty()) {
            canvas.drawText("No symptoms or flare-ups recorded.", 50f, y, bodyPaint)
            y += 20f
        } else {
            symptomEntries.take(6).forEach { entry ->
                val dateStr = dateFormat.format(Date(entry.timestamp))
                canvas.drawText("• $dateStr | ${entry.symptomName} (Severity: ${entry.severity}/10) | Notes: ${entry.notes ?: "None"}", 50f, y, bodyPaint)
                y += 16f
            }
        }

        pdfDocument.finishPage(page)

        val file = File(context.cacheDir, "BioShot_Doctor_Visit_Report.pdf")
        FileOutputStream(file).use { out ->
            pdfDocument.writeTo(out)
        }
        pdfDocument.close()

        return FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
    }
}
