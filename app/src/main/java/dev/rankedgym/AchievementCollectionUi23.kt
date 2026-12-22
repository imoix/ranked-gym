package dev.rankedgym

import android.animation.ValueAnimator
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.launch

internal enum class AwardFilter23(val ru:String,val en:String) {
    ALL("Все","All"), EARNED("Открытые","Unlocked"), WAITING("Не открыты","Locked"), STARS("Избранные","Favorites")
}

internal fun collectionIds23(archive:AchievementArchive23, filter:AwardFilter23, rarity:AchievementRarity23?, search:String,en:Boolean): List<AchievementDefinition23> {
    val owned=archive.unlocked.mapTo(hashSetOf()){it.id}
    val list=if(filter==AwardFilter23.STARS) archive.favorites.mapNotNull(Achievements23::definition) else Achievements23.catalogue
    val q=search.trim()
    return list.filter { d->
        (rarity==null || d.rarity==rarity) &&
        (filter!=AwardFilter23.EARNED || d.id in owned) && (filter!=AwardFilter23.WAITING || d.id !in owned) &&
        (q.isEmpty() || d.name(en).contains(q,true) || d.name(!en).contains(q,true))
    }
}
internal fun firstQueuedAward23(archive:AchievementArchive23,workoutActive:Boolean,canPresent:Boolean)=
    if(workoutActive || !canPresent) null else archive.pending.firstOrNull()

// Vector marks drawn for this collection. Each of the 16 motifs has a distinct silhouette;
// the adjacent labels name both the metric and rarity without relying on color.
private val emblemPaths23 = mapOf(
    "dumbbell" to Mark.WEIGHT.path, "stack" to "M3 6h18 M5 10h14 M7 14h10 M9 18h6",
    "day" to "M12 7a5 5 0 1 1 0 10a5 5 0 1 1 0 -10 M12 2v2 M12 20v2 M2 12h2 M20 12h2",
    "week" to "M3 5h18v15H3z M3 9h18 M7 13h2 M12 13h2 M7 16h2",
    "moon" to "M16 3A9 9 0 1 0 21 16C13 19 7 10 16 3Z",
    "arrows" to "M3 8h16 M16 4l4 4l-4 4 M21 16H5 M8 12l-4 4l4 4",
    "anatomy" to Mark.BODY.path, "calendar" to "M4 6h16v14H4z M8 3v5 M16 3v5 M8 14l3 3l6 -6",
    "note" to "M5 3h11l3 3v15H5z M8 9h8 M8 13h8 M8 17h5",
    "link" to "M9 9l3 -3q4 -4 7 0q3 3 0 6l-3 3 M15 15l-3 3q-4 4 -7 0q-3 -3 0 -6l3 -3 M8 16l8 -8",
    "shuffle" to "M3 6h3c6 0 5 12 11 12h3 M17 15l3 3l-3 3 M3 18h3c2 0 3 -2 4 -4 M13 9c1 -2 2 -3 5 -3h2 M17 3l3 3l-3 3",
    "plate" to "M12 5a7 7 0 1 0 0 14a7 7 0 1 0 0 -14 M2 4v16 M22 4v16",
    "drop" to Mark.WATER.path, "ruler" to "M3 15l12 -12l6 6l-12 12Z M7 13l3 3 M10 10l2 2 M13 7l3 3",
    "paired" to "M3 6h8v12H3z M13 6h8v12h-8z M7 12h10",
    "notebook" to "M3 5q5 -2 9 1q4 -3 9 -1v14q-4 -2 -9 1q-5 -3 -9 -1z M12 6v14"
)

@Composable
private fun Emblem23(d:AchievementDefinition23,dim:Int=48,pulse:Float=1f) {
    val en=LocalEnglish.current
    val label=(if(en) "Emblem: " else "Эмблема: ")+d.name(en)+", "+if(en)d.rarity.en else d.rarity.ru
    val rgb=Color((0xff000000L or d.cosmetic.rgb.toLong()).toInt())
    val p=remember(d.cosmetic.motif){PathParser().parsePathString(emblemPaths23.getValue(d.cosmetic.motif)).toPath()}
    Canvas(Modifier.size(dim.dp).semantics { contentDescription=label }.background(CardBg,CircleShape)) {
        val w=size.minDimension
        drawCircle(rgb.copy(alpha=.18f),w*.48f)
        drawCircle(rgb,w*.46f,style=Stroke(w*.035f))
        val dsize=w*.62f*pulse
        withTransform({translate((size.width-dsize)/2,(size.height-dsize)/2);scale(dsize/24,dsize/24,Offset.Zero)}) {
            drawPath(p,rgb,style=Stroke(1.6f,cap=StrokeCap.Round))
        }
    }
}

