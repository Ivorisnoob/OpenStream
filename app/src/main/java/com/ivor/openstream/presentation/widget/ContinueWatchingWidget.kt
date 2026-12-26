package com.ivor.openstream.presentation.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.os.Bundle
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject

/** The Continue watching widget. Drawn by [ContinueWatchingWidgetUpdater]. */
@AndroidEntryPoint
class ContinueWatchingWidget : AppWidgetProvider() {

    @Inject
    lateinit var updater: ContinueWatchingWidgetUpdater

    override fun onUpdate(context: Context, manager: AppWidgetManager, widgetIds: IntArray) = redraw()

    override fun onAppWidgetOptionsChanged(
        context: Context,
        manager: AppWidgetManager,
        widgetId: Int,
        newOptions: Bundle?
    ) = redraw()

    private fun redraw() {
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                withTimeoutOrNull(REDRAW_BUDGET_MS) { updater.redraw() }
            } finally {
                pending?.finish()
            }
        }
    }

    private companion object {
        /** Under the 10 s a foreground broadcast may take before the system reports an ANR. */
        const val REDRAW_BUDGET_MS = 8_000L
    }
}
