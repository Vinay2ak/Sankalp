package com.vow.app.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.ImageProvider
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.LinearProgressIndicator
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.vow.app.MainActivity
import com.vow.app.R
import com.vow.app.data.db.entity.TxDirection
import com.vow.app.ui.format.InrFormat
import com.vow.app.ui.theme.ObsidianSignalTokens as T

/** Live UPI Spend widget (4x2): today's spend, monthly burn bar, latest capture. */
class UpiSpendGlanceWidget : GlanceAppWidget() {

    override val sizeMode: SizeMode = SizeMode.Single

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val data = WidgetDataLoader.spend(context)
        provideContent { SpendContent(data) }
    }
}

class UpiSpendWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = UpiSpendGlanceWidget()
}

@Composable
private fun SpendContent(data: SpendWidgetData) {
    val burnColor = when {
        data.budgetPaise == null -> T.TextSecondary
        data.overBudget -> T.Vermilion
        else -> T.Emerald
    }

    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .background(ImageProvider(R.drawable.widget_bg))
            .padding(12.dp)
            .clickable(actionStartActivity<MainActivity>()),
    ) {
        Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("UPI SPEND · TODAY", style = mono(T.TextSecondary, 11.sp))
            Spacer(GlanceModifier.defaultWeight())
            Text(data.month.month.name.take(3), style = mono(T.TextSecondary, 11.sp))
        }
        Text(
            InrFormat.format(data.todayPaise, showPaise = false),
            style = TextStyle(color = ColorProvider(T.TextPrimary), fontSize = 26.sp, fontWeight = FontWeight.Bold),
        )

        LinearProgressIndicator(
            progress = data.burn,
            modifier = GlanceModifier.fillMaxWidth().height(4.dp),
            color = ColorProvider(burnColor),
            backgroundColor = ColorProvider(T.Elevated),
        )
        Spacer(GlanceModifier.height(3.dp))
        Text(
            if (data.budgetPaise == null) {
                "MONTH ${InrFormat.format(data.monthPaise, false)} · NO BUDGET"
            } else {
                "MONTH ${InrFormat.format(data.monthPaise, false)} / ${InrFormat.format(data.budgetPaise, false)}"
            },
            style = mono(burnColor, 11.sp),
        )
        Spacer(GlanceModifier.height(6.dp))

        val latest = data.latest
        if (latest == null) {
            Text("No PhonePe, Paytm or GPay captures yet.", style = body(T.TextSecondary, 12.sp))
        } else {
            val credit = latest.direction == TxDirection.CREDIT
            Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("[${latest.sourceApp.tag}]", style = mono(T.TextSecondary, 10.sp, bold = true))
                Spacer(GlanceModifier.width(6.dp))
                Text(latest.merchantName, style = body(T.TextPrimary, 13.sp), maxLines = 1, modifier = GlanceModifier.defaultWeight())
                Text(
                    (if (credit) "+" else "−") + InrFormat.format(latest.amountInPaise),
                    style = body(if (credit) T.Emerald else T.TextPrimary, 13.sp),
                )
            }
        }
    }
}
