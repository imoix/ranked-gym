package dev.rankedgym

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json

@Composable internal fun foodUnitLabel20(unit:FoodUnit20):String = when(unit) {
    FoodUnit20.GRAM -> tr("г","g")
    FoodUnit20.MILLILITER -> tr("мл","ml")
    FoodUnit20.PORTION -> tr("порция","serving")
    FoodUnit20.PIECE -> tr("шт.","piece")
    FoodUnit20.HOUSEHOLD -> tr("бытовая мера","household measure")
    FoodUnit20.PERSONAL_CONTAINER -> tr("моя ёмкость","personal container")
}
@Composable private fun foodBasisLabel20(basis:FoodBasis20):String = when(basis) {
    FoodBasis20.PER_100_GRAMS -> tr("на 100 г","per 100 g")
    FoodBasis20.PER_100_MILLILITERS -> tr("на 100 мл","per 100 ml")
    FoodBasis20.PER_PORTION -> tr("на порцию","per serving")
}
private fun textFood20(s:String,limit:Int)=s.trim().takeIf{it.isNotBlank() && it.length<=limit && it.none(Char::isISOControl)}
internal fun parsedMacro20(text:List<String>):FoodMacrosSnapshot20? {
    if(text.size!=4)return null
    val read=text.map{ it.trim().takeIf(String::isNotEmpty)?.num() }
    if(text.indices.any{ text[it].isNotBlank() && (read[it] == null || read[it]!! !in 0.0..50000.0) })return null
    return FoodMacrosSnapshot20(read[0],read[1],read[2],read[3])
}

@Composable private fun MacroEdit20(initial:FoodMacrosSnapshot20):FoodMacrosSnapshot20? {
    val initialText=listOf(initial.energyKcal,initial.proteinG,initial.fatG,initial.carbsG).map{it?.inputText().orEmpty()}
    var fields by rememberSaveable {mutableStateOf(ArrayList(initialText))}
    val labels=listOf(tr("Энергия, ккал","Energy, kcal"),tr("Белки, г","Protein, g"),tr("Жиры, г","Fat, g"),tr("Углеводы, г","Carbs, g"))
    labels.forEachIndexed { i,name ->
        Field(name,fields[i],number=true) { value ->
            fields=ArrayList(fields.toMutableList().also{it[i]=value.take(16)})
        }
    }
    // The saved text is the only draft. A recreated screen must not submit stale parsed values.
    return parsedMacro20(fields)
}

private val portionJson20=Json { encodeDefaults=true }

@Composable internal fun MealEditor20(dao:FoodJournal20, day:String, old:Meal20?, close:()->Unit, commit:(Meal20)->Unit) {
    var category by rememberSaveable {mutableStateOf(old?.category.orEmpty())}
    var rowJson by rememberSaveable { mutableStateOf(ArrayList(old?.portions.orEmpty().map {
        portionJson20.encodeToString(MealPortionSnapshot20.serializer(),it)
    })) }
    val parts=remember(rowJson) { rowJson.map { portionJson20.decodeFromString(MealPortionSnapshot20.serializer(),it) } }
    var pick by rememberSaveable {mutableStateOf(false)}
    var manual by rememberSaveable {mutableStateOf(false)}
    var edit by rememberSaveable {mutableStateOf<String?>(null)}
    fun accept(row:MealPortionSnapshot20,replaceId:String?=null) {
        val next=portionJson20.encodeToString(MealPortionSnapshot20.serializer(),row)
        rowJson=if(replaceId==null) ArrayList(rowJson+next)
        else ArrayList(rowJson.mapIndexed { i,v->if(parts[i].id==replaceId)next else v })
    }
    Sheet(if(old==null)tr("Новый приём пищи","New meal") else tr("Изменить приём","Edit meal"),close) {
        Field(tr("Категория, например обед","Category, e.g. lunch"),category){category=it.take(80)}
        WrapActions {
            listOf(tr("Завтрак","Breakfast"),tr("Обед","Lunch"),tr("Ужин","Dinner"),tr("Перекус","Snack")).forEach { c ->
                Pill(c,category==c){category=c}
            }
        }
        if(parts.size<100) WrapActions {
            Pill(tr("Из справочника","From catalogue"),true){pick=true}
            Pill(tr("Ввести КБЖУ","Enter macros")){manual=true}
        }
        parts.forEach { p ->
            PairLine(p.name,p.macros.energyKcal?.let{it.fmt()+tr(" ккал"," kcal")} ?: "—")
            WrapActions {
                Pill(tr("Изменить порцию","Edit portion")){edit=p.id}
                Pill(tr("Убрать","Remove")){rowJson=ArrayList(rowJson.filterIndexed{i,_->parts[i].id!=p.id})}
            }
        }
        val checked=textFood20(category,80)
        Primary(tr("Записать","Save"),checked!=null && parts.isNotEmpty()){
            val row=old?.copy(category=checked!!,portions=parts) ?: Meal20(day=day,category=checked!!,portions=parts)
            commit(row)
        }
    }
    if(pick) FoodPicker20(dao,{pick=false}){accept(it);pick=false}
    if(manual) ManualPortion20(null,{manual=false}){accept(it);manual=false}
    parts.firstOrNull{it.id==edit}?.let{ p ->
        if(p.source=="MANUAL") ManualPortion20(p,{edit=null}){accept(it,p.id);edit=null}
        else ResizeFood20(p,{edit=null}){accept(it,p.id);edit=null}
    }
}

