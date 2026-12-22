package dev.rankedgym

import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

@Composable
internal fun SeriesActivityBinding23(dao: SeriesDao23, achievements: AchievementJournal23, day: LocalDate, planRevision: Int, book: ExerciseBook) {
    val ctx=LocalContext.current
    val prefs=ctx.prefs()
    LaunchedEffect(dao,day,planRevision) {
        try {
            val workspace=withContext(Dispatchers.IO){readSeriesWorkspace23(prefs,book)}
            dao.captureSeriesPlan23(day,workspace,dao.latestPlan23()?.freeTarget)
            refreshWidgets(ctx)
        } catch (c: CancellationException) { throw c }
        catch (_: Exception) { android.util.Log.w("RankedGym","Week series capture failed") }
    }
    LaunchedEffect(achievements) {
        achievements.observeUnlockInputs23().conflate().collect {
            try { achievements.reconcileFromJournal23(System.currentTimeMillis()) }
            catch (c: CancellationException) { throw c }
            catch (_: Exception) { android.util.Log.w("RankedGym","Could not reconcile achievement state") }
        }
    }
}

@Composable
internal fun WeeklySeriesPanel23(dao: SeriesDao23,s: State,day: LocalDate,book: ExerciseBook) {
    val ctx=LocalContext.current
    val rows by remember(dao){dao.observeSeries23()}.collectAsState(initial=emptyList())
    var show by rememberSaveable { mutableStateOf(false) }
    var nextGoal by rememberSaveable { mutableStateOf<Int?>(null) }
    var error by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    val scope=rememberCoroutineScope()
    val series by produceState<SeriesSummary23?>(null,rows,s.history,day){
        value=withContext(Dispatchers.Default){seriesSummary23(SeriesPortable23(rows=rows),s.history,day)}
    }
    val week=series?.current ?: return
    fun change(action:suspend ()->Unit) {
        if(busy)return
        busy=true;error=false
        scope.launch {
            try { action();refreshWidgets(ctx) }
            catch(c:CancellationException){ throw c }
            catch(_:Exception){error=true}
            finally {busy=false}
        }
    }
    val en=LocalEnglish.current
    fun text(ru:String,eng:String)=if(en) eng else ru
    fun label(status:SeriesStatus23)=when(status) {
        SeriesStatus23.NO_GOAL->text("Без цели","No goal")
        SeriesStatus23.OPEN->text("В процессе","In progress")
        SeriesStatus23.COMPLETE->text("Готово","Complete")
        SeriesStatus23.FROZEN->text("Заморожена","Frozen")
        SeriesStatus23.MISSED->text("Пропущена","Missed")
    }
    val weekly=if(week.target>0) "${week.done}/${week.target}" else label(week.status)
    Pill(tr("Серия · ","Weekly streak · ")+weekly) {show=true}
    if(show) Sheet(tr("Серия недель","Weekly streak"),{if(!busy)show=false}){
        PairLine(tr("Эта неделя","This week"),weekly)
        PairLine(tr("Текущая серия","Current streak"),series?.streak?.toString() ?: "—")
        PairLine(tr("Самая длинная","Longest streak"),series?.longest?.toString() ?: "—")
        Txt(tr("Отдых и недели без цели не прерывают серию. Перенос считается в неделе новой даты.","Rest and weeks without a goal do not break a streak. A rescheduled workout counts in the destination week."),13,Muted)
        if(week.deload) Txt(tr("Разгрузочная неделя","Deload week"),13,Muted)
        if(week.status!=SeriesStatus23.NO_GOAL && week.status!=SeriesStatus23.COMPLETE){
            val frozen=week.status==SeriesStatus23.FROZEN
            Pill(if(frozen)tr("Снять заморозку","Unfreeze this week") else tr("Заморозить неделю","Freeze this week"),frozen){
                change {dao.freezeWeek23(week.monday,day,!frozen)}
            }
        }
        Txt(tr("Цель в свободном режиме","Free-mode target"),16,bold=true)
        Txt(tr("Не меняет дни фиксированной программы. Изменение действует с сегодняшнего дня.","Does not change a fixed programme. Changes apply from today."),13,Muted)
        WrapActions { (0..7).forEach { v -> Pill(if(v==0)tr("Без цели","No goal") else v.toString(),nextGoal==v){nextGoal=v} } }
        val goal=nextGoal
        if(goal!=null) Primary(tr("Подтвердить цель","Confirm target"),!busy){
            change {
                val workspace=withContext(Dispatchers.IO){readSeriesWorkspace23(ctx.prefs(),book)}
                dao.captureSeriesPlan23(day,workspace,goal.takeIf{it>0})
                nextGoal=null
            }
        }
        if(error) Txt(tr("Не удалось сохранить. Повтори.","Could not save. Try again."),13,Muted)
        series?.weeks?.takeLast(5)?.asReversed()?.forEach {
            PairLine(it.monday.toString(),if(it.target>0) "${it.done}/${it.target} · "+label(it.status) else label(it.status))
        }
    }
}