// This card may also be placed on the Profile page; it does not change game stats.
@Composable
internal fun SelectedAchievementEmblem23(archive:AchievementArchive23) {
    val d=archive.cosmeticId?.let(Achievements23::forCosmetic) ?: return
    Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)){
        Emblem23(d); Txt(d.name(LocalEnglish.current),16,bold=true,mod=Modifier.weight(1f))
    }
}

private fun awardStamp23(ms:Long,en:Boolean):String =
    DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(if(en)Locale.ENGLISH else Locale.forLanguageTag("ru"))
        .format(Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).toLocalDate())

@Composable
internal fun AchievementCollection23(dao:AchievementJournal23,onClose:()->Unit) {
    val archive by remember(dao){dao.stateFlow23()}.collectAsState(initial=AchievementArchive23())
    val en=LocalEnglish.current
    var stats by remember(dao){mutableStateOf<Map<String,AchievementProgress23>?>(null)}
    var failure by remember { mutableStateOf(false) }
    var retry by remember { mutableIntStateOf(0) }
    LaunchedEffect(dao,retry) {
        try { dao.observeUnlockInputs23().conflate().collect { stats=dao.progress23().associateBy { it.definition.id } } }
        catch(e:CancellationException){ throw e }
        catch(_:Exception){failure=true}
    }
    val scope=rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    fun change(action:suspend ()->Unit) {
        if(busy)return
        busy=true
        scope.launch { try { action() } catch(e:CancellationException){throw e}
            catch(_:Exception){failure=true} finally {busy=false} }
    }
    var filter by rememberSaveable { mutableStateOf(AwardFilter23.ALL.name) }
    var rarity by rememberSaveable { mutableStateOf<String?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    var chosen by rememberSaveable { mutableStateOf<String?>(null) }
    val selected=chosen?.let(Achievements23::definition)
    BackHandler(enabled=selected==null,onBack=onClose)
    val rows=remember(archive,filter,rarity,query,en) {
        collectionIds23(archive,AwardFilter23.valueOf(filter),rarity?.let(AchievementRarity23::valueOf),query,en)
    }
    val owned=remember(archive.unlocked){archive.unlocked.associateBy { it.id }}
    LazyColumn(Modifier.fillMaxSize().background(Ink),contentPadding=PaddingValues(18.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
        item(key="heading"){
            Column(verticalArrangement=Arrangement.spacedBy(10.dp)){
                Txt(tr("Коллекция","Collection"),28,bold=true)
                Pill(tr("Назад","Back"),action=onClose)
                Txt(tr("Открыто: ","Unlocked: ")+owned.size+" / "+Achievements23.catalogue.size+
                    tr(". В избранном: ",". Favorites: ")+archive.favorites.size+" / 3")
                SelectedAchievementEmblem23(archive)
                Field(tr("Поиск по названию","Search by name"),query){query=it.take(100)}
                WrapActions { AwardFilter23.entries.forEach { f -> Pill(if(en)f.en else f.ru,filter==f.name){filter=f.name} } }
                Txt(tr("Редкость","Rarity"),15,bold=true)
                WrapActions {
                    Pill(tr("Любая","Any"),rarity==null){rarity=null}
                    AchievementRarity23.entries.forEach { r->Pill(if(en)r.en else r.ru,rarity==r.name){rarity=r.name} }
                }
                if(failure) Primary(tr("Не удалось обновить. Повторить","Could not update. Retry")){ failure=false;retry++ }
            }
        }
        if(rows.isEmpty()) item(key="empty"){Txt(tr("Здесь пока нет достижений.","No matching achievements yet."),15,Muted)}
        items(rows,key={it.id}){d->
            Panel {
                Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)){
                    Emblem23(d)
                    Column(Modifier.weight(1f)){
                        Txt(d.name(en),17,bold=true)
                        Txt((if(en)d.rarity.en else d.rarity.ru)+" · "+if(d.id in owned)tr("Открыто","Unlocked") else tr("Не открыто","Locked"),14,Muted)
                    }
                }
                stats?.get(d.id)?.let {Txt(it.text(en),14)}
                Pill(tr("Условие и эмблема","Criteria and emblem")) { chosen=d.id }
            }
        }
    }
    if(selected!=null){
        val d=selected
        val unlock=owned[d.id]
        val isStar=d.id in archive.favorites
        val equipped=archive.cosmeticId==d.cosmetic.id
        Sheet(d.name(en),{chosen=null}){
            Emblem23(d,76)
            Txt((if(en)d.rarity.en else d.rarity.ru)+" · "+tr("Предпросмотр эмблемы","Emblem preview"),15,bold=true)
            Txt(d.details(en))
            Txt(tr("Порог: ","Threshold: ")+d.threshold)
            stats?.get(d.id)?.let{Txt(tr("Сейчас в дневнике: ","Current journal: ")+it.text(en),15)}
            if(unlock!=null){
                Txt(tr("Открыто ","Unlocked ")+awardStamp23(unlock.unlockedAtMs,en))
                Primary(if(isStar)tr("Убрать из избранного","Remove from favorites") else tr("В избранное","Add to favorites"),
                    !busy && (isStar || archive.favorites.size<3)) {
                    val ids=if(isStar)archive.favorites-d.id else archive.favorites+d.id
                    change{dao.setFavorites23(ids)}
                }
                if(!isStar && archive.favorites.size>=3) Txt(tr("Сначала убери одно из трёх избранных.","Remove one of your three favorites first."),14,Muted)
                Primary(if(equipped)tr("Снять эмблему","Unequip emblem") else tr("Выбрать эмблему","Equip emblem"),!busy){
                    change {dao.selectCosmetic23(if(equipped)null else d.cosmetic.id)}
                }
            } else Txt(tr("Эмблему можно выбрать после открытия.","Unlock this achievement to equip its emblem."),14,Muted)
            Txt(tr("Оформление не меняет XP или RP.","Cosmetics do not change XP or RP."),14,Muted)
        }
    }
}