@Composable private fun ManualPortion20(old:MealPortionSnapshot20?,close:()->Unit,apply:(MealPortionSnapshot20)->Unit) {
    var name by rememberSaveable {mutableStateOf(old?.name.orEmpty())}
    Sheet(tr("КБЖУ вручную","Manual macros"),close) {
        Field(tr("Название","Name"),name){name=it.take(600)}
        Txt(tr("Пустое поле означает «нет данных», а не ноль.","Blank means unknown, not zero."),14,Muted)
        val macros=MacroEdit20(old?.macros ?: FoodMacrosSnapshot20())
        val title=textFood20(name,600)
        Primary(tr("Готово","Done"),macros!=null && title!=null){
            if(macros!=null && title!=null) {
                apply(if(old==null) MealPortionSnapshot20.manual(title,macros) else old.copy(name=title,macros=macros).validate())
            }
        }
    }
}

@Composable private fun ResizeFood20(row:MealPortionSnapshot20,close:()->Unit,apply:(MealPortionSnapshot20)->Unit) {
    var amount by rememberSaveable {mutableStateOf(row.amount?.inputText().orEmpty())}
    var prep by rememberSaveable {mutableStateOf(row.preparation.orEmpty())}
    val updated=remember(amount,prep,row){ runCatching {
        row.resize(requireNotNull(amount.num())).copy(preparation=textFood20(prep,80)).validate()
    }.getOrNull()}
    Sheet(row.name,close){
        Field(row.unit?.let{foodUnitLabel20(it)} ?: tr("Количество","Amount"),amount,number=true){amount=it.take(16)}
        Field(tr("Описание: сырое / готовое","Preparation: raw / cooked"),prep){prep=it.take(80)}
        Txt(tr("КБЖУ пересчитываются из сохранённой порции, без подмены данными справочника.",
            "Values scale from the saved portion, not a new catalogue revision."),14,Muted)
        Primary(tr("Готово","Done"),updated!=null){updated?.let(apply)}
    }
}

