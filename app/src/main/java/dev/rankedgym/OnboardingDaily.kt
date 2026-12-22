package dev.rankedgym

import android.Manifest
import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect

@Composable
fun OnboardingDailyPane(ctx: OnboardingPaneContext) {
    val settings=ctx.state.settings
    val android=LocalContext.current
    var kcal by rememberSaveable { mutableStateOf(ctx.draft("daily.kcal") ?: settings.calorieGoal.takeIf { it>0 }?.toString().orEmpty()) }
    var water by rememberSaveable { mutableStateOf(ctx.draft("daily.water") ?: settings.waterGoalMl.takeIf { it>0 }?.toString().orEmpty()) }
    var glass by rememberSaveable { mutableStateOf(ctx.draft("daily.glass") ?: settings.glassMl.toString()) }
    var supplements by rememberSaveable { mutableStateOf(settings.supplementNotes.orEmpty()) }
    val alertOn="rest" in settings.notificationCategories
    var permission by remember { mutableStateOf(android.canNotify()) }
    val request=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { permission=android.canNotify() }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { permission=android.canNotify() }

    Panel {
        Txt(tr("Питание и вода", "Food and water"),19,bold=true)
        Txt(tr("Цели вводятся вручную. Пусто — без цели. Дневник доступен в обоих случаях.",
            "Set your own targets. Leave a field blank for no target. The diary keeps working either way."),14,Muted)
        Field(tr("Энергия, ккал", "Energy, kcal"),kcal,number=true) {
            kcal=it
            dailyDraft14(ctx,"daily.kcal",it) { s,raw -> dailyTarget14(raw)?.let { s.copy(calorieGoal=it,dietMode="manual") } ?: s }
        }
        Field(tr("Вода, мл", "Water, ml"),water,number=true) {
            water=it
            dailyDraft14(ctx,"daily.water",it) { s,raw -> dailyTarget14(raw)?.let { s.copy(waterGoalMl=it) } ?: s }
        }
        Field(tr("Объём стакана, мл", "Glass size, ml"),glass,number=true) {
            glass=it
            dailyDraft14(ctx,"daily.glass",it) { s,raw -> glassVolume14(raw)?.let { s.copy(glassMl=it) } ?: s }
        }
        if(dailyTarget14(kcal)==null || dailyTarget14(water)==null)
            Txt(tr("Некорректная цель не сохранена. Введи целое число до 50 000.",
                "Invalid target not saved. Enter a whole number up to 50,000."),13,Muted)
        if(glassVolume14(glass)==null)
            Txt(tr("Объём не сохранён. Введи 1–2000 мл.", "Glass size not saved. Enter 1–2000 ml."),13,Muted)
    }
    Panel {
        Txt(tr("Добавки", "Supplements"),19,bold=true)
        Field(tr("Личная заметка", "Personal note"),supplements,multiline=true) { raw ->
            supplements=raw.take(500)
            val value=supplements.takeIf { it.isNotBlank() }
            ctx.update { it.copy(settings=it.settings.copy(supplementNotes=value)) }
        }
        Txt(tr("Заметка остаётся в профиле. Учёт и напоминания о добавках пока недоступны.",
            "The note stays in your profile. Supplement tracking and reminders are not available yet."),13,Muted)
    }
    Panel {
        Txt(tr("Оформление", "Appearance"),19,bold=true)
        WrapActions {
            Pill(tr("Тёмное стекло","Dark glass"),settings.theme!="solid") {
                ctx.update { it.copy(settings=it.settings.copy(theme="glass")) }
            }
            Pill(tr("Однотонное тёмное","Solid dark"),settings.theme=="solid") {
                ctx.update { it.copy(settings=it.settings.copy(theme="solid")) }
            }
        }
    }
    Panel {
        Txt(tr("Уведомления", "Notifications"),19,bold=true)
        WrapActions {
            Pill(tr("Отдых: вкл.","Rest timer: on"), alertOn) {
                ctx.update { it.copy(settings=it.settings.copy(notificationCategories=it.settings.notificationCategories+"rest")) }
            }
            Pill(tr("Отдых: выкл.","Rest timer: off"), !alertOn) {
                ctx.update { it.copy(settings=it.settings.copy(notificationCategories=it.settings.notificationCategories-"rest")) }
            }
        }
        if(alertOn && !permission) {
            Txt(tr("Android пока блокирует фоновые уведомления. Таймер внутри приложения продолжит работать.",
                "Android blocks background notifications. The in-app timer still works."),13,Muted)
            WrapActions {
                Pill(tr("Разрешить в Android","Allow in Android")) { request.launch(Manifest.permission.POST_NOTIFICATIONS) }
                Pill(tr("Настройки Android","Android settings")) {
                    val intent=Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE,android.packageName)
                    runCatching { android.startActivity(intent) }
                }
            }
        }
        Txt(tr("Уведомления о воде и добавках пока недоступны.",
            "Water and supplement notifications are not available yet."),13,Muted)
    }
    Panel {
        Txt(tr("Часы и Health Connect", "Watch and Health Connect"),19,bold=true)
        Txt(tr("Подключение пока недоступно. Дневник работает без часов. Этот выбор не запрашивает разрешения и не передаёт данные.",
            "Setup is not available yet. The diary works without a watch. This choice requests no permissions and sends no data."),14,Muted)
        WrapActions {
            Pill(tr("Не подключать", "Skip"),!settings.wearInterest) {
                ctx.update { it.copy(settings=it.settings.copy(wearInterest=false)) }
            }
            Pill(tr("Рассмотреть позже", "Consider later"),settings.wearInterest) {
                ctx.update { it.copy(settings=it.settings.copy(wearInterest=true)) }
            }
        }
    }
}

@Composable
fun OnboardingDailySummary(ctx: OnboardingPaneContext) {
    val s=ctx.state.settings
    PairLine(tr("Энергия","Energy"),s.calorieGoal.takeIf { it>0 }?.let { "$it "+tr("ккал", "kcal") } ?: "—")
    PairLine(tr("Вода","Water"),s.waterGoalMl.takeIf { it>0 }?.let { "$it "+tr("мл", "ml") } ?: "—")
    PairLine(tr("Стакан","Glass"),s.glassMl.toString()+" "+tr("мл","ml"))
}

private fun dailyDraft14(ctx:OnboardingPaneContext,key:String,raw:String,updated:(ProfileSettings14,String)->ProfileSettings14) {
    // One DataStore update: keep exact input for resume, commit only accepted values.
    ctx.update { before -> before.copy(
        settings=updated(before.settings,raw),
        onboarding=before.onboarding.copy(draft=before.onboarding.draft+(key to raw)),
    ) }
}
