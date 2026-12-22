package dev.rankedgym

import android.content.SharedPreferences
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import org.json.JSONObject

fun Rack.encodeRack(): String {
    val counts = JSONObject()
    pairs.forEach { (kg, n) -> counts.put(kg.toString(), n) }
    return JSONObject().put("bar", bar).put("pairs", counts).toString()
}

fun decodeRack(text: String?): Rack {
    if (text == null) return Rack()
    val data = JSONObject(text)
    val pairs = data.getJSONObject("pairs")
    return Rack(
        (data.get("bar") as Number).toDouble(),
        pairs.keys().asSequence().associate { it.toDouble() to (pairs.get(it) as Int) },
    )
}

fun SharedPreferences.rack() = decodeRack(getString("rack", null))

@Composable
private fun RackEditor(initial: Rack, close: () -> Unit, save: (Rack) -> Unit) {
    var bar by rememberSaveable { mutableStateOf(initial.bar.inputText()) }
    var pairs by rememberSaveable { mutableStateOf(initial.pairs) }
    Sheet(tr("Гриф и блины", "Bar and plates"), close) {
        Field(tr("Масса грифа, кг", "Bar weight, kg"), bar, number = true) { bar = it }
        WrapActions {
            listOf(10, 15, 20).forEach { n ->
                Pill("$n " + tr("кг", "kg"), bar.num() == n.toDouble()) { bar = n.toString() }
            }
        }
        Txt(
            tr(
                "Число пар · по одному блину с каждой стороны",
                "Available pairs · one plate on each side",
            ),
            14,
            Muted,
        )
        Pill(tr("Обнулить пары", "Clear counts")) { pairs = emptyMap() }
        plateSizes.forEach { size ->
            val n = pairs[size] ?: 0
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Txt(size.inputText() + tr(" кг", " kg"), 15, White, true, Modifier.weight(1f))
                Pill("−") { if (n > 0) pairs = pairs + (size to (n - 1)) }
                Txt(n.toString(), 16, Accent, true)
                Pill("+") { if (n < 20) pairs = pairs + (size to (n + 1)) }
            }
        }
        Primary(tr("Сохранить", "Save"), (bar.num() ?: 0.0) in 0.001..100.0) {
            save(Rack(bar.num()!!, pairs))
            close()
        }
    }
}

@Composable
fun Plates(initial: String, close: () -> Unit, apply: ((Double) -> Unit)? = null) {
    val prefs = LocalContext.current.prefs()
    var rack by remember { mutableStateOf(prefs.rack()) }
    var target by rememberSaveable { mutableStateOf(initial) }
    var editing by rememberSaveable { mutableStateOf(false) }
    val kg = target.num()
    val unit = tr(" кг", " kg")
    val loads =
        remember(kg, rack) {
            if (kg != null && kg in 0.0..2000.0) rack.options(kg) else emptyList()
        }
    Sheet(tr("Блины на штангу", "Plate calculator"), close) {
        Field(tr("Общий вес, кг", "Total weight, kg"), target, number = true) { target = it }
        Pill(
            tr("Гриф ", "Bar ") +
                rack.bar.inputText() +
                unit +
                tr(" · настроить пары", " · edit inventory")
        ) {
            editing = true
        }
        if (!prefs.contains("rack"))
            Txt(
                tr(
                    "Пример инвентаря. Укажи доступные пары перед расчётом.",
                    "Sample inventory. Set the available pairs for your gym.",
                ),
                13,
                Muted,
            )
        if (loads.isNotEmpty() && loads.first().total != kg)
            Txt(
                tr(
                    "Точный вес недоступен. Ближайшие варианты",
                    "Exact weight unavailable. Nearest options",
                ),
                14,
                Accent,
            )
        loads.forEach { load ->
            Panel {
                Txt(load.total.inputText() + unit, 22, Accent, true)
                Txt(
                    tr("На каждую сторону · ", "Per side · ") + load.side.sum().inputText() + unit,
                    15,
                    bold = true,
                )
                if (load.side.isEmpty()) Txt(tr("Только гриф", "Empty bar"), 14, Muted)
                else {
                    Row(
                        Modifier.horizontalScroll(rememberScrollState()),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(Modifier.size(38.dp, 12.dp).background(Muted))
                        load.side.forEach { p ->
                            val color =
                                when (p) {
                                    25.0 -> Color(0xffec656c)
                                    20.0 -> Color(0xff649bff)
                                    15.0 -> Color(0xffefbf5a)
                                    10.0 -> Color(0xff56c5a1)
                                    else -> Accent
                                }
                            Box(
                                Modifier.padding(horizontal = 1.dp)
                                    .size((9 + p / 2).dp, (30 + p * 1.8).dp)
                                    .background(color, RoundedCornerShape(4.dp))
                            )
                        }
                        Box(Modifier.size(20.dp, 9.dp).background(Muted))
                    }
                    Txt(
                        load.side
                            .groupingBy { it }
                            .eachCount()
                            .entries
                            .joinToString("   +   ") { (w, n) -> "$n × " + w.inputText() + unit },
                        15,
                        White,
                        true,
                    )
                }
                if (apply != null)
                    Primary(tr("Подставить ", "Use ") + load.total.inputText() + unit) {
                        apply(load.total)
                        close()
                    }
            }
        }
        if (kg != null && loads.isEmpty())
            Txt(tr("Укажи вес до 2000 кг.", "Enter up to 2000 kg."), 14, Accent)
    }
    if (editing)
        RackEditor(rack, { editing = false }) { next ->
            prefs.edit { putString("rack", next.encodeRack()) }
            rack = next
        }
}
