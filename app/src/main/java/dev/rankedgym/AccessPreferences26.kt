package dev.rankedgym

import android.content.SharedPreferences
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext

internal data class AccessPreferences26(
    val reduced:Boolean=false,
    val haptics:Boolean=true,
)

// Device-level access preferences, deliberately independent of diary, restore and profile.
private const val REDUCE26="reduced-motion"
private const val HAPTICS26="haptic-confirmations"
internal val LocalAccess26 = compositionLocalOf { AccessPreferences26() }
internal val LocalReduced26 = compositionLocalOf { false }

@Composable
internal fun observeAccessibility26():AccessPreferences26{
    val p=rememberAccessStore26()
    fun read()=AccessPreferences26(p.getBoolean(REDUCE26,false),p.getBoolean(HAPTICS26,true))
    var cfg by remember(p){mutableStateOf(read())}
    DisposableEffect(p){
        val obs=SharedPreferences.OnSharedPreferenceChangeListener{_,k->
            if(k==null || k==REDUCE26 || k==HAPTICS26)cfg=read()
        }
        p.registerOnSharedPreferenceChangeListener(obs)
        onDispose{p.unregisterOnSharedPreferenceChangeListener(obs)}
    }
    return cfg
}

@Composable private fun rememberAccessStore26():SharedPreferences{
    val context=LocalContext.current.applicationContext
    return remember(context){context.getSharedPreferences("ranked.accessibility.v26",0)}
}
@Composable internal fun AccessibilitySettings26(){
    val cfg=LocalAccess26.current
    val p=rememberAccessStore26()
    val disabled=LocalReduced26.current
    Panel {
        Txt(tr("Доступность","Accessibility"),18,bold=true)
        AccessSwitch26(tr("Уменьшить движение","Reduce motion"),cfg.reduced){p.edit().putBoolean(REDUCE26,it).apply()}
        if(disabled && !cfg.reduced)Txt(tr("Уменьшение движения включено в Android.","Android is reducing motion."),14,Muted)
        AccessSwitch26(tr("Тактильный отклик кнопок","Button haptics"),cfg.haptics){p.edit().putBoolean(HAPTICS26,it).apply()}
    }
}

@Composable private fun AccessSwitch26(label:String,enabled:Boolean,change:(Boolean)->Unit){
    androidx.compose.foundation.layout.Row(
        androidx.compose.ui.Modifier.accessToggle26(enabled,change),
        verticalAlignment=androidx.compose.ui.Alignment.CenterVertically,
    ){
        Txt(label,15,mod=androidx.compose.ui.Modifier.weight(1f),lines=Int.MAX_VALUE)
        androidx.compose.material3.Switch(enabled,onCheckedChange=null)
    }
}