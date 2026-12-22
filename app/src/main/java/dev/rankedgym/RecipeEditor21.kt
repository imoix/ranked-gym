package dev.rankedgym

import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun RecipeEditor21(food:FoodJournal20,base:RecipeVersion21?,close:()->Unit,busy:Boolean,
    save:(RecipeVersion21)->Unit) {
    val id=rememberSaveable(base?.recipeId,base?.version){base?.recipeId ?: recipeId21()}
    var title by rememberSaveable(base?.recipeId,base?.version){mutableStateOf(base?.title.orEmpty())}
    var yieldText by rememberSaveable(base?.recipeId,base?.version) {
        mutableStateOf(base?.cookedGrams?.inputText().orEmpty())
    }
    var servings by rememberSaveable(base?.recipeId,base?.version) {
        mutableStateOf(base?.servingCount?.toString().orEmpty())
    }
    var encoded by rememberSaveable(base?.recipeId,base?.version) {
        mutableStateOf(ArrayList(base?.ingredients.orEmpty().map { recipeJson21.encodeToString(it) }))
    }
    val parts=remember(encoded) { encoded.map { recipeJson21.decodeFromString<MealPortionSnapshot20>(it) } }
    var pick by rememberSaveable { mutableStateOf(false) }
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    val draft=runCatching {
        RecipeVersion21(id,base?.version ?: 0,title.trim(),parts,requireNotNull(yieldText.num()),
            requireNotNull(servings.toIntOrNull()),copiedFrom=base?.copiedFrom).validated()
    }.getOrNull()
    fun accept(part:MealPortionSnapshot20,id:String? = null) {
        val next=recipeJson21.encodeToString(part)
        encoded=if(id==null) ArrayList(encoded+next)
            else ArrayList(encoded.mapIndexed { i,v -> if(parts[i].id==id)next else v })
    }
    Sheet(if(base==null)tr("Новый рецепт","New recipe") else tr("Новая версия рецепта","New recipe revision"),close) {
        Field(tr("Название","Name"),title){title=it.take(120)}
        Field(tr("Вес готового блюда, г","Cooked yield, g"),yieldText,number=true){yieldText=it.take(18)}
        Field(tr("Число порций","Serving count"),servings,number=true){servings=it.take(4)}
        Txt(tr("Укажи фактический вес после готовки: из массы ингредиентов он не выводится.",
            "Enter the measured cooked weight. It is not inferred from ingredient weights."),14,Muted)
        if(parts.size<100) Pill(tr("Взвешенный ингредиент","Weighed ingredient"),true){if(!busy)pick=true}
        parts.forEachIndexed { i,part ->
            PairLine(part.name,part.grams!!.fmt()+tr(" г"," g"))
            WrapActions {
                Pill(tr("Изменить граммы","Change grams")){if(!busy)editing=part.id}
                Pill(tr("Убрать","Remove")){if(!busy)encoded=ArrayList(encoded.filterIndexed { index,_ -> index!=i })}
            }
        }
        draft?.calculation()?.let { result ->
            PairLine(tr("Готовая порция","Cooked serving"),result.gramsPerServing.fmt()+tr(" г"," g"))
            val energy=result.batch.energyKcal
            PairLine(tr("Вся партия, ккал","Whole batch, kcal"),when {
                energy.exact!=null -> energy.known.fmt()
                energy.known>0 -> energy.known.fmt()+" + ?"
                else -> "?"
            })
        }
        Primary(tr("Сохранить версию","Save revision"),draft!=null && !busy){draft?.let(save)}
    }
    if(pick) RecipeIngredientPicker21(food,{pick=false}){accept(it);pick=false}
    val active=parts.firstOrNull { it.id==editing }
    if(active!=null) RecipeIngredientWeight21(active,{editing=null}){accept(it,active.id);editing=null}
}

@Composable
private fun RecipeIngredientWeight21(part:MealPortionSnapshot20,close:()->Unit,accept:(MealPortionSnapshot20)->Unit) {
    var grams by rememberSaveable(part.id){mutableStateOf(part.grams!!.inputText())}
    val actual=grams.num()
    val resized=actual?.let {
        runCatching { part.resize(if(part.unit==FoodUnit20.GRAM)it else part.amount!!*it/part.grams!!) }.getOrNull()
    }
    Sheet(part.name,close) {
        Field(tr("Фактическая масса, г","Measured grams"),grams,number=true){grams=it.take(18)}
        Txt(tr("Пересчёт берёт данные из сохранённого ингредиента, а не из обновлённого справочника.",
            "This uses the recorded ingredient facts, not updated catalogue data."),14,Muted)
        Primary(tr("Применить","Apply"),resized!=null){resized?.let(accept)}
    }
}

