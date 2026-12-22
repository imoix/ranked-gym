package dev.rankedgym

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Preview is local UI state only. No XP, cosmetic unlock, or prestige is ever written by opening it. */
@Composable
private fun PrestigeArt23(d:PrestigeDesign23) {
    val color=Color((0xff000000L or d.colorRgb.toLong()).toInt())
    Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)){
        Canvas(Modifier.size(36.dp)){
            val r=size.minDimension*.40f; val c=center; val t=(r/8).coerceAtLeast(1f)
            fun point(angle:Double,len:Float=r)=Offset(c.x+cos(angle).toFloat()*len,c.y+sin(angle).toFloat()*len)
            fun polygon(n:Int,star:Boolean=false){
                val path=Path()
                for(i in 0 until n){
                    val p=point(i*2*PI/n-PI/2,if(star && i%2==1) r*.48f else r)
                    if(i==0)path.moveTo(p.x,p.y)else path.lineTo(p.x,p.y)
                }
                path.close();drawPath(path,color,style=Stroke(t))
            }
            when(d.motif){
                "circle" -> {drawCircle(color,r,style=Stroke(t));drawCircle(color,r*.40f)}
                "diamond" -> {polygon(4);drawLine(color,point(0.0),point(PI),t)}
                "wave","rays" -> for(k in -1..1) {
                    val path=Path()
                    for(i in 0..24){
                        val x=c.x-r+i*r/12; val angle=i*PI/12+if(d.motif=="rays")k*.8 else .0
                        val y=c.y+k*r*.45f+sin(angle).toFloat()*r*.23f
                        if(i==0)path.moveTo(x,y)else path.lineTo(x,y)
                    };drawPath(path,color,style=Stroke(t))
                }
                "star" -> polygon(10,true)
                "flame","leaf" -> {
                    val p=Path();p.moveTo(c.x,c.y-r);p.cubicTo(c.x-r*1.3f,c.y,c.x-r*.75f,c.y+r,c.x,c.y+r)
                    p.cubicTo(c.x+r,c.y+r,c.x+r,c.y-r*.35f,c.x,c.y-r);p.close()
                    drawPath(p,color,style=Stroke(t))
                    if(d.motif=="leaf")drawLine(color,c-Offset(-r*.17f,r*.45f),c+Offset(-r*.23f,r*.6f),t)
                    else drawCircle(color,r*.22f,c+Offset(0f,r*.38f))
                }
                "sun","snow" -> {
                    val n=if(d.motif=="sun")8 else 6
                    if(n==8)drawCircle(color,r*.45f,style=Stroke(t))
                    for(i in 0 until n){
                        val a=i*2*PI/n;drawLine(color,point(a,if(n==8)r*.66f else 0f),point(a),t)
                        if(n==6){drawLine(color,point(a,r*.67f),point(a+.22,r*.9f),t);drawLine(color,point(a,r*.67f),point(a-.22,r*.9f),t)}
                    }
                }
                "crescent" -> {
                    val p=Path();p.moveTo(c.x+r*.30f,c.y-r);p.cubicTo(c.x-r*1.65f,c.y-r*.9f,c.x-r*1.35f,c.y+r*1.55f,c.x+r*.70f,c.y+r*.60f)
                    p.cubicTo(c.x-r*.22f,c.y+r*.34f,c.x-r*.44f,c.y-r*.43f,c.x+r*.30f,c.y-r);p.close();drawPath(p,color,style=Stroke(t))
                }
                else -> drawCircle(color,r,style=Stroke(t))
            }
        }
        Txt("#"+d.ordinal+" · "+tr(d.ru,d.en),15,color,true)
    }
}

