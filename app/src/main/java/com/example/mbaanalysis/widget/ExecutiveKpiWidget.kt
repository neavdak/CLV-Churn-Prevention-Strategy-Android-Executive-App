package com.example.mbaanalysis.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.widget.RemoteViews
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.LocalSize
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.glance.background
import androidx.glance.currentState
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.color.ColorProvider as GlanceColorProvider
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import com.example.mbaanalysis.MainActivity
import com.example.mbaanalysis.R
import com.example.mbaanalysis.data.preferences.CachedExecutiveKpis
import com.example.mbaanalysis.data.preferences.UserPreferencesRepository

object ExecutiveWidgetKeys {
    val DATASET = stringPreferencesKey("w_dataset")
    val REV_AT_RISK = stringPreferencesKey("w_rev_at_risk")
    val NET_SAVED = stringPreferencesKey("w_net_saved")
    val VIP_COUNT = intPreferencesKey("w_vip_count")
    val SAVE_RATE = stringPreferencesKey("w_save_rate")
    val REVISION = intPreferencesKey("w_revision")

    val OPEN_VIP_TARGETS_PARAM = ActionParameters.Key<Boolean>("open_vip_targets")
}

class ExecutiveKpiWidget : GlanceAppWidget() {

    companion object {
        private val SMALL = DpSize(160.dp, 110.dp)
        private val MEDIUM = DpSize(250.dp, 110.dp)
        private val WIDE = DpSize(320.dp, 180.dp)

        suspend fun pushUpdate(context: Context, kpis: CachedExecutiveKpis) {
            val manager = GlanceAppWidgetManager(context)
            val glanceIds = manager.getGlanceIds(ExecutiveKpiWidget::class.java)
            val widget = ExecutiveKpiWidget()
            for (glanceId in glanceIds) {
                updateAppWidgetState(context, glanceId) { prefs ->
                    prefs[ExecutiveWidgetKeys.DATASET] = kpis.datasetLabel
                    prefs[ExecutiveWidgetKeys.REV_AT_RISK] = kpis.revenueAtRiskFormatted
                    prefs[ExecutiveWidgetKeys.NET_SAVED] = kpis.netSavedFormatted
                    prefs[ExecutiveWidgetKeys.VIP_COUNT] = kpis.vipAtRiskCount
                    prefs[ExecutiveWidgetKeys.SAVE_RATE] = kpis.saveRateLabel
                    prefs[ExecutiveWidgetKeys.REVISION] = kpis.revision
                }
                widget.update(context, glanceId)
            }
        }
    }

    override val sizeMode: SizeMode = SizeMode.Responsive(setOf(SMALL, MEDIUM, WIDE))

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val initialKpis = runCatching { UserPreferencesRepository(context).readCachedKpis() }
            .getOrDefault(CachedExecutiveKpis())

        provideContent {
            val prefs = currentState<Preferences>()
            val dataset = prefs[ExecutiveWidgetKeys.DATASET] ?: initialKpis.datasetLabel
            val revAtRisk = prefs[ExecutiveWidgetKeys.REV_AT_RISK] ?: initialKpis.revenueAtRiskFormatted
            val netSaved = prefs[ExecutiveWidgetKeys.NET_SAVED] ?: initialKpis.netSavedFormatted
            val vipCount = prefs[ExecutiveWidgetKeys.VIP_COUNT] ?: initialKpis.vipAtRiskCount
            val saveRate = prefs[ExecutiveWidgetKeys.SAVE_RATE] ?: initialKpis.saveRateLabel
            ExecutiveWidgetContent(
                dataset = dataset,
                revAtRisk = revAtRisk,
                netSaved = netSaved,
                vipCount = vipCount,
                saveRate = saveRate,
            )
        }
    }

    override fun onCompositionError(
        context: Context,
        glanceId: GlanceId,
        appWidgetId: Int,
        throwable: Throwable,
    ) {
        val fallback = RemoteViews(context.packageName, R.layout.widget_error_fallback)
        AppWidgetManager.getInstance(context).updateAppWidget(appWidgetId, fallback)
    }
}

private fun solidColor(color: Color) = GlanceColorProvider(day = color, night = color)

