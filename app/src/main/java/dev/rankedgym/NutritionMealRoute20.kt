package dev.rankedgym

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Older archive rows may carry both water and manual nutrition. Don't lose either component. */
internal fun legacyFoodForUi20(row:Entry):Boolean =
    water21KeepForFoodRoute(row)

internal fun legacyFoodPortionForCopy20(row:Entry,unnamed:String):MealPortionSnapshot20? =
    if(!legacyFoodForUi20(row)) null else MealPortionSnapshot20.manual(row.name.ifBlank{unnamed},
        FoodMacrosSnapshot20(row.kcal.toDouble(),row.protein,row.fat,row.carbs))

@Composable
internal fun NutritionMealRoute20(s:State, dao:FoodJournal20, today:LocalDate, settings:ProfileSettings14,
    profile:Profile14?=null, openSupplements:Boolean=false, onOpenSupplements:()->Unit={}
) {
    val context=LocalContext.current
    val scope=rememberCoroutineScope()
    val db=remember(context) { GymDb.get(context) }
    val recipes=remember(db) { db.recipeDao21() }
    val supplements=remember(db) { db.supplements21() }
    val recipeVersions by remember(recipes) { recipes.recipes21() }.collectAsState(emptyList())
    val supplementEvents by remember(supplements) { supplements.supplementEvents21() }.collectAsState(emptyList())
    val meals by remember(dao) { dao.meals20() }.collectAsState(emptyList())
    val templates by remember(dao) { dao.templates20() }.collectAsState(emptyList())
    val goals by remember(dao) { dao.goals20() }.collectAsState(emptyList())
    var selectedDay by rememberSaveable { mutableStateOf<String?>(null) }
    val day=waterDate21(today,selectedDay)
    val dayState=day.toString()
    fun selectDay(target:LocalDate) {
        selectedDay=target.takeUnless { it==today }?.toString()
    }
    var recipeDay by rememberSaveable { mutableStateOf<String?>(null) }
    var mealDraftDay by rememberSaveable { mutableStateOf<String?>(null) }
    var showMicros by rememberSaveable { mutableStateOf(false) }
    var showSupplements by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(openSupplements) {
        if(openSupplements) { showSupplements=true; onOpenSupplements() }
    }
    val activeMeals=meals.filter { it.day==dayState && it.deletedAtMs==null }
    val legacy=s.entries.filter { it.day==dayState }
    val legacyFood=legacy.filter(::legacyFoodForUi20)
    val total=dailyFood20(dayState,meals,legacy).withSupplementEnergy21(supplementEnergy21(supplementEvents,dayState))
    val savedGoal=foodGoalForDay20(goals,dayState)
    val goal=if(savedGoal!=null) savedGoal.macros else FoodMacrosSnapshot20(energyKcal=settings.calorieGoal.takeIf { it>0 }?.toDouble())

    var editorId by rememberSaveable { mutableStateOf<String?>(null) }
    val editor=meals.firstOrNull { it.id==editorId && it.deletedAtMs==null }
    var pickDay by rememberSaveable { mutableStateOf(false) }
    var foodTemplate by remember { mutableStateOf<Meal20?>(null) }
    var transfer by remember { mutableStateOf<Pair<Meal20,String>?>(null) }
    var delete by remember { mutableStateOf<Meal20?>(null) }
    var oldDelete by remember { mutableStateOf<Entry?>(null) }
    var newMeal by rememberSaveable { mutableStateOf(false) }
    var showTemplates by rememberSaveable { mutableStateOf(false) }
    var goalDraftDay by rememberSaveable { mutableStateOf<String?>(null) }
    var copyDay by rememberSaveable { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var undo by rememberSaveable { mutableStateOf<String?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }
    val saveError=tr("Не удалось сохранить. Проверь данные или открой запись снова.","Could not save. Check the fields or reopen the entry.")
    val stale=tr("Отмена недоступна: запись после этого изменилась.", "Cannot undo: the entry has changed since then.")
    fun perform(action:suspend ()->Unit) {
        if(busy) return
        busy=true; notice=null
        scope.launch {
            try {
                action()
                refreshWidgets(context)
            } catch(e:CancellationException) { throw e }
            catch(_:Exception) { notice=saveError }
            finally { busy=false }
        }
    }
    fun gesture(action:suspend (String)->FoodWriteResult20,done:()->Unit={}) {
        val op=foodId20()
        perform {
            val result=action(op)
            if(result.applied) { undo=op;done() }
            else notice=saveError
        }
    }
    val kcal=tr("ккал","kcal")
    val g=tr("г","g")
    Page(tr("Питание","Nutrition")) {
        WrapActions {
            if(day.year>1 || day.dayOfYear>1) Pill(tr("Предыдущий день","Previous day")) { selectDay(day.minusDays(1)) }
            Txt(if(day==today) tr("Сегодня","Today") else localWaterDate21(day,LocalEnglish.current),16,bold=true)
            if(day<today) Pill(tr("Следующий день","Next day")) { selectDay(day.plusDays(1)) }
            if(day!=today || selectedDay!=null) Pill(tr("Сегодня","Today")) {selectedDay=null}
            Pill(tr("К дате","Go to date")) { pickDay=true }
        }
        Panel {
            FoodTotal20(tr("Энергия","Energy"),total.energyKcal,goal.energyKcal,kcal)
            FoodTotal20(tr("Белки","Protein"),total.proteinG,goal.proteinG,g)
            FoodTotal20(tr("Жиры","Fat"),total.fatG,goal.fatG,g)
            FoodTotal20(tr("Углеводы","Carbs"),total.carbsG,goal.carbsG,g)
            Primary(tr("Добавить приём пищи","Add meal"),!busy) { mealDraftDay=dayState; newMeal=true }
            WrapActions {
                Pill(tr("Рецепты","Recipes")) { recipeDay=dayState }
                Pill(tr("Витамины и минералы","Vitamins and minerals")) { showMicros=true }
                Pill(tr("Добавки","Supplements")) { showSupplements=true }
            }
            WrapActions {
                Pill(tr("Шаблоны","Templates")) {showTemplates=true}
                Pill(tr("Вчерашний день","Copy yesterday")) {copyDay=true}
                Pill(tr("Цели КБЖУ","Nutrition goals")) { goalDraftDay=dayState }
                undo?.let { op -> Pill(tr("Отменить последнее действие","Undo last action")) {
                    perform {
                        val result=dao.undoFood20(op)
                        if(result==FoodUndoResult20.UNDONE || result==FoodUndoResult20.ALREADY_UNDONE) undo=null
                        else notice=stale
                    }
                } }
            }
            notice?.let { Txt(it,14,Accent) }
        }
        Water21Panel(s.entries,settings,day,selectedDay==null,::selectDay)
        if(activeMeals.isEmpty() && legacy.isEmpty()) Txt(tr("На эту дату записей нет.","No entries on this date."),14,Muted)
        activeMeals.forEach { meal ->
            Panel {
                Txt(meal.category,19,bold=true)
                meal.portions.forEach { p ->
                    Txt(p.name,15,bold=true)
                    val unitLabel=p.unit?.let { foodUnitLabel20(it) }
                    val amount=if(unitLabel!=null && p.amount!=null) p.amount.fmt()+" "+unitLabel else tr("КБЖУ вручную","Manual macros")
                    PairLine(amount,p.macros.energyKcal?.let { it.fmt()+" "+kcal } ?: "—")
                    p.preparation?.let { Txt(it,13,Muted) }
                }
                WrapActions {
                    Pill(tr("Изменить","Edit")) {editorId=meal.id}
                    Pill(tr("Копировать","Copy")) {transfer=meal to "COPY"}
                    Pill(tr("Перенести","Move")) {transfer=meal to "MOVE"}
                    Pill(tr("Сохранить шаблон","Save template")) {foodTemplate=meal}
                    Pill(tr("В корзину","Trash")) {delete=meal}
                }
            }
        }
        if(legacyFood.isNotEmpty()) Txt(tr("Ручные записи прежнего дневника","Legacy manual entries"),17,bold=true)
        legacyFood.forEach { row ->
            Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                androidx.compose.foundation.layout.Box(Modifier.weight(1f)) {
                    Column {
                        if(legacyFoodForUi20(row)) {
                            PairLine(row.name.ifBlank{tr("КБЖУ вручную","Manual macros")},row.kcal.toString()+" "+kcal)
                            if(row.protein!=0.0 || row.fat!=0.0 || row.carbs!=0.0)
                                PairLine(tr("Б / Ж / У, г","P / F / C, g"),
                                    listOf(row.protein,row.fat,row.carbs).joinToString(" / "){it.fmt()})
                        }

                    }
                }
                Orb(Mark.CLOSE,tr("Удалить старую запись","Delete legacy entry")) {oldDelete=row}
            }
        }
    }
    recipeDay?.let { forDay ->
        RecipeRoute21(recipes,dao,LocalDate.parse(forDay),{ recipeDay=null }) { refreshWidgets(context) }
    }
    if(showMicros) MicroDetails21(dayState,meals,s.entries,
        recipeIngredients=remember(recipeVersions){ { portion -> ingredientsForPortion21(portion,recipeVersions) } },
    ) { showMicros=false }
    if(showSupplements) SupplementsScreen21(supplements,today) { showSupplements=false; refreshWidgets(context) }
    if(pickDay) Sheet(tr("Открыть дату","Open date"),{pickDay=false}) {
        var selected by rememberSaveable(dayState) { mutableStateOf(dayState) }
        Field(tr("Дата ГГГГ-ММ-ДД","Date YYYY-MM-DD"),selected) { selected=it.take(10) }
        Primary(tr("Открыть","Open"),validDay20(selected)) {
            selectedDay=selected.takeUnless { it==today.toString() }
            editorId=null
            pickDay=false
        }
    }
    if(newMeal || editor!=null) key(editor?.id,editor?.day ?: mealDraftDay ?: dayState) {
        MealEditor20(dao,editor?.day ?: mealDraftDay ?: dayState,editor, {if(!busy){editorId=null;newMeal=false;mealDraftDay=null}}) { row ->
            gesture({ op ->
                val result=dao.saveMeal20(row,op)
                if(result.applied) row.portions.mapNotNull { it.productKey }.distinct().forEach { key ->
                    try { dao.rememberFood20(key) }
                    catch(e: CancellationException) { throw e }
                    catch(_: Exception) { /* The meal already saved. Recent list is optional. */ }
                }
                result
            }) {editorId=null;newMeal=false;mealDraftDay=null}
        }
    }
    goalDraftDay?.let { forDay ->
        val draftGoal=foodGoalForDay20(goals,forDay)?.macros
            ?: FoodMacrosSnapshot20(energyKcal=settings.calorieGoal.takeIf { it>0 }?.toDouble())
        GoalEditor20(forDay,draftGoal,profile,s.bodyMeasurements,{ goalDraftDay=null }) { value ->
            perform { dao.saveGoal20(ManualFoodGoal20(day=forDay,macros=value));goalDraftDay=null }
        }
    }
    if(showTemplates) Sheet(tr("Шаблоны приёмов","Meal templates"),{showTemplates=false}) {
        if(templates.isEmpty()) Txt(tr("Сохрани шаблон из любого записанного приёма.","Save a template from a recorded meal."),14,Muted)
        templates.forEach { t ->
            Panel {
                PairLine(t.name,t.portions.size.toString())
                Pill(tr("Применить к ","Apply to ")+dayState) {
                    gesture({op->dao.applyTemplate20(t.id,dayState,op)}) {showTemplates=false}
                }
            }
        }
    }
    foodTemplate?.let { meal ->
        Sheet(tr("Сохранить как шаблон","Save as template"),{foodTemplate=null}) {
            var name by rememberSaveable(meal.id) {mutableStateOf(meal.category)}
            Field(tr("Название","Name"),name){name=it.take(80)}
            Primary(tr("Сохранить","Save"),!busy && name.isNotBlank()){
                perform{dao.saveTemplate20(MealTemplate20(name=name.trim(),category=meal.category,portions=meal.portions));foodTemplate=null}
            }
        }
    }
    transfer?.let { (entry,action) ->
        Sheet(if(action=="COPY")tr("Копировать приём","Copy meal") else tr("Перенести приём","Move meal"),{transfer=null}) {
            var target by rememberSaveable(entry.id,action) { mutableStateOf(today.toString()) }
            PairLine(entry.category,entry.day)
            Field(tr("На дату ГГГГ-ММ-ДД","To YYYY-MM-DD"),target){target=it.take(10)}
            Primary(tr("Подтвердить","Confirm"),!busy && validDay20(target) && (action=="COPY" || target!=entry.day)) {
                gesture({op->if(action=="COPY")dao.copyMeal20(entry.id,target,op) else dao.moveMeal20(entry.id,target,op)}) {
                    selectedDay=target.takeUnless { it==today.toString() };transfer=null
                }
            }
        }
    }
    if(copyDay) {
        val previous=day.minusDays(1).toString()
        val priorMeals=meals.filter{it.day==previous && it.deletedAtMs==null}
        val priorLegacy=s.entries.filter{it.day==previous && legacyFoodForUi20(it)}
        var includeManual by rememberSaveable(dayState) {mutableStateOf(false)}
        val manualLabel=tr("Ручной ввод","Manual entry")
        Sheet(tr("Скопировать вчерашний день","Copy previous day"),{copyDay=false}) {
            PairLine(previous,dayState)
            PairLine(tr("Приёмы","Meals"),priorMeals.size.toString())
            if(priorLegacy.isNotEmpty()) Pill(tr("Добавить ручные записи: ","Include manual entries: ")+priorLegacy.size,includeManual) {
                includeManual=!includeManual
            }
            Txt(tr("Копия добавляется к выбранной дате. Вода не переносится.",
                "Copies are added to the selected day. Water isn't copied."),14,Muted)
            Primary(tr("Подтвердить копирование","Confirm copy"),!busy && (priorMeals.isNotEmpty() || includeManual && priorLegacy.isNotEmpty())) {
                val old=if(includeManual) priorLegacy.mapNotNull { legacyFoodPortionForCopy20(it,manualLabel) }
                    else emptyList()
                gesture({op->dao.copyDay20(previous,dayState,op,now(),old,manualLabel)}) {copyDay=false}
            }
        }
    }
    delete?.let { meal ->
        Sheet(tr("В корзину?","Move to Trash?"), {delete=null}) {
            Txt(meal.category)
            Primary(tr("Подтвердить","Confirm"),!busy){gesture({op->dao.trashMeal20(meal.id,op)}){delete=null}}
        }
    }
    oldDelete?.let { row ->
        Sheet(tr("Удалить старую запись?","Delete legacy entry?"),{oldDelete=null}) {
            if(row.water>0) Txt(tr("Вода из этой записи останется в дневнике.",
                "Water from this entry will stay in the diary."),14,Muted)
            Primary(tr("Удалить","Delete"),!busy) {
                perform {
                    if(!Water21Commands(db).dropLegacyFood(row)) notice=stale
                    oldDelete=null
                }
            }
        }
    }
}

@Composable private fun FoodTotal20(title:String,value:FoodNutrientTotal20,target:Double?,unit:String) {
    val amounts=value.known.fmt()+" "+unit
    PairLine(title,if(value.complete) amounts else tr("Известно: ","Known: ")+amounts+" · "+value.unknownCount+
        tr(" без данных"," unknown"))
    if(target!=null && value.complete) {
        val gap=target-value.known
        PairLine(if(gap<0)tr("Выше цели","Above goal") else tr("Остаток","Remaining"),kotlin.math.abs(gap).fmt()+" "+unit)
    }
}
