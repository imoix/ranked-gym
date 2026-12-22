package dev.rankedgym

import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.time.LocalDate

@Composable
private fun RecipeTotalsPanel21(value:RecipeMacroCoverage21) {
    fun display(v:RecipeKnownSubtotal21,unit:String):String = when {
        v.exact!=null -> v.known.fmt()+" "+unit
        v.known>0 -> v.known.fmt()+" "+unit+" + ?"
        else -> "?"
    }
    val grams=tr("г","g")
    PairLine(tr("Энергия","Energy"),display(value.energyKcal,tr("ккал","kcal")))
    PairLine(tr("Белки","Protein"),display(value.proteinG,grams))
    PairLine(tr("Жиры","Fat"),display(value.fatG,grams))
    PairLine(tr("Углеводы","Carbs"),display(value.carbsG,grams))
    if(listOf(value.energyKcal,value.proteinG,value.fatG,value.carbsG).any { it.unknownIngredients>0 })
        Txt(tr("? — у части ингредиентов нет данных. Видимый подытог не заменяет полный.",
            "? means some ingredients have no data. A known subtotal is not a complete total."),13,Muted)
}

@Composable
fun RecipeRoute21(dao:RecipeDao21,food:FoodJournal20,day:LocalDate,close:()->Unit,onLogged:()->Unit={}) {
    val versions by remember(dao) { dao.recipes21() }.collectAsState(emptyList())
    val latest=remember(versions) {
        versions.groupBy { it.recipeId }.values.mapNotNull { it.maxByOrNull(RecipeVersion21::version) }
            .sortedByDescending(RecipeVersion21::writtenAtMs)
    }
    var selectedId by rememberSaveable { mutableStateOf<String?>(null) }
    var selectedVersion by rememberSaveable { mutableIntStateOf(0) }
    var editor by rememberSaveable { mutableStateOf<String?>(null) }
    var portionOpen by rememberSaveable { mutableStateOf(false) }
    var copyOpen by rememberSaveable { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }
    val scope=rememberCoroutineScope()
    val context=LocalContext.current
    val selected=versions.firstOrNull { it.recipeId==selectedId && it.version==selectedVersion }
    val error=tr("Не удалось сохранить. Проверь поля и попробуй ещё раз.","Could not save. Check the fields and retry.")
    val obsolete=tr("У рецепта уже новая версия. Открой её перед правкой.","A newer revision exists. Open it before editing.")
    val recorded=tr("Рецепт добавлен в дневник.","Recipe logged.")
    fun choose(v:RecipeVersion21) { selectedId=v.recipeId;selectedVersion=v.version }
    fun submit(work:suspend ()->Unit) {
        if(busy)return
        busy=true;status=null
        scope.launch {
            try { work() }
            catch(e:CancellationException){throw e}
            catch(_:Exception){status=error}
            finally { busy=false }
        }
    }
    Sheet(tr("Рецепты","Recipes"),{ if(!busy)close() }) {
        if(selected==null) {
            if(latest.isEmpty()) Txt(tr("Пока нет рецептов.","No recipes yet."),14,Muted)
            Primary(tr("Новый рецепт","New recipe"),!busy){editor="new"}
            latest.forEach { r ->
                PairLine(r.title,tr("Версия","Version")+" "+r.version)
                Pill(tr("Открыть","Open")) { choose(r) }
            }
        } else {
            val current=latest.firstOrNull { it.recipeId==selected.recipeId }?.version
            val calc=remember(selected) { selected.calculation() }
            Pill(tr("К рецептам","Back to recipes")) { selectedId=null;selectedVersion=0 }
            Txt(selected.title,22,bold=true)
            PairLine(tr("Версия","Version"),selected.version.toString())
            PairLine(tr("Ингредиенты","Ingredients"),calc.ingredientGrams.fmt()+tr(" г"," g"))
            PairLine(tr("Готовый выход","Cooked yield"),calc.cookedGrams.fmt()+tr(" г"," g"))
            PairLine(tr("Порций","Servings"),calc.servingCount.toString())
            Panel {
                Txt(tr("На 100 г готового","Per 100 g cooked"),16,bold=true)
                RecipeTotalsPanel21(calc.per100Grams)
            }
            Panel {
                Txt(tr("На порцию","Per serving")+" · "+calc.gramsPerServing.fmt()+tr(" г"," g"),16,bold=true)
                RecipeTotalsPanel21(calc.perServing)
            }
            WrapActions {
                if(current==selected.version) Pill(tr("Новая версия","New revision")) { if(!busy)editor="revise" }
                Pill(tr("Копировать рецепт","Copy recipe")) { if(!busy)copyOpen=true }
            }
            selected.ingredients.forEach { ingredient ->
                PairLine(ingredient.name,ingredient.grams!!.fmt()+tr(" г"," g"))
            }
            Primary(tr("Записать порцию","Log a portion"),!busy){portionOpen=true}
            val history=versions.filter { it.recipeId==selected.recipeId }.sortedByDescending { it.version }
            if(history.size>1) {
                Txt(tr("История версий","Revision history"),16,bold=true)
                var shown by rememberSaveable(selected.recipeId) { mutableIntStateOf(30) }
                WrapActions { history.take(shown).forEach { r ->
                    Pill("v"+r.version,selected.version==r.version){choose(r)}
                } }
                if(history.size>shown) Pill(tr("Более ранние версии","Older revisions")) {
                    shown=(shown+30).coerceAtMost(history.size)
                }
            }
        }
        status?.let { Txt(it,14,Muted) }
    }
    if(editor!=null && (editor=="new" || selected!=null)) {
        val base=selected.takeIf { editor!="new" }
        RecipeEditor21(food,base,{if(!busy)editor=null},busy) { draft ->
            submit {
                val saved=dao.saveRevision21(draft,base?.version ?: 0)
                if(saved==null){status=obsolete;editor=null}
                else {choose(saved);editor=null}
            }
        }
    }
    if(copyOpen && selected!=null) RecipeCopy21(selected,{if(!busy)copyOpen=false},busy) { id,title ->
        submit {
            val saved=dao.copyRecipe21(selected.recipeId,selected.version,id,title)
            if(saved==null)status=error
            else {choose(saved);copyOpen=false}
        }
    }
    if(portionOpen && selected!=null) RecipeMeal21(selected,day,{if(!busy)portionOpen=false},busy) { meal,op ->
        submit {
            val saved=food.saveMeal20(meal,op)
            if(saved.mealIds.isEmpty())status=error
            else {
                refreshWidgets(context)
                portionOpen=false
                status=recorded
                onLogged()
            }
        }
    }
}