@Composable
private fun ExecutiveWidgetContent(
    dataset: String,
    revAtRisk: String,
    netSaved: String,
    vipCount: Int,
    saveRate: String,
) {
    val size = LocalSize.current
    val isCompact = size.width < 220.dp
    val openVipAction = actionStartActivity<MainActivity>(
        actionParametersOf(ExecutiveWidgetKeys.OPEN_VIP_TARGETS_PARAM to true),
    )

    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .background(solidColor(Color(0xFF1E1B4B)))
            .cornerRadius(20.dp)
            .padding(14.dp)
            .clickable(openVipAction),
        verticalAlignment = Alignment.Vertical.CenterVertically,
    ) {
        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.Vertical.CenterVertically,
        ) {
            Column(modifier = GlanceModifier.defaultWeight()) {
                Text(
                    text = "CLV & CHURN STRATEGY",
                    style = TextStyle(
                        color = solidColor(Color(0xFF94A3B8)),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                )
                Text(
                    text = dataset,
                    style = TextStyle(
                        color = solidColor(Color.White),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                    ),
                    maxLines = 1,
                )
            }
            Text(
                text = "↻",
                style = TextStyle(
                    color = solidColor(Color(0xFF5EEAD4)),
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                ),
                modifier = GlanceModifier
                    .padding(horizontal = 6.dp, vertical = 2.dp)
                    .clickable(actionRunCallback<RefreshExecutiveWidgetAction>()),
            )
        }

        Spacer(modifier = GlanceModifier.height(10.dp))

        Row(modifier = GlanceModifier.fillMaxWidth()) {
            WidgetMetricTile(
                label = "REV AT RISK",
                value = revAtRisk,
                accent = Color(0xFFFB7185),
                modifier = GlanceModifier.defaultWeight(),
            )
            Spacer(modifier = GlanceModifier.width(8.dp))
            WidgetMetricTile(
                label = "VIP AT-RISK",
                value = "$vipCount",
                accent = Color(0xFFFBBF24),
                modifier = GlanceModifier.defaultWeight(),
            )
            if (!isCompact) {
                Spacer(modifier = GlanceModifier.width(8.dp))
                WidgetMetricTile(
                    label = "NET SAVED",
                    value = netSaved,
                    accent = Color(0xFF34D399),
                    modifier = GlanceModifier.defaultWeight(),
                )
            }
        }

        if (size.height >= 150.dp) {
            Spacer(modifier = GlanceModifier.height(8.dp))
            Row(
                modifier = GlanceModifier
                    .fillMaxWidth()
                    .background(solidColor(Color(0xFF312E81)))
                    .cornerRadius(12.dp)
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.Vertical.CenterVertically,
            ) {
                Text(
                    text = "Save Rate: $saveRate",
                    style = TextStyle(
                        color = solidColor(Color(0xFFE2E8F0)),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                    ),
                    modifier = GlanceModifier.defaultWeight(),
                )
                Text(
                    text = "Open VIP Queue →",
                    style = TextStyle(
                        color = solidColor(Color(0xFF5EEAD4)),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                )
            }
        }
    }
}

@Composable
private fun WidgetMetricTile(
    label: String,
    value: String,
    accent: Color,
    modifier: GlanceModifier = GlanceModifier,
) {
    Column(
        modifier = modifier
            .background(solidColor(Color(0xFF282560)))
            .cornerRadius(12.dp)
            .padding(8.dp),
    ) {
        Text(
            text = label,
            style = TextStyle(
                color = solidColor(Color(0xFFCBD5E1)),
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold,
            ),
            maxLines = 1,
        )
        Spacer(modifier = GlanceModifier.height(2.dp))
        Text(
            text = value,
            style = TextStyle(
                color = solidColor(accent),
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
            ),
            maxLines = 1,
        )
    }
}

/**
 * Zero-argument Glance ActionCallback kept under R8 via proguard-rules.pro.
 */
class RefreshExecutiveWidgetAction : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters,
    ) {
        val kpis = UserPreferencesRepository(context).readCachedKpis()
        ExecutiveKpiWidget.pushUpdate(context, kpis)
    }
}

class ExecutiveKpiWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = ExecutiveKpiWidget()
}
