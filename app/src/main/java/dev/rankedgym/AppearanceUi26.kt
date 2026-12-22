package dev.rankedgym

import android.app.UiModeManager
import android.content.Context
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import java.util.function.Consumer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable

/** Optional extension in ProfileSettings14; older archives omit it. Order is serialized as wire IDs. */
@Serializable
data class AppearanceDisk26(
    val palette:String=Theme26.CARBON.id,
    val highContrast:Boolean=false,
    val systemFont:Boolean=false,
    val order:List<String> = Block26.entries.map { it.id },
    val hidden:Set<String> = emptySet(),
) {
    fun layout()=Layout26(order.map(Block26::parse),hidden.map(Block26::parse).toSet())
    fun validate():AppearanceDisk26 { Theme26.parse(palette); layout();return this }
    fun withLayout(value:Layout26)=copy(order=value.order.map{it.id},hidden=value.hidden.map{it.id}.toSet())
}

internal val LocalPalette26=staticCompositionLocalOf { Theme26.CARBON.palette(true) }
internal val LocalAppearance26=staticCompositionLocalOf { AppearanceDisk26() }
internal fun Int.color26()=Color(0xff000000L or toLong())

@Composable
internal fun AppearanceProvider26(settings:ProfileSettings14?,content:@Composable ()->Unit) {
    val ctx=LocalContext.current
    val ui=remember(ctx){ctx.getSystemService(UiModeManager::class.java)}
    val wm=remember(ctx){ctx.getSystemService(WindowManager::class.java)}
    var blur by remember(wm){mutableStateOf(wm?.isCrossWindowBlurEnabled==true)}
    var systemContrast by remember(ui){mutableFloatStateOf(ui?.contrast ?: 0f)}
    DisposableEffect(ui,wm) {
        val b=Consumer<Boolean>{blur=it}
        val h=UiModeManager.ContrastChangeListener {systemContrast=it}
        wm?.addCrossWindowBlurEnabledListener(ctx.mainExecutor,b)
        ui?.addContrastChangeListener(ctx.mainExecutor,h)
        blur=wm?.isCrossWindowBlurEnabled==true
        systemContrast=ui?.contrast ?: 0f
        onDispose {wm?.removeCrossWindowBlurEnabledListener(b);ui?.removeContrastChangeListener(h)}
    }
    val current=settings?.appearance26 ?: AppearanceDisk26()
    val theme=Theme26.parse(current.palette)
    val high=current.highContrast || systemContrast>=.5f
    val scheme=theme.palette(isSystemInDarkTheme(),high)
    val glass=glass26(theme,settings?.theme!="solid",blur,high)
    val view=LocalView.current
    val window=(ctx as? ComponentActivity)?.window
    SideEffect {
        if(window!=null) WindowCompat.getInsetsController(window,view).apply {
            isAppearanceLightStatusBars=scheme.light
            isAppearanceLightNavigationBars=scheme.light
        }
    }
    CompositionLocalProvider(LocalAppearance26 provides current,LocalPalette26 provides scheme,LocalGlassEffects provides glass) {
        val base=if(scheme.light) lightColorScheme() else darkColorScheme()
        MaterialTheme(colorScheme=base.copy(primary=scheme.accentText.color26(),onPrimary=scheme.background.color26(),
            primaryContainer=scheme.brand.color26(),onPrimaryContainer=scheme.onBrand.color26(),
            background=scheme.background.color26(),onBackground=scheme.text.color26(),
            surface=scheme.card.color26(),onSurface=scheme.text.color26(),
            surfaceVariant=scheme.card.color26(),onSurfaceVariant=scheme.secondary.color26(),
            surfaceContainerLowest=scheme.background.color26(),surfaceContainerLow=scheme.card.color26(),
            surfaceContainer=scheme.card.color26(),surfaceContainerHigh=scheme.card.color26(),
            surfaceContainerHighest=scheme.card.color26(),outline=scheme.edge.color26(),outlineVariant=scheme.edge.color26()),content=content)
    }
}

@Composable
internal fun AppearanceSection26(settings:ProfileSettings14) {
    val en=LocalEnglish.current
    val ctx=LocalContext.current
    val store=remember(ctx.applicationContext){ctx.profileStore14()}
    val scope=rememberCoroutineScope()
    var open by rememberSaveable {mutableStateOf(false)}
    var failed by rememberSaveable {mutableStateOf(false)}
    val current=settings.appearance26 ?: AppearanceDisk26()
    val layout=current.layout()
    fun change(f:(ProfileSettings14)->ProfileSettings14) {
        scope.launch {
            try {store.update{it.copy(settings=f(it.settings))};failed=false}
            catch(e:CancellationException){throw e} catch(_:Exception){failed=true}
        }
    }
    fun edit(f:(AppearanceDisk26)->AppearanceDisk26) =
        change { it.copy(appearance26=f(it.appearance26 ?: AppearanceDisk26()).validate()) }
    Panel {Primary(tr("Оформление и главная","Appearance and home")){open=true}}
    if(open) Sheet(tr("Оформление и главная","Appearance and home"),{open=false}) {
        Txt(tr("Тема","Theme"),19,bold=true)
        WrapActions { Theme26.entries.forEach { t ->
            Pill(if(en) t.en else t.ru,current.palette==t.id) {edit{it.copy(palette=t.id)}}
        }}
        WrapActions {
            Pill(tr("Сплошные поверхности","Solid surfaces"),settings.theme=="solid") {
                change{it.copy(theme=if(it.theme=="solid") "glass" else "solid")}
            }
            Pill(tr("Высокий контраст","High contrast"),current.highContrast) {edit{it.copy(highContrast=!it.highContrast)}}
            Pill(tr("Системный шрифт","System font"),current.systemFont) {edit{it.copy(systemFont=!it.systemFont)}}
        }
        Txt(tr("Без системного размытия фон сплошной. Масштаб текста берётся из настроек телефона.",
            "When system blur is off, surfaces are solid. Text follows the phone’s font scale."),14,Muted)
        Txt(tr("Блоки главной","Home blocks"),19,bold=true)
        Txt(Units26.blocks(layout.visible.size,en)+" · "+tr("Быстрый старт всегда доступен","Quick start always available"),14,Muted)
        layout.order.forEachIndexed { idx,block ->
            key(block.id) {
                val label=if(en) block.en else block.ru
                val visible=block !in layout.hidden
                Txt(label,16,bold=true)
                WrapActions {
                    Pill((if(visible) tr("Виден: ","Visible: ") else tr("Скрыт: ","Hidden: "))+label,visible) {
                        edit{it.withLayout(it.layout().toggle(block))}
                    }
                    if(idx>0) Pill(tr("Выше: ","Move up: ")+label) {edit{it.withLayout(it.layout().move(block,-1))}}
                    if(idx<layout.order.lastIndex) Pill(tr("Ниже: ","Move down: ")+label) {edit{it.withLayout(it.layout().move(block,1))}}
                }
            }
        }
        Primary(tr("Сбросить порядок и видимость","Reset order and visibility")) {edit{it.withLayout(Layout26())}}
        if(failed) Txt(tr("Настройки не сохранены. Повтори попытку.","Settings not saved. Try again."),14,
            mod=Modifier.semantics {liveRegion=LiveRegionMode.Polite})
    }
}
