package dev.rankedgym

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** One presenter for both queues. Explicit skip only marks the visible event
 * seen. Switching into an active session removes the dialog, without acknowledgment. */
@Composable
internal fun AwardsHost23(dao:AchievementJournal23,ranks:RankPromotionDao23,workoutActive:Boolean,
    canPresent:Boolean,reduceMotion:Boolean=false) {
    if(workoutActive || !canPresent)return
    val promotion by remember(ranks){ranks.firstPending23()}.collectAsState(initial=null)
    val awards by remember(dao){dao.stateFlow23()}.collectAsState(initial=AchievementArchive23())
    val r=promotion
    val a=awards.pending.firstOrNull()
    if(r==null || a!=null && a.unlockedAtMs<r.finishedAt){
        if(a!=null) AchievementAwardHost23(dao,false,true,reduceMotion)
        return
    }
    val scope=rememberCoroutineScope()
    val noMotion=systemReduced23() || reduceMotion
    key(r.eventKey,r.finishedAt) {
        val group=Muscle.valueOf(r.muscleId)
        val pose=when(group){
            Muscle.QUADS,Muscle.HAMS,Muscle.GLUTES,Muscle.CALVES,Muscle.ADDUCTORS,Muscle.SHINS -> RigPose18.LEG_CHECK
            Muscle.CHEST,Muscle.SHOULDERS,Muscle.TRICEPS -> RigPose18.SIDE_CHEST
            Muscle.LATS,Muscle.BACK,Muscle.TRAPS,Muscle.LOWER -> RigPose18.FRONT_LAT_SPREAD
            else -> RigPose18.FRONT_DOUBLE_BICEPS
        }
        var status by remember {mutableStateOf(BodyModelStatus18.LOADING)}
        var camera by remember {mutableStateOf(BodyCamera18())}
        val phase=remember {Animatable(if(noMotion)1f else 0f)}
        var still by remember {mutableStateOf(false)}
        val fixed=still || noMotion
        LaunchedEffect(status,fixed){
            if(fixed)phase.snapTo(1f)
            else if(status==BodyModelStatus18.READY)phase.animateTo(1f,tween(800))
        }
        var busy by remember {mutableStateOf(false)}
        var failure by remember {mutableStateOf(false)}
        val advance:()->Unit={
            if(!busy){
                busy=true
                scope.launch{
                    try {ranks.acknowledge23(r.eventKey,r.finishedAt)}
                    catch(e:CancellationException){throw e}
                    catch(_:Exception){failure=true}
                    finally{busy=false}
                }
            }
        }
        Sheet(tr("Повышение ранга","Rank promotion"),advance){
            Txt(group.label(),21,bold=true)
            Txt(rankLabel(r.beforeRp)+" → "+rankLabel(r.afterRp),19,bold=true)
            Txt(r.beforeRp.toString()+" → "+r.afterRp+" RP",16)
            Txt(tr("За завершённую тренировку. Очки взяты из журнала.","From a completed workout. Scores come from the journal."),14,Muted)
            BodyPreview18(PaintState(mode=1,active=group),camera,{camera=it},{},
                Modifier.fillMaxWidth().height(170.dp),pose=pose,amount=if(fixed)1f else phase.value,onStatus={status=it})
            if(status==BodyModelStatus18.UNAVAILABLE)Txt(tr("Ранг доступен текстом без 3D.","The rank is shown above without 3D."),14,Muted)
            if(!fixed && status==BodyModelStatus18.READY && phase.value<1f)
                Pill(tr("Пропустить анимацию","Skip animation")){still=true}
            if(failure)Txt(tr("Не удалось отметить просмотр. Попробуй ещё раз.","Could not mark this as seen. Try again."),14,Muted)
            Primary(tr("Дальше","Continue"),!busy,advance)
            Pill(tr("Пропустить награду","Skip award"),action=advance)
        }
    }
}
