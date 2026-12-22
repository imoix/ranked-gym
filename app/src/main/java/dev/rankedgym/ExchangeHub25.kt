package dev.rankedgym

import android.content.SharedPreferences
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import java.time.LocalDate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private fun legacyExchangeBase25(prefs:SharedPreferences,book:ExerciseBook):ProgramWorkspace17 =
    if(prefs.getString("plan",null)==null && prefs.getString("block",null)==null) ProgramWorkspace17()
    else migrateProgramWorkspace17(prefs,book,"legacy-plan-v25","Прежняя программа")

@Composable
internal fun ExchangeHub25(s:State,profile:ProfileState14,date:LocalDate,onClose:()->Unit) {
    val english=LocalEnglish.current
    val c=LocalContext.current.applicationContext
    val p=remember(c){c.prefs()}
    val db=remember(c){GymDb.get(c)}
    val dao=remember(db){db.exchangeHistory25()}
    val recipeDao=remember(db){db.recipeDao21()}
    val book=LocalBook.current
    val activeNow by rememberUpdatedState(s.active!=null)
    var mode by rememberSaveable { mutableStateOf("") }
    var revision by remember { mutableIntStateOf(0) }

    var error by remember { mutableStateOf(false) }
    var preview by remember { mutableStateOf<Pair<String,String>?>(null) }
    val stored=remember(p,revision,book){runCatching{p.readProgramWorkspace17()}}
    val legacyBase=remember(p,book,revision){runCatching{legacyExchangeBase25(p,book)}}
    val effective=stored.getOrNull() ?: legacyBase.getOrNull()
    val legacyStamp=remember(p,revision,book){listOf("plan","block","schedule","library","missChoice").map { p.getString(it,null) }}
    val recipes by remember(recipeDao){recipeDao.recipes21()}.collectAsState(initial=emptyList())
    fun setPreview(category:String,build:()->String) {
        val raw=runCatching(build).getOrNull()
        if(raw==null)error=true else { error=false;preview=category to raw;mode="preview" }
    }
    fun closePreview(){preview=null;mode=""}
    BackHandler(mode.isEmpty(),onClose)
    when(mode) {
        "prompt" -> { CoachPromptScreen25(s,profile,date,{ mode="" }) { scenario,text ->
            preview=scenario to text;mode="preview"
        };return }
        "history" -> { ExchangeHistory25(dao,activeNow,{mode=""}){revision++};return }
        "preview" -> { val pending=preview; if(pending!=null){ExchangePreview25(pending.first,pending.second,dao,::closePreview);return}; LaunchedEffect(Unit){mode=""} }
    }
    Page(tr("AI Coach и обмен","AI Coach & exchange")) {
        Pill(tr("Назад","Back")){onClose()}
        Panel {
            Txt(tr("Запрос для ИИ готовится на устройстве. Просмотри точный текст перед копированием или передачей.","The AI request is prepared on your device. Review the exact text before copying or sharing."),14,Muted)
            Primary(tr("Составить запрос","Prepare request")){mode="prompt"}
            Pill(tr("История обмена","Exchange history")){mode="history"}
        }
        Panel {
            if(activeNow) Txt(tr("Сначала заверши текущую тренировку.","Finish the current workout to import."),14,Muted)
            else if(effective!=null && stored.isSuccess) Primary(tr("Импорт JSON","Import JSON")){mode="import"}
            val plan=effective?.active
            if(plan!=null) Pill(tr("Экспорт активной программы","Export active program")){
                setPreview("program"){
                    val workspace=requireNotNull(effective)
                    val original=decodeProgramExchangeMap25(p.getString(PROGRAM_EXCHANGE_MAP_KEY25,null))["${plan.programId}:${plan.revision}"]
                    val blocks=workspace.blocks.filter { it.block.programId==plan.programId && it.block.compatible(plan) }
                    val block=blocks.lastOrNull()?.block
                    ExchangeCodec25.encode(programExchange25(plan,block,workspace.rules,original))
                }
            }
            val latest=recipes.groupBy { it.recipeId }.values.mapNotNull { it.maxByOrNull { r->r.version } }.sortedBy { it.title }
            if(latest.isNotEmpty()) Pill(tr("Экспорт рецепта","Export a recipe")){mode="recipes"}
            Pill(tr("Пример JSON программы","Program JSON example")){
                val title=if(english) "Program example" else "Пример программы"
                val day=if(english) "One day" else "Один день"
                setPreview("program"){
                    val movement=book.visible().firstOrNull() ?: error("No exercises selected")
                    val slot=ProgramSlot17("one-slot",movement.id,movement.name,
                        listOf(ProgramStep17("one-set",SetGoal(8,null,false))))
                    val demo=ProgramSnapshot17("format-example",1,title,listOf(ProgramDay17("one-day",day,listOf(slot))))
                    ExchangeCodec25.encode(programExchange25(demo))
                }
            }
            if(error || stored.isFailure) Txt(tr("Данные не удалось подготовить; ничего не передано.","Could not prepare the data; nothing was shared."),14,Muted)
        }
    }
    if(mode=="recipes") Sheet(tr("Экспорт рецепта","Export a recipe"),{mode=""}) {
        recipes.groupBy { it.recipeId }.values.mapNotNull { it.maxByOrNull { r->r.version } }.sortedBy { it.title }.forEach { recipe ->
            Pill(recipe.title){setPreview("recipe"){ExchangeCodec25.encode(recipeExchange25(recipe))}}
        }
    }
    if(mode=="import" && effective!=null) ExchangeImportScreen25(book,effective,stored.getOrNull()?.generation,
        onConfirm=confirm@{ prepared ->
            if(activeNow || db.journal().openCount()>0)return@confirm false
            try {
                when(prepared) {
                    is PreparedImport25.Recipe -> recipeDao.saveRevision21(prepared.recipe,0)!=null
                    is PreparedImport25.Program -> {
                        val result=withContext(Dispatchers.IO) {
                            if(prepared.expectedGeneration==null &&
                                legacyStamp!=listOf("plan","block","schedule","library","missChoice").map { p.getString(it,null) })
                                return@withContext null
                            p.saveProgramWorkspace17(prepared.expectedGeneration,prepared.draft,
                                book=book,importedExchange25=prepared.exchange).saved
                        } ?: return@confirm false
                        try { recordPlanExchange25(dao,effective,result) } catch(cancel:CancellationException){throw cancel}
                        catch(_:Exception){ error=true }
                        revision++
                        true
                    }
                }
            } catch(cancel:CancellationException){throw cancel}
            catch(_:Exception){false}
        },onClose={mode=""})
}