@Composable private fun FoodPicker20(dao:FoodJournal20,close:()->Unit,apply:(MealPortionSnapshot20)->Unit) {
    val context=LocalContext.current
    val scope=rememberCoroutineScope()
    val isEnglish=LocalEnglish.current
    val state by remember(dao){dao.catalogue20()}.collectAsState(FoodCatalogueState20())
    var query by rememberSaveable {mutableStateOf("")}
    var mode by rememberSaveable {mutableStateOf("ALL")}
    var product by remember {mutableStateOf<FoodProduct20?>(null)}
    var picks by remember {mutableStateOf<List<FoodProduct20>>(emptyList())}
    var newProduct by rememberSaveable {mutableStateOf(false)}
    var scan by rememberSaveable {mutableStateOf(false)}
    var editProduct by remember {mutableStateOf<FoodProduct20?>(null)}
    var external by rememberSaveable {mutableStateOf(false)}
    var status by remember {mutableStateOf<String?>(null)}
    val local by produceState<List<FoodProduct20>?>(null,context) {
        value=withContext(Dispatchers.IO){
            runCatching{context.assets.open(FDC_SR_LEGACY_ASSET20).bufferedReader().use { parseFdcCatalogue20(it.readText()) }}.getOrNull()
        }.orEmpty()
    }
    val index by produceState<FoodCatalogue20?>(null,local,state) {
        value=withContext(Dispatchers.Default){FoodCatalogue20(local.orEmpty(),state)}
    }
    LaunchedEffect(index,query,mode) {
        picks=withContext(Dispatchers.Default) {
            val base=index
            when(mode){
                "FAV" -> base?.favorites()?.take(50).orEmpty()
                "RECENT" -> base?.recent()?.take(50).orEmpty()
                "CUSTOM" -> state.custom.filter {query.isBlank() || it.label(isEnglish).contains(query.trim(),true)}.take(50)
                else -> if(query.isNotBlank())base?.search(query,50).orEmpty() else base?.recent()?.take(20).orEmpty()
            }
        }
    }
    val writeError=tr("Не удалось изменить справочник.","Could not update catalogue.")
    fun task(call:suspend ()->Unit){scope.launch {
        try {call()} catch(e:CancellationException){throw e} catch(_:Exception){status=writeError}
    }}
    if(!scan) Sheet(tr("Справочник продуктов","Food catalogue"),close){
        Field(tr("Название или синоним","Name or synonym"),query){query=it.take(300)}
        WrapActions {
            Pill(tr("Поиск","Search"),mode=="ALL"){mode="ALL"}
            Pill(tr("Избранное","Favorites"),mode=="FAV"){mode="FAV"}
            Pill(tr("Недавние","Recent"),mode=="RECENT"){mode="RECENT"}
            Pill(tr("Мои","Custom"),mode=="CUSTOM"){mode="CUSTOM"}
            Pill(tr("Создать продукт","Create product")){newProduct=true}
            Pill(tr("Штрихкод или этикетка","Barcode or label")){scan=true}
        }
        if(local==null) Txt(tr("Загрузка офлайн-справочника…","Loading offline catalogue…"),14,Muted)
        else if(local.orEmpty().isEmpty()) Txt(tr("Не удалось прочитать каталог USDA. Свои записи доступны.",
            "Could not read the USDA catalogue. Custom entries are available."),14,Muted)
        if(picks.isEmpty() && local!=null) Txt(tr("Нет результатов. Попробуй английское название.",
            "No results. Try another name."),14,Muted)
        status?.let{Txt(it,14,Accent)}
        picks.forEach { p ->
            Panel {
                Txt(p.label(isEnglish),15,bold=true)
                val source=if(p.source==FoodSource20.USDA_SR_LEGACY) "USDA · ${p.sourceId}" else tr("Личный справочник","Custom catalogue")
                Txt(source + " · " + foodBasisLabel20(p.nutrition.basis),13,Muted)
                WrapActions {
                    Pill(tr("Выбрать","Select"),true){product=p}
                    if(p.source==FoodSource20.CUSTOM) Pill(tr("Изменить продукт","Edit product")){editProduct=p}
                    val favored=p.key in state.favoriteKeys
                    Pill(if(favored)tr("Из избранного","Unfavorite") else tr("В избранное","Favorite"),favored){
                        task{dao.setFavorite20(p.key,!favored)}
                    }
                }
            }
        }
        if(query.trim().length in 2..100) Pill(tr("Поиск на сайте USDA","Search USDA website")){external=true}
    }
    if(scan) FoodScanner21(dao,{ scan=false }) { found -> product=found; scan=false }
    if(external) Sheet(tr("Внешний поиск USDA","External USDA search"),{external=false}) {
        Txt(tr("Браузер откроет сайт USDA и передаст только написанный поисковый запрос. Дневник и профиль не отправляются.",
            "Your browser will send only the typed search term to USDA. No diary or profile is sent."),14,Muted)
        PairLine(tr("Запрос","Query"),query.trim())
        val noBrowser=tr("Не найден браузер.","No browser available.")
        Primary(tr("Открыть в браузере","Open browser"),query.trim().length in 2..100){
            val uri=Uri.parse("https://fdc.nal.usda.gov/food-search/").buildUpon().appendQueryParameter("query",query.trim()).build()
            runCatching{context.startActivity(Intent(Intent.ACTION_VIEW,uri))}
                .onFailure{status=noBrowser}
            external=false
        }
    }
    product?.let{p -> FoodPortionPicker20(p,{product=null}){ row ->
        product=null;apply(row)
    }}
    if(newProduct || editProduct!=null) CustomProductEditor20(editProduct,{newProduct=false;editProduct=null}) { p ->
        task{product=dao.putPersonalFood20(p);newProduct=false;editProduct=null}
    }
}