@Composable
private fun RecipeCopy21(recipe:RecipeVersion21,close:()->Unit,busy:Boolean,save:(String,String)->Unit) {
    val copySuffix=tr(" — копия"," — copy")
    var title by rememberSaveable(recipe.recipeId,recipe.version) {
        mutableStateOf(recipe.title.take(120-copySuffix.length)+copySuffix)
    }
    val id=rememberSaveable(recipe.recipeId,recipe.version){recipeId21()}
    val valid=title.isNotBlank() && title.none(Char::isISOControl)
    Sheet(tr("Копия рецепта","Copy recipe"),close) {
        Field(tr("Название копии","Copy name"),title){title=it.take(120)}
        Txt(tr("Копия начнётся с выбранной версии и дальше изменяется отдельно.",
            "The copy starts from the selected revision and can be edited independently."),14,Muted)
        Primary(tr("Создать копию","Create copy"),valid && !busy){save(id,title.trim())}
    }
}

@Composable
private fun RecipeMeal21(recipe:RecipeVersion21,day:LocalDate,close:()->Unit,busy:Boolean,
    save:(Meal20,String)->Unit) {
    var servings by rememberSaveable { mutableStateOf(true) }
    var amount by rememberSaveable { mutableStateOf("1") }
    val suggested=tr("Рецепт","Recipe")
    var category by rememberSaveable { mutableStateOf(suggested) }
    val mealId=rememberSaveable { foodId20() }
    val op=rememberSaveable { foodId20() }
    val value=amount.num()
    val draft=value?.let { runCatching { recipe.captureMealPortion(it,
        if(servings)FoodUnit20.PORTION else FoodUnit20.GRAM) }.getOrNull() }
    val valid=category.trim().isNotEmpty() && category.none(Char::isISOControl)
    Sheet(tr("В дневник","Log recipe"),close) {
        PairLine(tr("Рецепт","Recipe"),recipe.title+" · v"+recipe.version)
        PairLine(tr("Дата","Date"),day.toString())
        WrapActions {
            Pill(tr("Порции","Servings"),servings){if(!servings){servings=true;amount="1"}}
            Pill(tr("Граммы","Grams"),!servings){if(servings){servings=false;amount=""}}
        }
        Field(if(servings)tr("Количество порций","Number of servings") else tr("Граммы готового блюда","Cooked grams"),
            amount,number=true){amount=it.take(18)}
        Field(tr("Категория приёма","Meal category"),category){category=it.take(80)}
        if(draft!=null) {
            val calc=recipe.calculation()
            RecipeTotalsPanel21(if(servings)calc.forServings(value) else calc.forWeightGrams(value))
        }
        Primary(tr("Подтвердить запись","Confirm logging"),draft!=null && valid && !busy) {
            if(draft!=null && valid)
                save(Meal20(id=mealId,day=day.toString(),category=category.trim(),portions=listOf(draft)),op)
        }
    }
}
