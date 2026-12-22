package dev.rankedgym

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.temporal.ChronoUnit

private fun <T> Set<T>.toggle25(v:T):Set<T> = if(v in this)this-v else this+v
private data class FrozenCoach25(val scenario:CoachScenario25,val text:String,val health:Set<CoachField25>)

/** The only outward operation is an explicit callback with already-displayed bytes, never recomposed. */
@Composable
fun CoachPromptScreen25(s:State,profile:ProfileState14,today:LocalDate,onClose:()->Unit,onConfirmed:(String,String)->Unit){
    val en=LocalEnglish.current
    fun l(ru:String,english:String)=if(en)english else ru
    val ctx=LocalContext.current.applicationContext
    val db=remember(ctx){GymDb.get(ctx)}
    val access=LocalHealthAccess24.current
    val allowed=access.allowedCoach25()
    val currentAllowed by rememberUpdatedState(allowed)
    var scenario by remember{mutableStateOf(CoachScenario25.CREATE_PLAN)}
    var start by remember(today){mutableStateOf(today.minusDays(6).toString())}
    var end by remember(today){mutableStateOf(today.toString())}
    val from=runCatching{LocalDate.parse(start)}.getOrNull()
    val through=runCatching{LocalDate.parse(end)}.getOrNull()
    val valid=from!=null && through!=null && through<=today && from.year in 1..9999 && through.year in 1..9999 &&
        ChronoUnit.DAYS.between(from,through) in 0L..365L
    var keys by remember{mutableStateOf(emptySet<String>())}
    var groups by remember{mutableStateOf(emptySet<Muscle>())}
    var fields by remember{mutableStateOf(coachDefault25)}
    var question by remember{mutableStateOf("")}
    var goal by remember{mutableStateOf("")}
    var equipment by remember{mutableStateOf("")}
    var pageSize by remember(start,end){mutableIntStateOf(12)}
    var frozen by remember{mutableStateOf<FrozenCoach25?>(null)}
    var busy by remember{mutableStateOf(false)}
    var problem by remember{mutableStateOf<String?>(null)}
    val scope=rememberCoroutineScope()
    val workouts=remember(s.history,from,through,valid){if(!valid)emptyList() else
        s.history.filter{it.rankDiaryDay() in from!!..through!!}.sortedWith(compareByDescending<Session>{it.started}.thenBy{it.id})}
    val availableGroups=remember(s.sets,keys,workouts){val visible=workouts.map{it.id}.filter{it in keys}.toSet()
        s.sets.filter{it.session in visible}.map{it.muscle}.toSet()}
    LaunchedEffect(allowed){
        val removed=coachHealth25-allowed
        fields=fields-removed
        if(frozen?.health?.any{it in removed}==true)frozen=null
    }
    val item=frozen
    BackHandler {if(item!=null){frozen=null}else onClose()}
    if(item!=null && currentAllowed.containsAll(item.health)){
        Page(l("Точный текст запроса","Exact prompt preview")){
            Txt(l("Текст пока только на экране. Отмена не создаёт историю и ничего не копирует.",
                "This text is only on screen. Cancel does not copy or save it."),14,Muted)
            Panel{Txt(item.text,15,lines=Int.MAX_VALUE)}
            Primary(l("Подтвердить текст и выбрать действие","Confirm text and choose an action")){
                // Recheck provider read scope at interaction time. Do not rebuild the text.
                val current=access
                val permitted=if(item.health.isEmpty())true else current!=null && currentAllowed.containsAll(item.health) &&
                    runCatching{val grants=current.provider.grants();item.health.all{HealthKind24.valueOf(it.name).readPermission in grants}}.getOrDefault(false)
                if(permitted)onConfirmed(item.scenario.name,item.text)
                else {frozen=null;fields=fields-item.health;problem=l("Доступ изменился. Проверь выбор заново.","Access changed. Review your choices again.")}
            }
            Pill(l("Назад к выбору","Back to editor")){frozen=null}
            Pill(l("Отмена","Cancel"),action=onClose)
        };return
    }
    if(busy){
        Page(l("Подготовка предпросмотра","Preparing preview")){
            Txt(l("Чтение выбранных записей на этом устройстве.","Reading selected records on this device."),14,Muted)
            Pill(l("Отмена","Cancel"),action=onClose)
        };return
    }
    Page(l("AI Coach · локальный запрос","AI Coach · local prompt")){
        Txt(l("Выбери, что включить. Приложение не обращается к ChatGPT.","Choose what to include. The app does not contact ChatGPT."),14,Muted)
        Panel{
            Txt(l("1. Задача","1. Scenario"),18,bold=true)
            WrapActions{CoachScenario25.entries.forEach{sc->Pill(l(sc.ru,sc.en),scenario==sc){scenario=sc}}}
            Field(l("Цель (необязательно)","Goal (optional)"),goal){goal=it.take(160)}
            Field(l("Какое есть оборудование?","Available equipment"),equipment){equipment=it.take(160)}
            Field(l("Свой вопрос или контекст (необязательно)","Your question or context (optional)"),question,multiline=true){question=it.take(2000)}
        }
        Panel{
            Txt(l("2. Период и тренировки","2. Date range and workouts"),18,bold=true)
            WrapActions{listOf(7,30,90).forEach{n->Pill(countLabel26(n,CountUnit26.DAY,en),valid && end==today.toString() && start==today.minusDays(n-1L).toString()){
                start=today.minusDays(n-1L).toString();end=today.toString();keys=emptySet();groups=emptySet()
            }}}
            Field(l("С (ГГГГ-ММ-ДД)","From (YYYY-MM-DD)"),start){start=it;keys=emptySet();groups=emptySet()}
            Field(l("По (включительно)","Through (inclusive)"),end){end=it;keys=emptySet();groups=emptySet()}
            if(!valid)Txt(l("Укажи период до 366 дней, не позже сегодняшней даты.","Choose up to 366 days, ending no later than today."),14)
            if(valid && workouts.isEmpty())Txt(l("Нет завершённых тренировок за этот период.","No completed workouts in this period."),14,Muted)
            if(workouts.isNotEmpty()){
                WrapActions{
                    Pill(l("Выбрать все тренировки","Select all workouts")){keys=workouts.map{it.id}.toSet()}
                    Pill(l("Снять выбор тренировок","Clear workouts")){keys=emptySet();groups=emptySet()}
                }
                WrapActions{workouts.take(pageSize).forEach{w->Pill(localDate26(w.rankDiaryDay(),en)+" · "+w.title,w.id in keys){keys=keys.toggle25(w.id)}}}
                if(workouts.size>pageSize)Pill(l("Ещё тренировки","More workouts")){pageSize+=12}
            }
            if(availableGroups.isNotEmpty()){
                Txt(l("Группы выбранных тренировок","Groups in selected workouts"),15,bold=true)
                WrapActions{Pill(l("Выбрать все группы","Select all groups")){groups=availableGroups}
                    availableGroups.sortedBy{it.ordinal}.forEach{g->Pill(l(g.ru,g.en),g in groups){groups=groups.toggle25(g)}}}
            }
        }
        Panel{
            Txt(l("3. Показатели","3. Metrics"),18,bold=true)
            WrapActions{CoachField25.entries.filter{it in coachWorkout25 || it in coachFood25}.forEach{f->
                Pill(l(f.ru,f.en),f in fields){fields=fields.toggle25(f)}
            }}
            Txt(l("Данные питания берутся из записей о приёмах пищи за период, без названий блюд. Отсутствующие значения не подменяются нулями.",
            "Food data uses meal records in the date range, without food names. Missing values are not replaced with zero."),13,Muted)
        }
        Panel{
            Txt(l("4. Личные поля · по умолчанию выключены","4. Private fields · off by default"),18,bold=true)
            WrapActions{CoachField25.entries.filter{it !in coachWorkout25 && it !in coachFood25}.forEach{f->
                if(f !in coachHealth25 || f in allowed)Pill(l(f.ru,f.en),f in fields){fields=fields.toggle25(f)}
            }}
            Txt(l("Ограничения берутся только из профиля, заметки только из выбранных тренировок. Данные часов доступны лишь для подключённых и разрешённых источников.",
            "Limitations come from your profile; notes come from selected workouts. Watch metrics require a connected, permitted source."),13,Muted)
        }
        problem?.let{Txt(it,14)}
        Primary(l("Показать точный текст","Show exact text"),valid){
            val a=from;val z=through
            if(a!=null && z!=null && !busy){
                val effective=fields-(coachHealth25-allowed)
                val q=CoachSelect25(scenario,a,z,keys,groups intersect availableGroups,effective,goal,equipment,question,en)
                busy=true;problem=null
                scope.launch{
                    try{
                        val input=localCoachInput25(db,s,profile,q,access)
                        val text=kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default){composeCoach25(q,input)}
                        val used=q.fields intersect coachHealth25
                        if(currentAllowed.containsAll(used))frozen=FrozenCoach25(q.scenario,text,used)
                        else problem=l("Разрешения изменились. Проверь выбор ещё раз.","Permissions changed. Review your selection again.")
                    }catch(c:CancellationException){throw c}
                    catch(_:CoachSize25){problem=l("Текст слишком большой. Сократи период или число выбранных полей.","Text is too long. Narrow the period or select fewer fields.")}
                    catch(_:Exception){problem=l("Не удалось прочитать выбранные записи. Текст не создан.","Could not read the selected records. No prompt was created.")}
                    finally{busy=false}
                }
            }
        }
        Pill(l("Отмена","Cancel"),action=onClose)
    }
}