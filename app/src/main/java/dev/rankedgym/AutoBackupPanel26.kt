package dev.rankedgym

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.OpenDocumentTree
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date

@Composable
internal fun AutoBackupPanel26(en: Boolean) {
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    fun tr(ru: String, english: String) = if (en) english else ru
    var folder by remember { mutableStateOf<Uri?>(null) }
    var password by remember { mutableStateOf("") }
    var repeatPassword by remember { mutableStateOf("") }
    var status by remember { mutableStateOf<AutoBackupStatus26?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf(false) }
    val tree = rememberProtectedArchiveFolder26 { uri ->
        if (uri != null) {
            folder = uri
            password = ""
            repeatPassword = ""
            error = false
        }
    }

    suspend fun refresh() {
        try {
            status = AutoBackups26.status(context)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            error = true
        }
    }
    fun perform(action: suspend () -> Unit) {
        if (busy) return
        busy = true
        error = false
        scope.launch {
            try {
                action()
                folder = null
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                error = true
            } finally {
                busy = false
                password = ""
                repeatPassword = ""
            }
            refresh()
        }
    }
    LaunchedEffect(context) { refresh() }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { scope.launch { refresh() } }

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(tr("Автоматические копии", "Automatic backups"))
        Text(tr(
            "Раз в неделю Android сохраняет архив в выбранную папку, в том числе у облачного поставщика. Приложение оставляет 7 проверенных автоматических копий.",
            "Once a week Android saves an archive to your chosen folder, including a cloud provider if selected. The app keeps 7 verified automatic backups.",
        ))
        val current = status
        Text(when {
            current?.enabled == true -> tr("Включено", "On")
            current != null -> tr("Выключено", "Off")
            else -> tr("Проверяем состояние…", "Checking status…")
        })
        current?.lastSuccess?.let {
            val date = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(it))
            Text(tr("Последняя успешная копия: $date", "Last successful backup: $date"))
        }
        if (current?.enabled == true) when (current.state) {
            AutoBackupState26.READY -> Text(tr("Первая копия ожидается", "Waiting for first backup"))
            AutoBackupState26.FOLDER_UNAVAILABLE -> Text(tr(
                "Папка недоступна. Выбери её снова. Предыдущие копии не удалены.",
                "The folder is unavailable. Choose it again. Earlier backups were not deleted.",
            ))
            AutoBackupState26.PASSWORD_UNAVAILABLE -> Text(tr(
                "Сохранённый пароль недоступен. Настрой копии заново.",
                "The saved password is unavailable. Set up backups again.",
            ))
            AutoBackupState26.PRUNE_FAILED -> Text(tr(
                "Новая копия готова, но не все старые копии удалось удалить.",
                "The new backup is ready, but some old backups could not be removed.",
            ))
            AutoBackupState26.FAILED -> Text(tr(
                "Новая копия не сохранена. Проверь место и доступ к папке.",
                "The new backup wasn't saved. Check free space and folder access.",
            ))
            AutoBackupState26.SAVED -> Unit
        }
        Row {
            TextButton(onClick = { tree() }, enabled = !busy) {
                Text(tr("Выбрать папку", "Choose folder"))
            }
            if (current?.enabled == true) TextButton(
                onClick = { perform { AutoBackups26.disable(context) } }, enabled = !busy,
            ) { Text(tr("Выключить", "Turn off")) }
        }
        folder?.let { selected ->
            Text(tr(
                "Запомни этот пароль: он нужен для открытия копии на другом устройстве. Без него архив не восстановить.",
                "Keep this password: you need it to open a backup on another device. The backup can't be restored without it.",
            ))
            OutlinedTextField(
                value = password, onValueChange = { if (it.length <= 256) password = it },
                label = { Text(tr("Пароль архива", "Archive password")) },
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                singleLine = true, enabled = !busy, modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = repeatPassword, onValueChange = { if (it.length <= 256) repeatPassword = it },
                label = { Text(tr("Повтори пароль", "Repeat password")) },
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                singleLine = true, enabled = !busy, modifier = Modifier.fillMaxWidth(),
            )
            TextButton(
                onClick = { perform { AutoBackups26.enable(context, selected, password) } },
                enabled = !busy && password.length >= 8 && password.isNotBlank() && password == repeatPassword,
            ) { Text(tr("Включить копии", "Enable backups")) }
        }
        if (error) Text(tr(
            "Не удалось изменить настройки копирования. Проверь доступ к папке и попробуй ещё раз.",
            "Couldn't change backup settings. Check folder access and try again.",
        ))
    }
}
