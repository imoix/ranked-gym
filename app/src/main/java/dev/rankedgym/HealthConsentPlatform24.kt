package dev.rankedgym

import android.app.Activity
import android.app.AlertDialog
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.health.connect.HealthConnectManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext

/** Call only from an explicit selection in the app. On result, read grants again from Android;
 * the app's "Sync" preference/selection and grants are independent. Never run sync from here. */
@Composable
fun rememberHealthPermissionRequest24(onGranted: (Set<String>) -> Unit): (Set<HealthKind24>) -> Unit {
    val context = LocalContext.current
    val provider = remember(context.applicationContext) { NativeHealthProvider24(context.applicationContext) }
    val latest by rememberUpdatedState(onGranted)
    var waiting by remember { mutableStateOf(false) }
    val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        waiting = false
        latest(provider.grants())
    }
    return { selected ->
        if (!waiting) {
            val grants = provider.grants()
            val missing = requestedHealthPermissions24(selected) - grants
            if (missing.isEmpty() || provider.availability() != HealthAvailability24.AVAILABLE) latest(grants)
            else {
                waiting = true
                try {
                    request.launch(missing.toTypedArray())
                } catch (_: RuntimeException) {
                    waiting = false
                    latest(provider.grants())
                }
            }
        }
    }
}

/** Open the OS permission UI. Revocation belongs to the user, not to a binder/settings workaround. */
@Suppress("DEPRECATION")
fun healthPermissionSettings24(context: Context): Boolean {
    val manage = Intent(HealthConnectManager.ACTION_MANAGE_HEALTH_PERMISSIONS)
        .putExtra(Intent.EXTRA_PACKAGE_NAME, context.packageName)
    val home = Intent("android.health.connect.action.HEALTH_HOME_SETTINGS")
    val details = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
        .setData(Uri.fromParts("package", context.packageName, null))
    return sequenceOf(manage, home, details).any { candidate ->
        runCatching {
            val info = context.packageManager.resolveActivity(
                candidate, PackageManager.MATCH_SYSTEM_ONLY or PackageManager.MATCH_DEFAULT_ONLY,
            )?.activityInfo ?: return@runCatching false
            candidate.component = ComponentName(info.packageName, info.name)
            if (context !is Activity) candidate.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(candidate)
            true
        }.getOrDefault(false)
    }
}

/** System-only entry point for Android's mandatory Health Connect rationale link. No data reads,
 * permissions request, user identity, external URL, or modified app settings. */
class HealthPermissionRationale24 : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val ru = resources.configuration.locales[0].language == "ru"
        AlertDialog.Builder(this)
            .setTitle(if (ru) "Ranked-gym и Health Connect" else "Ranked-gym and Health Connect")
            .setMessage(
                if (ru) {
                    "Подключение необязательно, ручной дневник работает без него. Ты выбираешь типы: сон, пульс, вариабельность пульса, шаги, вес и состав тела. Ranked-gym читает только разрешённые типы при синхронизации и сохраняет локальную копию с датой и источником. Данные не включаются в запросы ChatGPT по умолчанию.\n\nОтдельное разрешение позволяет передавать завершённые тренировки в хранилище Health Connect на этом устройстве. Другие приложения увидят их только при наличии собственных разрешений.\n\nОбмен можно отключить в Ranked-gym, а разрешения отозвать в системных настройках Health Connect."
                } else {
                    "Connecting is optional. The manual diary works without it. Choose the types you want to connect: sleep, heart rate, heart rate variability, steps, weight, and body composition. Ranked-gym reads only permitted types during sync and stores a local copy with its date and source. Health data is not included in ChatGPT prompts by default.\n\nA separate permission allows completed workouts to be sent to Health Connect on this device. Other apps can access them only under their own permissions.\n\nTurn off sync in Ranked-gym or revoke permissions in Android's Health Connect settings."
                },
            )
            .setPositiveButton(if (ru) "Готово" else "Done") { _, _ -> finish() }
            .setOnCancelListener { finish() }
            .show()
    }
}
