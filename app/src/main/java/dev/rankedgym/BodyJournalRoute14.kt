package dev.rankedgym

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.*
import java.time.LocalDate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** Room is the only source for the body journal; a profile field is only a suggested input. */
@Composable
internal fun BodyJournalRoute14(vm: GymVM, profile: Profile14, today: LocalDate, onBack: () -> Unit) {
    var rows by remember(vm) { mutableStateOf<List<BodyMeasurement14>?>(null) }
    var loadFailed by remember { mutableStateOf(false) }
    var writeFailed by remember { mutableStateOf(false) }
    var attempt by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(vm, attempt) {
        loadFailed = false
        try {
            vm.data.bodyFlow14().collect { rows = it }
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: Exception) {
            loadFailed = true
        }
    }
    fun change(action: suspend Journal.() -> Unit) {
        scope.launch {
            try {
                vm.data.action()
                writeFailed = false
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                writeFailed = true
            }
        }
    }
    val current = rows
    when {
        loadFailed -> Page(tr("Журнал тела", "Body journal")) {
            Pill(tr("Назад", "Back"), action = onBack)
            Txt(tr("Не удалось прочитать замеры.", "Could not read the measurements."), 14, Muted)
            Primary(tr("Повторить", "Try again")) { attempt++ }
        }
        current == null -> LinearProgressIndicator()
        else -> Column {
            if (writeFailed) Txt(tr("Не удалось сохранить изменение. Попробуй ещё раз.",
                "The change could not be saved. Try again."), 14, Muted)
            BodyJournalScreen14(
                rows = current,
                onAdd = { row -> change { insertBody14(row) } },
                onEdit = { row -> change { check(editBody14(row)) } },
                onTrash = { id -> change { trashBody14(id) } },
                onRestore = { id -> change { restoreBody14(id) } },
                ageYears = profile.ageYears,
                sex = when (profile.sex) {
                    "male" -> BodyFatSex14.MALE
                    "female" -> BodyFatSex14.FEMALE
                    else -> null
                },
                heightCm = profile.heightCm,
                weightKg = profile.weightKg,
                today = today,
                onBack = onBack,
            )
        }
    }
}