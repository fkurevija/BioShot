package com.combustiblelemonlabs.bioshot.feature.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.widget.RemoteViews
import com.combustiblelemonlabs.bioshot.R
import com.combustiblelemonlabs.bioshot.core.database.BioShotDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Widget showing estimated medication level status (active medication count).
 *
 * Reads active/total medication counts from Room on a background thread and pushes
 * RemoteViews to the home screen on the main thread.
 */
class EstimatedLevelsWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        super.onUpdate(context, appWidgetManager, appWidgetIds)
        val repository = WidgetDataRepository(BioShotDatabase.getDatabase(context).medicationDao())
        kotlinx.coroutines.CoroutineScope(Dispatchers.Main).launch {
            val activeCount = repository.getActiveMedicationCount()
            val totalCount = repository.getTotalMedicationCount()
            withContext(Dispatchers.Main) {
                val views = RemoteViews(context.packageName, R.layout.widget_estimated_levels)
                if (totalCount == 0) {
                    views.setTextViewText(R.id.widget_estimated_levels_status, "No medications")
                    views.setTextViewText(R.id.widget_estimated_levels_detail, "Add a biologic or GLP-1")
                } else {
                    views.setTextViewText(
                        R.id.widget_estimated_levels_status,
                        "$activeCount of $totalCount active"
                    )
                    views.setTextViewText(
                        R.id.widget_estimated_levels_detail,
                        if (activeCount == 0) "All medications are historical"
                        else "Tap to open BioShot"
                    )
                }
                appWidgetManager.updateAppWidget(appWidgetIds, views)
            }
        }
    }

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        val manager = AppWidgetManager.getInstance(context)
        val ids = manager.getAppWidgetIds(ComponentName(context, EstimatedLevelsWidgetProvider::class.java))
        onUpdate(context, manager, ids)
    }
}