@Composable
private fun RecipeIngredientPicker21(food:FoodJournal20,close:()->Unit,
    accept:(MealPortionSnapshot20)->Unit) {
    val context=LocalContext.current.applicationContext
    val english=LocalEnglish.current
    val shelf by remember(food){food.catalogue20()}.collectAsState(FoodCatalogueState20())
    val local by produceState<LocalRecipeCatalogue21>(LocalRecipeCatalogue21.Loading,context) {
        value=try {
            val rows=withContext(Dispatchers.IO){
                context.assets.open("fdc_sr_legacy_2018_04.json").bufferedReader()
                    .use { parseFdcCatalogue20(it.readText()) }
            }
            LocalRecipeCatalogue21.Ready(rows)
        } catch(e:CancellationException){throw e}
          catch(_:Exception){LocalRecipeCatalogue21.Unavailable}
    }
    val products=(local as? LocalRecipeCatalogue21.Ready)?.products.orEmpty()
    val catalogue=remember(products,shelf){FoodCatalogue20(products,shelf)}
    var query by rememberSaveable { mutableStateOf("") }
    var productKey by rememberSaveable { mutableStateOf<String?>(null) }
    var grams by rememberSaveable { mutableStateOf("") }
    var preparation by rememberSaveable { mutableStateOf("") }
    val selected=productKey?.let(catalogue::get)
    val choices=remember(query,catalogue){
        if(query.isBlank())catalogue.recent().take(8).ifEmpty { catalogue.favorites().take(8) }
        else catalogue.search(query,35)
    }
    val part=if(selected==null)null else grams.num()?.let { amount ->
        runCatching {
            MealPortionSnapshot20.capture(selected,FoodPortion20(amount,FoodUnit20.GRAM),english,
                preparation=preparation.trim().takeIf(String::isNotEmpty),allowUnknown=true)
        }.getOrNull()
    }
    Sheet(tr("Ингредиент по весу","Weighed ingredient"),close) {
        if(selected==null) {
            Field(tr("Поиск в локальном каталоге","Search local foods"),query){query=it.take(120)}
            if(local==LocalRecipeCatalogue21.Loading)
                Txt(tr("Загружается локальный каталог…","Loading local catalogue…"),14,Muted)
            if(local==LocalRecipeCatalogue21.Unavailable)
                Txt(tr("Базовый каталог недоступен. Свои продукты по-прежнему в поиске.",
                    "Built-in foods unavailable. Custom foods can still be searched."),14,Muted)
            if(choices.isEmpty() && query.isNotBlank())
                Txt(tr("Не найдено. Свой продукт можно создать в дневнике питания.",
                    "No results. Create a custom food in the food diary first."),14,Muted)
            for (p in choices) Pill(p.label(english)+" · "+p.sourceId){
                productKey=p.key;grams="";preparation=""
            }
        } else {
            Pill(tr("Выбрать другой продукт","Choose another food")){productKey=null}
            Txt(selected.label(english),18,bold=true)
            PairLine(tr("Источник","Source"),if(selected.source==FoodSource20.CUSTOM)
                tr("Свой продукт","Custom food") else "USDA SR Legacy")
            Field(tr("Фактическая масса, г","Measured grams"),grams,number=true){grams=it.take(18)}
            Field(tr("Форма: сухой / готовый (необязательно)","State: dry / cooked (optional)"),preparation){
                preparation=it.take(80)
            }
            if(part!=null && (part.macros.energyKcal==null || part.macros.proteinG==null ||
                part.macros.fatG==null || part.macros.carbsG==null))
                Txt(tr("Неизвестные показатели останутся неизвестными.",
                    "Missing nutrient values remain unknown."),14,Muted)
            Primary(tr("Добавить ингредиент","Add ingredient"),part!=null){part?.let(accept)}
        }
    }
}

private sealed interface LocalRecipeCatalogue21 {
    data object Loading:LocalRecipeCatalogue21
    data object Unavailable:LocalRecipeCatalogue21
    data class Ready(val products:List<FoodProduct20>):LocalRecipeCatalogue21
}