@Composable private fun FoodPortionPicker20(p:FoodProduct20, close:()->Unit, apply:(MealPortionSnapshot20)->Unit) {
    val en=LocalEnglish.current
    val unitDefault=when(p.nutrition.basis) {
        FoodBasis20.PER_100_GRAMS->FoodUnit20.GRAM
        FoodBasis20.PER_100_MILLILITERS->FoodUnit20.MILLILITER
        FoodBasis20.PER_PORTION->FoodUnit20.PORTION
    }
    var raw by rememberSaveable(p.key){mutableStateOf(unitDefault.name)}
    val unit=FoodUnit20.valueOf(raw)
    var amount by rememberSaveable(p.key){mutableStateOf(if(unitDefault==FoodUnit20.PORTION)"1" else "100")}
    var measure by rememberSaveable(p.key,raw){mutableStateOf<String?>(null)}
    var prep by rememberSaveable(p.key){mutableStateOf("")}
    var acceptUnknown by rememberSaveable(p.key){mutableStateOf(false)}
    val keys=when(unit){
        FoodUnit20.HOUSEHOLD ->p.measures.household.keys.toList()
        FoodUnit20.PERSONAL_CONTAINER ->p.measures.personalContainers.keys.toList()
        else->emptyList()
    }
    val names=unit==FoodUnit20.HOUSEHOLD || unit==FoodUnit20.PERSONAL_CONTAINER
    val input=remember(amount,raw,measure){
        amount.num()?.let{ runCatching { FoodPortion20(it,unit,if(names)measure else null) }.getOrNull() }
    }
    val exact=remember(p,input,prep,en){
        input?.let{runCatching{MealPortionSnapshot20.capture(p,it,en,textFood20(prep,80))}.getOrNull()}
    }
    val missing=input!=null && exact==null
    Sheet(p.label(en),close){
        Txt(foodBasisLabel20(p.nutrition.basis),14,Muted)
        WrapActions {
            FoodUnit20.entries.filter{
                it!=FoodUnit20.HOUSEHOLD || p.measures.household.isNotEmpty()
            }.filter{
                it!=FoodUnit20.PERSONAL_CONTAINER || p.measures.personalContainers.isNotEmpty()
            }.forEach{u->Pill(foodUnitLabel20(u),u==unit){raw=u.name;acceptUnknown=false}}
        }
        if(names) WrapActions{keys.forEach{k->Pill(k,k==measure){measure=k;acceptUnknown=false}}}
        Field(tr("Количество","Amount"),amount,number=true){amount=it.take(16);acceptUnknown=false}
        Field(tr("Описание: сырое / готовое","Preparation: raw / cooked"),prep){prep=it.take(80)}
        if(exact!=null){
            val m=exact.macros
            PairLine(tr("Ккал / Б / Ж / У","kcal / P / F / C"),
                listOf(m.energyKcal,m.proteinG,m.fatG,m.carbsG).joinToString(" / "){it?.fmt() ?: "—"})
        }
        if(missing) {
            Txt(tr("Нет измеренного соответствия между мерой и основой КБЖУ. Включи только если хочешь записать порцию с неизвестным КБЖУ.",
                "There is no measured conversion to the label basis. Confirm only to record a portion with unknown macros."),14,Muted)
            Pill(tr("КБЖУ неизвестны","Keep macros unknown"),acceptUnknown){acceptUnknown=!acceptUnknown}
        }
        val allowed=exact ?: if(acceptUnknown && input!=null) runCatching{
            MealPortionSnapshot20.capture(p,input,en,textFood20(prep,80),allowUnknown=true)
        }.getOrNull() else null
        Primary(tr("Добавить порцию","Add portion"),allowed!=null){allowed?.let(apply)}
    }
}


