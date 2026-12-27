package com.roamies.screenpets.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.roamies.screenpets.R
import com.roamies.screenpets.data.PetPreferences
import com.roamies.screenpets.theme.ThemePackRegistry
import com.roamies.screenpets.ui.MainActivity

/**
 * Minimal glass Home-Screen Clock Widget styled to match the active CharacterTheme!
 */
class HeroVerseClockWidget : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, appWidgetIds: IntArray) {
        val prefs = PetPreferences(context)
        val settings = prefs.loadSettings()
        val theme = if (settings.characterThemeEnabled) {
            ThemePackRegistry.forActiveSquad(settings.activeSpecies)
        } else {
            ThemePackRegistry.NEUTRAL
        }
        for (id in appWidgetIds) {
            updateOne(context, manager, id, theme.title)
        }
    }

    private fun updateOne(context: Context, manager: AppWidgetManager, widgetId: Int, label: String) {
        val views = RemoteViews(context.packageName, R.layout.widget_hero_clock)
        views.setTextViewText(R.id.tv_widget_theme, label)
        val intent = Intent(context, MainActivity::class.java)
        val pi = PendingIntent.getActivity(
            context, 0, intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        views.setOnClickPendingIntent(R.id.widget_root, pi)
        manager.updateAppWidget(widgetId, views)
    }

    companion object {
        fun refreshAll(context: Context) {
            val mgr = AppWidgetManager.getInstance(context)
            val ids = mgr.getAppWidgetIds(ComponentName(context, HeroVerseClockWidget::class.java))
            if (ids.isEmpty()) return
            HeroVerseClockWidget().onUpdate(context, mgr, ids)
        }
    }
}
