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
 * Widget showing the next scheduled medication dose.
 *
 * Updated on add, on period (24h), and on explicit refresh. Reads active medications from Room
 * on a background thread and pushes RemoteViews to the home screen on the main thread.
 */
class NextShotWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        super.onUpdate(context, appWidgetManager, appWidgetIds)
        val repository = WidgetDataRepository(BioShotDatabase.getDatabase(context).medicationDao())
        kotlinx.coroutines.CoroutineScope(Dispatchers.Main).launch {
            val nextShot = repository.getNextShot()
            withContext(Dispatchers.Main) {
                val views = RemoteViews(context.packageName, R.layout.widget_next_shot)
                if (nextShot == null) {
                    views.setTextViewText(R.id.widget_next_shot_medication, "No active medications")
                    views.setTextViewText(R.id.widget_next_shot_time, "Add a biologic or GLP-1")
                } else {
                    views.setTextViewText(R.id.widget_next_shot_medication, nextShot.name)
                    views.setTextViewText(R.id.widget_next_shot_time, repository.formatNextDose(nextShot))
                }
                appWidgetManager.updateAppWidget(appWidgetIds, views)
            }
        }
    }

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        val manager = AppWidgetManager.getInstance(context)
        val ids = manager.getAppWidgetIds(ComponentName(context, NextShotWidgetProvider::class.java))
        onUpdate(context, manager, ids)
    }
}