@Composable private fun CustomProductEditor20(old:FoodProduct20?,close:()->Unit,apply:(FoodProduct20)->Unit) {
    var ru by rememberSaveable {mutableStateOf(old?.nameRu.orEmpty())}
    var en by rememberSaveable {mutableStateOf(old?.nameEn.orEmpty())}
    var aliasesRu by rememberSaveable {mutableStateOf(old?.aliasesRu.orEmpty().joinToString("; "))}
    var aliasesEn by rememberSaveable {mutableStateOf(old?.aliasesEn.orEmpty().joinToString("; "))}
    var basisRaw by rememberSaveable {mutableStateOf((old?.nutrition?.basis ?: FoodBasis20.PER_100_GRAMS).name)}
    val basis=FoodBasis20.valueOf(basisRaw)
    var density by rememberSaveable {mutableStateOf(old?.measures?.densityGramsPerMl?.inputText().orEmpty())}
    var portionG by rememberSaveable {mutableStateOf(old?.measures?.portion?.grams?.inputText().orEmpty())}
    var portionMl by rememberSaveable {mutableStateOf(old?.measures?.portion?.milliliters?.inputText().orEmpty())}
    var pieceG by rememberSaveable {mutableStateOf(old?.measures?.piece?.grams?.inputText().orEmpty())}
    var pieceMl by rememberSaveable {mutableStateOf(old?.measures?.piece?.milliliters?.inputText().orEmpty())}
    var house by rememberSaveable {mutableStateOf(old?.measures?.household.orEmpty().entries.joinToString("\n"){(k,v)->
        listOf(k,v.grams?.inputText().orEmpty(),v.milliliters?.inputText().orEmpty()).joinToString(";")
    })}
    var containers by rememberSaveable {mutableStateOf(old?.measures?.personalContainers.orEmpty().entries.joinToString("\n"){(k,v)->
        listOf(k,v.grams?.inputText().orEmpty(),v.milliliters?.inputText().orEmpty()).joinToString(";")
    })}
    val ident=rememberSaveable(old?.sourceId){old?.sourceId ?: foodId20()}
    fun value20(field:String):Double? = field.trim().takeIf { it.isNotEmpty() }?.let{
        requireNotNull(it.num()?.takeIf { d->d.isFinite() && d>0 && d<=1.0e9 })
    }
    fun dims(g:String,ml:String):MeasuredFoodUnit20? {
        val w=value20(g);val v=value20(ml)
        return if(w==null && v==null) null else MeasuredFoodUnit20(w,v)
    }
    fun measures20(text:String):Map<String,MeasuredFoodUnit20> {
        val rows=text.lineSequence().map(String::trim).filter(String::isNotBlank).take(251).map { line ->
            val cols=line.split(';',limit=4);require(cols.size==3)
            requireNotNull(textFood20(cols[0],100)) to requireNotNull(dims(cols[1],cols[2]))
        }.toList()
        require(rows.size<=250 && rows.distinctBy{it.first}.size==rows.size)
        return rows.toMap()
    }
    Sheet(tr("Свой продукт","Custom product"),close){
        Field(tr("Название RU","Name RU"),ru){ru=it.take(600)}
        Field(tr("Название EN","Name EN"),en){en=it.take(600)}
        Field(tr("Синонимы RU через ;","RU synonyms separated with ;"),aliasesRu){aliasesRu=it.take(1800)}
        Field(tr("Синонимы EN через ;","EN synonyms separated with ;"),aliasesEn){aliasesEn=it.take(1800)}
        WrapActions{FoodBasis20.entries.forEach{b->Pill(foodBasisLabel20(b),basis==b){basisRaw=b.name}}}
        val macros=MacroEdit20(FoodMacrosSnapshot20.from(old?.nutrition?.nutrients ?: FoodNutrients20()))
        Txt(tr("Для единиц укажи своё измерение; пусто = неизвестно.",
            "Enter your measured conversion only; leave unknown fields empty."),14,Muted)
        Field(tr("Плотность, г/мл","Density, g/ml"),density,number=true){density=it.take(16)}
        Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
            Field(tr("Порция, г","Serving, g"),portionG,Modifier.weight(1f),true){portionG=it.take(16)}
            Field(tr("Порция, мл","Serving, ml"),portionMl,Modifier.weight(1f),true){portionMl=it.take(16)}
        }
        Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
            Field(tr("Штука, г","Piece, g"),pieceG,Modifier.weight(1f),true){pieceG=it.take(16)}
            Field(tr("Штука, мл","Piece, ml"),pieceMl,Modifier.weight(1f),true){pieceMl=it.take(16)}
        }
        Txt(tr("Формат строки: название;граммы;мл. Неизвестный столбец оставь пустым.",
            "One measure per line: name;grams;ml. Leave an unknown column empty."),13,Muted)
        Field(tr("Бытовые меры","Household measures"),house,multiline=true){house=it.take(4000)}
        Field(tr("Личные ёмкости","Personal containers"),containers,multiline=true){containers=it.take(4000)}
        val draft=macros?.let { value -> runCatching {
            val russian=textFood20(ru,600)
            val english=textFood20(en,600) ?: russian ?: error("name")
            FoodProduct20(FoodSource20.CUSTOM,ident,english,russian,
                aliasesEn.split(';').mapNotNull { textFood20(it,600) }.distinct(),
                aliasesRu.split(';').mapNotNull { textFood20(it,600) }.distinct(),
                FoodNutrition20(basis,FoodNutrients20(value.energyKcal,value.proteinG,value.fatG,value.carbsG)),
                FoodMeasures20(value20(density),dims(portionG,portionMl),dims(pieceG,pieceMl),measures20(house),measures20(containers)),
                old?.sourceRelease)
        }.getOrNull() }
        Primary(tr("Сохранить продукт","Save product"),draft!=null){draft?.let(apply)}
    }
}
