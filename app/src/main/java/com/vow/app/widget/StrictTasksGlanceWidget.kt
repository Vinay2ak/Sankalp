package com.vow.app.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.LinearProgressIndicator
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.text.FontFamily
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.vow.app.MainActivity
import com.vow.app.R
import com.vow.app.data.db.entity.DayStatus
import com.vow.app.ui.theme.ObsidianSignalTokens as T
import androidx.glance.appwidget.action.actionStartActivity as actionStartIntent

/**
 * 30-Day Strict Tasks widget. 4x2 shows the day, lock badge, progress and the next two open
 * tasks; 4x4 lists up to six. Tapping a task opens it in SANKALP's editor; tapping elsewhere
 * opens Today.
 *
 * Glance renders through RemoteViews, which cannot load bundled fonts, so telemetry uses the
 * system monospace face here; the in-app UI keeps the custom typefaces.
 */
class StrictTasksGlanceWidget : GlanceAppWidget() {

    override val sizeMode: SizeMode = SizeMode.Responsive(setOf(SIZE_4X2, SIZE_4X4))

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val data = WidgetDataLoader.tasks(context)
        provideContent { TasksContent(data) }
    }

    companion object {
        val SIZE_4X2 = DpSize(250.dp, 110.dp)
        val SIZE_4X4 = DpSize(250.dp, 250.dp)
    }
}

class StrictTasksWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = StrictTasksGlanceWidget()
}

@Composable
private fun TasksContent(data: TasksWidgetData) {
    val context = LocalContext.current
    val large = LocalSize.current.height >= StrictTasksGlanceWidget.SIZE_4X4.height
    val maxTasks = if (large) 6 else 2

    Box(
        modifier = GlanceModifier
            .fillMaxSize()
            .background(ImageProvider(R.drawable.widget_bg))
            .padding(12.dp)
            .clickable(actionStartActivity<MainActivity>()),
    ) {
        if (!data.hasContract) {
            Column(GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                Text("SANKALP", style = mono(T.TextPrimary, 14.sp, bold = true))
                Text("No contract yet. Tap to write your 30-day sankalp.", style = body(T.TextSecondary, 13.sp))
            }
            return@Box
        }

        Column(GlanceModifier.fillMaxSize()) {
            Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (data.planning) "PLANNING" else "DAY ${data.dayNumber.toString().padStart(2, '0')} / 30",
                    style = TextStyle(color = ColorProvider(T.TextPrimary), fontSize = 20.sp, fontWeight = FontWeight.Bold),
                )
                Spacer(GlanceModifier.defaultWeight())
                StatusBadge(data.status)
            }
            Spacer(GlanceModifier.height(8.dp))
            LinearProgressIndicator(
                progress = data.progress,
                modifier = GlanceModifier.fillMaxWidth().height(4.dp),
                color = ColorProvider(if (data.status == DayStatus.UNLOCKED) T.Emerald else T.Vermilion),
                backgroundColor = ColorProvider(T.Elevated),
            )
            Spacer(GlanceModifier.height(4.dp))
            Text(
                "${data.verified}/${data.total} VERIFIED · ${data.remaining.size} LEFT",
                style = mono(T.TextSecondary, 11.sp),
            )
            Spacer(GlanceModifier.height(6.dp))

            when {
                data.status == DayStatus.UNLOCKED ->
                    Text("All gates verified. Leisure window open.", style = body(T.Emerald, 13.sp))
                data.status == DayStatus.SCARRED ->
                    Text("Override used today.", style = body(T.Amber, 13.sp))
                data.remaining.isEmpty() ->
                    Text("No tasks planned. Tap to plan today.", style = body(T.TextSecondary, 13.sp))
                else -> data.remaining.take(maxTasks).forEach { task ->
                    Row(
                        modifier = GlanceModifier
                            .fillMaxWidth()
                            .padding(vertical = 3.dp)
                            .clickable(actionStartIntent(WidgetDataLoader.openTaskIntent(context, task.id))),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("▸ ", style = mono(T.Vermilion, 13.sp))
                        Text(task.title, style = body(T.TextPrimary, 13.sp), maxLines = 1, modifier = GlanceModifier.defaultWeight())
                        Text("${task.focusLogged}/${task.focusRequired}m", style = mono(T.TextSecondary, 11.sp))
                    }
                }
            }
            if (data.remaining.size > maxTasks && data.status == DayStatus.ARMED) {
                Text("+${data.remaining.size - maxTasks} more", style = mono(T.TextSecondary, 11.sp))
            }
        }
    }
}

@Composable
private fun StatusBadge(status: DayStatus?) {
    val (label, color, bg) = when (status) {
        DayStatus.ARMED -> Triple("LOCK ARMED", T.Vermilion, R.drawable.widget_badge_armed)
        DayStatus.UNLOCKED -> Triple("UNLOCKED", T.Emerald, R.drawable.widget_badge_unlocked)
        DayStatus.SCARRED -> Triple("SCARRED", T.Amber, R.drawable.widget_badge_scarred)
        else -> Triple("STANDBY", T.TextSecondary, R.drawable.widget_badge_standby)
    }
    Box(
        GlanceModifier
            .background(ImageProvider(bg))
            .padding(horizontal = 8.dp, vertical = 3.dp),
    ) {
        Text(label, style = mono(color, 10.sp, bold = true))
    }
}

internal fun mono(color: Color, size: TextUnit, bold: Boolean = false) = TextStyle(
    color = ColorProvider(color),
    fontSize = size,
    fontFamily = FontFamily.Monospace,
    fontWeight = if (bold) FontWeight.Bold else FontWeight.Medium,
)

internal fun body(color: Color, size: TextUnit) = TextStyle(color = ColorProvider(color), fontSize = size)
