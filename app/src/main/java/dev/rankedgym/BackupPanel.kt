package dev.rankedgym

import android.app.Activity
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.*
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import java.time.*
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.*

private enum class Step {
    EXPORT,
    OPEN,
    REVIEW,
    BUSY,
}

@Composable
private fun Secret(label: String, value: String, set: (String) -> Unit) {
    OutlinedTextField(
        value,
        { if (it.length <= 256) set(it) },
        modifier = Modifier.fillMaxWidth(),
        label = { Text(label) },
        singleLine = true,
        shape = RoundedCornerShape(14.dp),
        keyboardOptions =
            KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
        visualTransformation = PasswordVisualTransformation(),
    )
}

@Composable
fun BackupPanel(active: Boolean, vm: GymVM = viewModel()) {
    val c = LocalContext.current
    val prefs = c.prefs()
    val scope = rememberCoroutineScope()
    val en = LocalEnglish.current
    val dao = vm.data
    val canUndo by remember { dao.canUndo() }.collectAsStateWithLifecycle(false)
    var step by remember { mutableStateOf<Step?>(null) }
    var password by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var status by rememberSaveable { mutableStateOf("") }
    var file by remember { mutableStateOf<Uri?>(null) }
    var incoming by remember { mutableStateOf<Archive?>(null) }
    var rollback by remember { mutableStateOf(false) }

    fun reset() {
        password = ""
        confirm = ""
        incoming = null
        file = null
        step = null
    }
    fun job(work: suspend () -> Unit) {
        status = ""
        step = Step.BUSY
        scope.launch {
            try {
                work()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                reset()
                status =
                    if (en) "Operation failed. Check the file, password and storage space."
                    else "Не удалось завершить операцию. Проверь файл, пароль и свободное место."
            }
        }
    }

    val save =
        rememberProtectedCreateArchive26 { uri ->
            if (uri == null) {
                reset()
                vm.outgoing = null
            } else
                job {
                    val bytes = checkNotNull(vm.outgoing)
                    vm.outgoing = null
                    withContext(Dispatchers.IO) {
                        checkNotNull(c.contentResolver.openOutputStream(uri, "wt")).use {
                            it.write(bytes)
                        }
                    }
                    reset()
                    status = if (en) "Backup saved" else "Резервная копия сохранена"
                }
        }
    val picker =
        rememberProtectedOpenDocument26("backup") { uri ->
            if (uri != null) {
                reset()
                status = ""
                rollback = false
                file = uri
                step = Step.OPEN
            }
        }
    Panel {
        Txt(tr("Резервные копии", "Backups"), 20, bold = true)
        Txt(
            tr(
                "Занятия, питание, планы и профиль в одном файле .rgym с паролем.",
                "Workouts, meals, plans and profile in one password-protected .rgym file.",
            ),
            14,
            Muted,
        )
        Primary(tr("Создать копию", "Create backup")) {
            status = ""
            step = Step.EXPORT
        }
        if (active)
            Txt(
                tr(
                    "Перед восстановлением заверши тренировку.",
                    "Finish your workout before restoring.",
                ),
                13,
                Muted,
            )
        else {
            Pill(tr("Открыть файл", "Open file")) { picker(arrayOf("*/*")) }
            if (canUndo)
                Pill(tr("Вернуться к предыдущим данным", "Undo last restore")) {
                    rollback = true
                    job {
                        incoming =
                            withContext(Dispatchers.IO) {
                                ArchiveCodec.decode(checkNotNull(dao.slot("rollback")))
                            }
                        step = Step.REVIEW
                    }
                }
        }
        if (status.isNotEmpty()) Txt(status, 14, Accent)
        AutoBackupPanel26(en)
    }
    if (step != null)
        Sheet(
            when (step) {
                Step.EXPORT -> tr("Новая копия", "New backup")
                Step.OPEN -> tr("Открыть копию", "Open backup")
                Step.REVIEW ->
                    if (rollback) tr("Точка возврата", "Restore point")
                    else tr("Проверка копии", "Review backup")
                else -> tr("Обработка", "Processing")
            },
            { if (step != Step.BUSY) reset() },
        ) {
            when (step) {
                Step.EXPORT -> {
                    Txt(
                        tr(
                            "Минимум 8 символов. Без пароля файл нельзя восстановить. Сохрани его отдельно от приложения.",
                            "At least 8 characters. Keep the password safe. It is required for recovery.",
                        ),
                        14,
                        Muted,
                    )
                    Secret(tr("Пароль", "Password"), password) { password = it }
                    Secret(tr("Повтори пароль", "Confirm password"), confirm) { confirm = it }
                    if (confirm.isNotEmpty() && password != confirm)
                        Txt(tr("Пароли различаются", "Passwords do not match"), 13, Accent)
                    Primary(
                        tr("Выбрать папку", "Choose location"),
                        password.length >= 8 && password.isNotBlank() && password == confirm,
                    ) {
                        job {
                            val key = password
                            password = ""
                            confirm = ""
                            vm.outgoing =
                                withContext(Dispatchers.IO) {
                                    ArchiveCodec.encrypt(dao.snapshot(prefs.portable()), key)
                                }
                            val stamp =
                                LocalDateTime.now()
                                    .format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"))
                            save("RankedGym-$stamp.rgym")
                        }
                    }
                }
                Step.OPEN -> {
                    Secret(tr("Пароль от файла", "File password"), password) { password = it }
                    Primary(tr("Проверить файл", "Check file"), password.length >= 8) {
                        job {
                            val key = password
                            password = ""
                            incoming =
                                withContext(Dispatchers.IO) {
                                    val bytes =
                                        checkNotNull(
                                                c.contentResolver.openInputStream(
                                                    checkNotNull(file)
                                                )
                                            )
                                            .use { ArchiveCodec.read(it) }
                                    ArchiveCodec.decrypt(bytes, key)
                                }
                            step = Step.REVIEW
                        }
                    }
                }
                Step.REVIEW ->
                    incoming?.let { archive ->
                        PairLine(tr("Дата копии", "Backup date"), archive.created.day().toString())
                        PairLine(
                            tr("Занятия с черновиками", "Workouts incl. drafts"),
                            archive.sessions.count { it.deletedAt == null }.toString(),
                        )
                        PairLine(
                            tr("В корзине", "In trash"),
                            archive.sessions.count { it.deletedAt != null }.toString(),
                        )
                        PairLine(tr("Подходы", "Sets"), archive.sets.size.toString())
                        PairLine(
                            tr("Ручные записи и вода", "Manual entries and water"),
                            archive.entries.size.toString(),
                        )
                        val coverage=archive.coverage26()
                        PairLine(tr("Профиль / настройки","Profile / settings"),when {
                            coverage.hasProfile -> tr("Профиль и настройки","Profile and settings")
                            coverage.settingCount>0 -> tr("Прежние настройки","Legacy settings")
                            else -> tr("Нет","None")
                        })
                        PairLine(tr("Записей планов / версий рецептов","Plan records / recipe versions"),
                            listOf(coverage.plans,coverage.recipeVersions).joinToString(" / "))
                        PairLine(tr("Замеры / серии / достижения","Measurements / series episodes / achievements"),
                            listOf(coverage.measurements,coverage.series,coverage.achievements).joinToString(" / "))
                        Txt(tr("Встроенные модели, иллюстрации и справочники поставляются с приложением.",
                            "Built-in models, illustrations and catalogues come with the app."),13,Muted)
                        Txt(tr("История обмена и разрешения остаются на этом устройстве, но ссылки отмены импорта будут сброшены.",
                            "Exchange history and permissions stay on this device, but past import undo links will be reset."),13,Muted)
                        val food=archive.food20
                        PairLine(tr("Приёмы пищи", "Meals"),
                            (food?.meals?.count { it.deletedAtMs==null } ?: 0).toString())
                        PairLine(tr("Приёмы в корзине", "Meals in trash"),
                            (food?.meals?.count { it.deletedAtMs!=null } ?: 0).toString())
                        PairLine(tr("Шаблоны / версии целей / свои продукты", "Templates / goal versions / custom foods"),
                            listOf(food?.templates?.size ?: 0,food?.goals?.size ?: 0,
                                food?.catalogue?.custom?.size ?: 0).joinToString(" / "))
                        if(food==null) Txt(
                            tr("В этой копии нет данных нового дневника питания.",
                                "This backup has no new food diary data."),13,Muted,
                        )
                        Txt(
                            tr(
                                "Текущие записи и настройки будут заменены. Сохраним на устройстве одну точку возврата до следующей замены.",
                                "This replaces current entries and settings. One local undo point will remain until the next restore.",
                            ),
                            14,
                            Muted,
                        )
                        Primary(tr("Заменить мои данные", "Replace my data"), !active) {
                            job {
                                withContext(Dispatchers.IO + NonCancellable) {
                                    dao.replaceAndFinish26(archive,prefs)
                                    refreshWidgets(c.applicationContext)
                                }
                                reset()
                                status = if (en) "Restore complete" else "Данные восстановлены"
                                (c as? Activity)?.recreate()
                            }
                        }
                        Pill(tr("Отмена", "Cancel")) { reset() }
                    }
                Step.BUSY -> LinearProgressIndicator(Modifier.fillMaxWidth())
                null -> Unit
            }
        }
}