@Composable
fun XpPrestigePanel23(s:State, dao:XpJournal23, legacyPrestige:Int) {
    val owner=remember(dao,legacyPrestige){
        dao.careerFlow23(legacyPrestige).map<XpCareer23,Result<XpCareer23>> {Result.success(it)}
            .catch {emit(Result.failure(it))}
    }
    val careerResult by owner.collectAsState(initial=null)
    val replay by produceState<Result<XpLedger23>?>(null,s.sessions,s.sets) {
        value=null
        value=withContext(Dispatchers.Default) {runCatching {s.xpLedger23()}}
    }
    var pending by rememberSaveable { mutableStateOf<Long?>(null) }
    var preview by rememberSaveable { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var reply by remember { mutableStateOf<XpClaimStatus23?>(null) }
    var failed by remember { mutableStateOf(false) }
    val scope=rememberCoroutineScope()
    val xp=replay?.getOrNull(); val career=careerResult?.getOrNull()
    Panel {
        Txt(tr("Опыт и престиж","Experience and prestige"),18,White,true)
        if(replay?.isFailure==true || careerResult?.isFailure==true){
            Txt(tr("Не удалось прочитать журнал опыта. Престиж не изменён.","Could not read the XP journal. No prestige changed."));return@Panel
        }
        if(xp==null || career==null){Txt(tr("Чтение журнала…","Reading journal…"),13,Muted);return@Panel}
        val p=Xp23.progress(xp,career)
        PairLine(tr("Накопленный опыт","Lifetime experience"),p.totalXp.toString()+" XP",true)
        PairLine(tr("Уровень","Level"),p.level.toString()+" / 100")
        PairLine(tr("Престиж","Prestige"),p.prestige.toString())
        p.theme?.let {PrestigeArt23(it)}
        LinearProgressIndicator(progress={ (p.xpThisCycle.toDouble()/Xp23.XP_PER_PRESTIGE).toFloat().coerceIn(0f,1f) }, modifier=Modifier.fillMaxWidth())
        Txt(tr("Цикл престижа: ","Prestige cycle: ")+p.xpThisCycle+" / "+Xp23.XP_PER_PRESTIGE+" XP",13,Muted)
        Txt(tr("Завершённое занятие с рабочим подходом: 50 XP. Первые 20 рабочих подходов: по 5 XP. Это игровые очки, не цель тренировки.",
            "A completed workout with a work set earns 50 XP. Its first 20 work sets earn 5 XP each. These points are not a training target."),13,Muted)
        if(p.canClaim && !busy)Pill(tr("Получить престиж","Claim prestige")+" #"+p.nextOrdinal,true){
            reply=null;failed=false;pending=p.nextOrdinal
        }
        if(busy)Txt(tr("Сохранение…","Saving…"),13,Muted)
        when(reply){
            XpClaimStatus23.AWARDED -> Txt(tr("Новый престиж сохранён.","New prestige saved."),14,Accent,true)
            XpClaimStatus23.ALREADY_CONFIRMED -> Txt(tr("Этот престиж уже получен.","This prestige was already claimed."),14,Muted)
            XpClaimStatus23.NOT_READY,XpClaimStatus23.STALE_ORDINAL -> Txt(tr("Журнал изменился. Проверь текущий порог.","Your journal changed. Check the current threshold."),14,Muted)
            null -> Unit
        }
        if(failed)Txt(tr("Не удалось подтвердить. Сверь счётчик перед повтором.","Could not confirm. Check your count before retrying."),14,Muted)
        Pill(if(preview)tr("Скрыть оформления","Hide designs")else tr("Посмотреть 10 оформлений","Preview all 10 designs")){preview=!preview}
        if(preview){
            for(d in Xp23.designs) PrestigeArt23(d)
            Txt(tr("После десятого оформления номер престижа продолжает расти.","After the tenth design the prestige number continues to grow."),13,Muted)
        }
    }
    val target=pending
    if(target!=null)AlertDialog(
        onDismissRequest={pending=null},
        title={Text(tr("Получить престиж","Claim prestige")+" #"+target+"?")},
        text={Text(tr("Уровень начнёт следующий цикл. Накопленный опыт, записи тренировок и RP сохранятся.",
            "Your level starts its next cycle. Lifetime XP, workout history and RP are kept."))},
        dismissButton={TextButton(onClick={pending=null}){Text(tr("Отмена","Cancel"))}},
        confirmButton={TextButton(enabled=!busy && xp!=null && career!=null,onClick={
            pending=null;busy=true;failed=false
            scope.launch {try{reply=dao.claimPrestige23(target,System.currentTimeMillis(),legacyPrestige).status}
            catch(e:CancellationException){throw e}
            catch(_:Exception){failed=true}finally{busy=false}}
        }){Text(tr("Подтвердить","Confirm"))}}
    )
}