@Composable
internal fun systemReduced23():Boolean{
    val context=LocalContext.current
    var disabled by remember {mutableStateOf(!ValueAnimator.areAnimatorsEnabled())}
    DisposableEffect(context){
        val observer=object:ContentObserver(Handler(Looper.getMainLooper())){
            override fun onChange(selfChange:Boolean){ disabled=!ValueAnimator.areAnimatorsEnabled() }
        }
        val ok=runCatching{context.contentResolver.registerContentObserver(Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE),false,observer)}.isSuccess
        onDispose{if(ok)context.contentResolver.unregisterContentObserver(observer)}
    }
    return disabled
}

@Composable
internal fun AchievementAwardHost23(dao:AchievementJournal23,workoutActive:Boolean,canPresent:Boolean,reduceMotion:Boolean=false) {
    val archive by remember(dao){dao.stateFlow23()}.collectAsState(initial=AchievementArchive23())
    val event=firstQueuedAward23(archive,workoutActive,canPresent) ?: return
    val d=Achievements23.definition(event.id) ?: return
    val en=LocalEnglish.current
    val systemReduced=systemReduced23()
    val motion=!systemReduced && !reduceMotion
    val scope=rememberCoroutineScope()
    key(event.eventKey){
        val pulse=remember {Animatable(if(motion).74f else 1f)}
        var failed by remember {mutableStateOf(false)}
        var writing by remember {mutableStateOf(false)}
        LaunchedEffect(motion){if(motion) pulse.animateTo(1f,tween(420)) else pulse.snapTo(1f)}
        val next:()->Unit={
            if(!writing){
                writing=true
                scope.launch {
                    try {dao.acknowledgeAchievement23(event.eventKey)}
                    catch(e:CancellationException){throw e}
                    catch(_:Exception){failed=true}
                    finally {writing=false}
                }
            }
        }
        Sheet(tr("Новое достижение","New achievement"),next){
            Emblem23(d,88,if(motion)pulse.value else 1f)
            Txt(d.name(en),22,bold=true)
            Txt(d.details(en))
            Txt(tr("Достигнутый порог: ","Threshold reached: ")+d.threshold+
                " · "+if(en)d.rarity.en else d.rarity.ru)
            if(failed) Txt(tr("Не удалось сохранить просмотр. Повтори действие.","Could not mark this as seen. Try again."),14,Muted)
            Primary(if(archive.pending.size>1) tr("Следующая награда","Next award")+" ("+(archive.pending.size-1)+")" else tr("Готово","Done"),!writing,next)
            Pill(tr("Пропустить","Skip"),action=next)
        }
    }
}
