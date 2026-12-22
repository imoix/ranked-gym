package dev.rankedgym

import android.app.PendingIntent
import android.appwidget.*
import android.content.*
import android.widget.RemoteViews
import androidx.room.withTransaction
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.roundToInt
import java.time.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first

internal data class FoodWidgetValue20(val summary:String,val progress:Int,val max:Int,val showProgress:Boolean)

internal fun foodWidgetValue20(
    totals:FoodDayTotals20,goal:ManualFoodGoal20?,fallbackKcal:Int,english:Boolean,
):FoodWidgetValue20 {
    val format=NumberFormat.getNumberInstance(if(english) Locale.ENGLISH else Locale.forLanguageTag("ru"))
        .apply { maximumFractionDigits=1;isGroupingUsed=false }
    fun amount(total:FoodNutrientTotal20) = when {
        total.complete -> format.format(total.known)
        total.known==0.0 -> "?"
        else -> format.format(total.known)+" + ?"
    }
    fun withGoal(total:FoodNutrientTotal20,target:Double?) =
        amount(total)+(target?.let { " / "+format.format(it) } ?: "")
    // A saved version with no kcal goal deliberately clears the previous fallback.
    val kcal=if(goal==null) fallbackKcal.toDouble().takeIf { it>0 } else goal.macros.energyKcal
    val max=kcal?.roundToInt() ?: 0
    val summary=withGoal(totals.energyKcal,kcal)+(if(english) " kcal" else " ккал")+"\n"+
        (if(english) "P " else "Б ")+withGoal(totals.proteinG,goal?.macros?.proteinG)+" · "+
        (if(english) "F " else "Ж ")+withGoal(totals.fatG,goal?.macros?.fatG)+" · "+
        (if(english) "C " else "У ")+withGoal(totals.carbsG,goal?.macros?.carbsG)
    return FoodWidgetValue20(summary,totals.energyKcal.known.roundToInt(),max,
        max>0 && totals.energyKcal.complete)
}

private val providers =
    listOf(
        KcalWidget::class.java,
        SeriesWidget::class.java,
    )

fun refreshWidgets(context: Context) {
    refreshWaterWidgets21(context)
    val manager = AppWidgetManager.getInstance(context)
    for (type in providers) {
        val component = ComponentName(context, type)
        if (manager.getAppWidgetIds(component).isNotEmpty())
            context.sendBroadcast(Intent("dev.rankedgym.UPDATE").setComponent(component))
    }
}

class WaterSmall : DashboardWidget()

class WaterWide : DashboardWidget()

class KcalWidget : DashboardWidget()

class SeriesWidget : DashboardWidget()

open class DashboardWidget : AppWidgetProvider() {
    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if(this is WaterSmall || this is WaterWide) {
            Water21Widgets.receive(context,javaClass,intent,goAsync())
            return
        }
        Widgets23.receive(context,javaClass,goAsync())
    }
}
