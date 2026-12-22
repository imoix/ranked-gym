package dev.rankedgym

import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.viewModelScope
import java.time.ZoneId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.serialization.json.*

internal const val MAX_IMPORTED_TARGETS14=40
private const val maxTargetJson14=16_000
private const val sampleTargets14="""{"version":1,"references":[{"exercise":"Bench press","kg":100}]}"""
internal data class ImportedRankTarget14(val movement:Movement,val kg:Double)

/** Only listed movement IDs or names and positive explicit kg; no journal input. */
internal fun parseRankTargets14(raw:String, book:ExerciseBook):List<ImportedRankTarget14> {
    require(raw.length<=maxTargetJson14)
    val root=Json.parseToJsonElement(raw) as? JsonObject ?: error("Invalid object")
    require(root.keys==setOf("version","references") && root["version"]==JsonPrimitive(1))
    val refs=root["references"] as? JsonArray ?: error("Invalid references")
    require(refs.size in 1..MAX_IMPORTED_TARGETS14)
    val byStableId=book.all.associateBy { it.id }
    val used=hashSetOf<String>()
    return refs.map { entry ->
        val row=entry as? JsonObject ?: error("Invalid target")
        require(row.keys==setOf("exercise","kg"))
        val name=row["exercise"] as? JsonPrimitive ?: error("Invalid name")
        require(name.isString)
        val title=name.content.trim()
        require(title.length in 1..80 && title.none { it.isISOControl() })
        val move=byStableId[title] ?: book.find(title) ?: error("Unknown movement")
        require(move.id !in book.hidden && used.add(move.id))
        val amount=row["kg"] as? JsonPrimitive ?: error("Invalid weight")
        require(!amount.isString)
        val kg=amount.doubleOrNull ?: error("Invalid weight")
        require(kg.isFinite() && kg in .1..2000.0)
        ImportedRankTarget14(move,kg)
    }
}

@Composable
internal fun OnboardingReferenceImport14(ctx:OnboardingPaneContext, close:()->Unit) {
    val book=LocalBook.current
    val android=LocalContext.current
    var raw by rememberSaveable { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val rows=remember(raw,book) { runCatching { parseRankTargets14(raw,book) }.getOrNull() }
    Sheet(tr("Импорт ориентиров", "Import strength targets"),{ if(!busy) close() }) {
        Txt(tr(
            "Вставь JSON с упражнениями и ориентирами в килограммах. Он меняет только личную калибровку с сегодняшнего дня.",
            "Paste JSON with exercises and targets in kilograms. This only changes personal calibration starting today."
        ),14,Muted)
        if(!busy) {
            Field("JSON",raw,multiline=true) { raw=it.take(maxTargetJson14+1); failed=false }
            Pill(tr("Показать пример", "Show example")) { raw=sampleTargets14; failed=false }
        }
        if(raw.isNotBlank() && rows==null) Txt(tr(
            "Проверь версию 1, список references, уникальные названия и числовой вес от 0,1 до 2000 кг.",
            "Check version 1, the references list, distinct known movements, and numeric weights from 0.1 to 2000 kg."
        ),14,Muted)
        rows?.forEach { row -> PairLine(row.movement.label(),row.kg.inputText()+tr(" кг"," kg")) }
        if(failed) Txt(tr("Ориентиры не сохранены. Попробуй ещё раз.", "Targets were not saved. Try again."),14,Accent)
        Primary(tr("Сохранить ориентиры", "Save targets"), rows!=null && !busy) {
            if(busy) return@Primary
            val input=rows ?: return@Primary
            busy=true
            ctx.vm.viewModelScope.launch {
                try {
                    val time=now()
                    val zone=ZoneId.systemDefault().id
                    ctx.vm.data.saveCalibrationBatch(input.map { RankCalibrationRecord(uid(),it.movement.id,time,zone,it.kg) })
                } catch(cancelled:CancellationException) {
                    throw cancelled
                } catch(_:Exception) {
                    failed=true
                    busy=false
                    return@launch
                }
                refreshWidgets(android)
                close()
            }
        }
    }
}
