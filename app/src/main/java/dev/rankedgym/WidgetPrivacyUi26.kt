package dev.rankedgym

import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext

@Composable
internal fun Widgets23PrivacyControl() {
    val c=LocalContext.current.applicationContext
    var hidden by remember(c){mutableStateOf(widgetsPrivate23(c))}
    Pill(if(hidden) tr("Данные в виджетах скрыты: показать","Widget data hidden: show")
         else tr("Скрыть данные в виджетах","Hide widget data"),hidden) {
        hidden=!hidden
        setWidgetsPrivate23(c,hidden)
    }
}