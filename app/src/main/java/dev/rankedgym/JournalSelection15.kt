package dev.rankedgym

import androidx.compose.runtime.Composable
import java.util.Locale

internal fun journalKey15(label: String, id: String?): String =
    if (id != null) "code:$id" else "name:" + label.trim().lowercase(Locale.ROOT)

@Composable
internal fun SidePicker15(current: TrainingSide15?, set: (TrainingSide15?) -> Unit) {
    Txt(tr("Сторона выполнения", "Training side"), 13, Muted)
    WrapActions {
        Pill(tr("Не указана", "Unspecified"), current == null || current == TrainingSide15.UNSPECIFIED) { set(null) }
        Pill(tr("Левая", "Left"), current == TrainingSide15.LEFT) { set(TrainingSide15.LEFT) }
        Pill(tr("Правая", "Right"), current == TrainingSide15.RIGHT) { set(TrainingSide15.RIGHT) }
        Pill(tr("Обе", "Both"), current == TrainingSide15.BOTH) { set(TrainingSide15.BOTH) }
    }
}
