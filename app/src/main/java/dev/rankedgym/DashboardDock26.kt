package dev.rankedgym

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.*
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

internal fun Modifier.accessToggle26(active:Boolean,onChange:(Boolean)->Unit)=
    fillMaxWidth().heightIn(min=48.dp).toggleable(active,role=Role.Switch,onValueChange=onChange)
        .padding(vertical=6.dp)

@Composable
internal fun DashboardDock26(tab:Int,choose:(Int)->Unit){
    val labels=listOf(tr("Главная","Home"),tr("Тренировки","Training"),tr("Питание","Nutrition"),
        tr("Статистика","Statistics"),tr("Профиль","Profile"))
    val icons=listOf(Mark.HOME,Mark.WEIGHT,Mark.FOOD,Mark.CHART,Mark.USER)
    val requests=remember{List(icons.size){FocusRequester()}}
    val reduce=LocalReduced26.current
    Column(
        Modifier.fillMaxWidth().padding(horizontal=9.dp,vertical=5.dp).clip(RoundedCornerShape(25.dp))
            .background(if(LocalGlassEffects.current)CardBg.copy(.96f) else CardBg)
            .border(1.dp,GlassEdge,RoundedCornerShape(25.dp)).padding(4.dp),
        horizontalAlignment=Alignment.CenterHorizontally,
    ){
        Row(Modifier.fillMaxWidth().selectableGroup().focusGroup(),
            verticalAlignment=Alignment.CenterVertically){
            for(i in icons.indices){
                val active=i==tab
                var focused by remember{mutableStateOf(false)}
                val accent=if(active)OnBrand26 else Accent
                val color by animateColorAsState(if(active)accent else White,
                    animationSpec=if(reduce)snap() else tween(180),label="selected navigation icon")
                Column(Modifier.weight(1f).heightIn(min=48.dp).clip(RoundedCornerShape(16.dp))
                    .focusRequester(requests[i]).onFocusChanged{focused=it.isFocused}
                    .onPreviewKeyEvent {ev->
                        if(ev.type!=KeyEventType.KeyDown)false else {
                            val next=when(ev.key){Key.DirectionLeft->(i+icons.lastIndex)%icons.size
                                Key.DirectionRight->(i+1)%icons.size;else->-1}
                            if(next<0)false else {requests[next].requestFocus();true}
                        }
                    }
                    .semantics{contentDescription=labels[i]}
                    .selectable(active,role=Role.Tab){choose(i)}
                    .background(if(active)AccentFill else Color.Transparent)
                    .border(1.dp,if(focused)accent else Color.Transparent,RoundedCornerShape(16.dp))
                    .padding(vertical=9.dp),
                    verticalArrangement=Arrangement.Center,horizontalAlignment=Alignment.CenterHorizontally){
                    Glyph(icons[i],color,22)
                    Spacer(Modifier.height(3.dp))
                    Box(Modifier.size(15.dp,3.dp).clip(CircleShape).background(if(active)accent else Color.Transparent))
                }
            }
        }
        labels.getOrNull(tab)?.let{Txt(it,12,White,true,Modifier.clearAndSetSemantics{},lines=2)}
    }
}