package dev.rankedgym

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import java.io.IOException
import java.text.NumberFormat
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val USDA_KEY21 = "fdc-sr-legacy:"
private const val RECIPE_KEY21 = "custom:recipe-"
private val fdcKey21 = Regex("fdc-sr-legacy:[1-9][0-9]{0,8}")
private val recipeRelease21 = Regex("recipe-v[1-9][0-9]{0,9}")

/** Strictly consume original or frozen source references; there is no search by name or current catalogue. */
internal fun microPortion21(portion: MealPortionSnapshot20, catalogue: MicroCatalogue21?): MicroPortion21 {
    val fdcId = portion.productKey?.takeIf(fdcKey21::matches)
        ?.removePrefix(USDA_KEY21)?.toIntOrNull()
    val eligible = portion.source == "USDA_SR_LEGACY" && portion.sourceRelease == MICRO_FDC_RELEASE21 &&
        portion.basis == FoodBasis20.PER_100_GRAMS && fdcId != null
    val origin = when {
        portion.source == "USDA_SR_LEGACY" -> MicroOrigin21.USDA
        portion.source == "MANUAL" -> MicroOrigin21.MANUAL
        isFrozenRecipePortion21(portion) -> MicroOrigin21.RECIPE_UNAVAILABLE
        else -> MicroOrigin21.CUSTOM
    }
    val values = if (eligible) catalogue?.amounts(requireNotNull(fdcId), portion.grams).orEmpty() else emptyMap()
    return MicroPortion21(portion.id, portion.name, origin, values, portion.grams,
        fdcId = fdcId.takeIf { eligible }, recipeRelease = portion.sourceRelease.takeIf { origin == MicroOrigin21.RECIPE_UNAVAILABLE })
}

private fun isFrozenRecipePortion21(p: MealPortionSnapshot20) =
    p.source == "CUSTOM" && p.productKey?.startsWith(RECIPE_KEY21) == true &&
        p.sourceRelease?.matches(recipeRelease21) == true

internal fun microDayPortions21(
    day: String,
    meals: List<Meal20>,
    legacyEntries: List<Entry>,
    catalogue: MicroCatalogue21?,
    manualName: String,
    recipeIngredients: ((MealPortionSnapshot20) -> List<MealPortionSnapshot20>?)? = null,
): List<MicroPortion21> {
    require(validDay20(day))
    val saved = meals.asSequence().filter { it.day == day && it.deletedAtMs == null }
        .flatMap { meal ->
            meal.portions.asSequence().map { p ->
                val id = meal.id + ":" + p.id
                val ingredients = if (isFrozenRecipePortion21(p) && p.grams != null && p.grams > 0.0 && p.grams.isFinite())
                    try { recipeIngredients?.invoke(p)?.takeIf { it.isNotEmpty() } }
                    catch (_: IllegalArgumentException) { null }
                    catch (_: ArithmeticException) { null }
                else null
                if (ingredients != null) frozenRecipeMicro21(id, p.name, p.grams, p.sourceRelease,
                    ingredients.map { microPortion21(it, catalogue) })
                else microPortion21(p, catalogue).copy(id = id)
            }
        }
    val manual = legacyEntries.asSequence().filter { it.day == day && legacyFoodForUi20(it) }
        .map { MicroPortion21("legacy:" + it.id, it.name.ifBlank { manualName }, MicroOrigin21.LEGACY_MANUAL) }
    return (saved + manual).toList()
}

private object LocalMicroAsset21 {
    @Volatile private var loaded: MicroCatalogue21? = null

    fun read(context: Context): MicroCatalogue21 = loaded ?: synchronized(this) {
        loaded ?: context.assets.open(MICRO_ASSET21).use(MicroCatalogue21::read).also { loaded = it }
    }
}

private data class MicroView21(
    val request: Any,
    val portions: List<MicroPortion21>,
    val totals: Map<MicroNutrient21, MicroTotal21>,
    val catalogueUnavailable: Boolean,
)

internal fun formatMicroAmount21(amount: Double, english: Boolean): String {
    val f = NumberFormat.getNumberInstance(if (english) Locale.ENGLISH else Locale.forLanguageTag("ru"))
    f.maximumFractionDigits = 3
    f.minimumFractionDigits = 0
    return if (amount > 0.0 && amount < .001) "<" + f.format(.001) else f.format(amount)
}

/** Open only from Nutrition; does not alter intake, settings, recipe history or request any permission. */
@Composable
internal fun MicroDetails21(
    day: String,
    meals: List<Meal20>,
    legacyEntries: List<Entry>,
    recipeIngredients: ((MealPortionSnapshot20) -> List<MealPortionSnapshot20>?)? = null,
    onClose: () -> Unit,
) {
    val context = LocalContext.current.applicationContext
    val english = LocalEnglish.current
    val manual = tr("КБЖУ вручную", "Manual macros")
    val request = remember(day, meals, legacyEntries, recipeIngredients, manual, context) { Any() }
    val view by produceState<MicroView21?>(null, request) {
        value = null
        val catalogue = try { withContext(Dispatchers.IO) { LocalMicroAsset21.read(context) } }
        catch (_: IOException) { null } catch (_: IllegalArgumentException) { null }
        value = withContext(Dispatchers.Default) {
            val portions = microDayPortions21(day, meals, legacyEntries, catalogue, manual, recipeIngredients)
            MicroView21(request, portions, MicroNutrient21.entries.associateWith { microTotal21(it, portions) }, catalogue == null)
        }
    }
    var groupName by rememberSaveable(day) { mutableStateOf(MicroGroup21.VITAMINS.name) }
    var selectedName by rememberSaveable(day) { mutableStateOf<String?>(null) }
    val group = remember(groupName) { MicroGroup21.entries.firstOrNull { it.name == groupName } ?: MicroGroup21.VITAMINS }
    Sheet(tr("Микронутриенты", "Micronutrients"), onClose) {
        Txt(day, 14, Muted)
        val state = view?.takeIf { it.request === request }
        when {
            state == null -> Txt(tr("Загружаю локальные данные…", "Loading local nutrient data…"), 14, Muted)
            state.portions.isEmpty() -> Txt(tr("В этот день нет записей о продуктах.", "No food entries on this day."), 15, Muted)
            else -> {
                if (state.catalogueUnavailable) Txt(tr(
                    "Локальный каталог USDA недоступен. Его значения отображаются как неизвестные.",
                    "The local USDA catalogue is unavailable. Its values are shown as unknown.",
                ), 14, Accent)
                Txt(tr(
                    "Заполненность считается по записям о еде, а не по нормам. «Нет данных» не означает ноль.",
                    "Coverage counts food entries, not targets. No data does not mean zero.",
                ), 14, Muted)
                WrapActions {
                    MicroGroup21.entries.forEach { g ->
                        Pill(tr(g.ru, g.en), group == g) { groupName = g.name; selectedName = null }
                    }
                }
                MicroNutrient21.entries.filter { it.group == group }.forEach { n ->
                    val total = state.totals.getValue(n)
                    val chosen = selectedName == n.name
                    val nutrientLabel = tr(n.ru, n.en)
                    Panel {
                        Txt(nutrientLabel, 16, bold = true)
                        val amount = total.known?.let { microQuantity21(it, n, english) }
                        Txt(when {
                            amount == null -> tr("Нет данных", "No data") + " · " + tr(n.unit.ru, n.unit.en)
                            total.complete -> tr("Сумма: ", "Total: ") + amount
                            else -> tr("Известный подытог: ", "Known subtotal: ") + amount
                        }, 14, if (total.complete) White else Muted)
                        val count = if (english)
                            "Complete: ${total.completeCount} of ${total.totalCount}. Partial: ${total.partialCount}. Missing: ${total.missingCount}."
                        else "Полные: ${total.completeCount} из ${total.totalCount}. Частичные: ${total.partialCount}. Без данных: ${total.missingCount}."
                        Txt(count, 13, Muted)
                        val actionLabel = if (chosen) tr("Скрыть вклад", "Hide contributions")
                            else tr("Вклад продуктов", "Food contributions")
                        Pill("$actionLabel · $nutrientLabel", chosen) { selectedName = if (chosen) null else n.name }
                        if (chosen) state.portions.forEach { p ->
                            MicroContribution21(p, n, english, false)
                            p.ingredients.forEach { MicroContribution21(it, n, english, true) }
                        }
                    }
                }
                Txt(tr(
                    "Источник: USDA FoodData Central, SR Legacy, апрель 2018 (CC0). Для USDA расчёт по сохранённой массе.",
                    "Source: USDA FoodData Central, SR Legacy, April 2018 (CC0). USDA amounts use recorded grams.",
                ), 13, Muted)
                if (group == MicroGroup21.OTHER) Txt(tr(
                    "Влага в продуктах не добавляется в журнал воды.",
                    "Water in food is not added to the water log.",
                ), 13, Muted)
            }
        }
    }
}

private fun microQuantity21(value: Double, nutrient: MicroNutrient21, english: Boolean): String =
    formatMicroAmount21(value, english) + " " + (if (english) nutrient.unit.en else nutrient.unit.ru)

@Composable
private fun MicroContribution21(p: MicroPortion21, n: MicroNutrient21, english: Boolean, ingredient: Boolean) {
    val value = p.value(n)
    val amount = value.known?.let { microQuantity21(it, n, english) }
    val label = when {
        amount == null -> tr("Нет данных", "No data")
        value.complete -> amount
        else -> tr("Известный подытог: ", "Known subtotal: ") + amount
    }
    val headline = if (ingredient) tr("Ингредиент: ", "Ingredient: ") + p.name else p.name
    Txt("$headline · $label", if (ingredient) 13 else 14, bold = !ingredient)
    val source = when (p.origin) {
        MicroOrigin21.USDA -> p.fdcId?.let { "USDA SR Legacy · FDC " + it } ?: tr("Источник USDA не совпал", "USDA source did not match")
        MicroOrigin21.FROZEN_RECIPE -> tr("Сохранённый рецепт", "Frozen recipe") + (p.recipeRelease?.let { " · $it" }.orEmpty())
        MicroOrigin21.LEGACY_MANUAL -> tr("Старый дневник, только КБЖУ", "Legacy log, macros only")
        MicroOrigin21.MANUAL -> tr("Ручная запись, только КБЖУ", "Manual entry, macros only")
        MicroOrigin21.CUSTOM -> tr("Свой продукт, значения не записаны", "Custom food, values not recorded")
        MicroOrigin21.RECIPE_UNAVAILABLE -> tr("Нет сохранённого состава порции", "Frozen portion recipe unavailable")
    }
    val grams = p.grams?.let { " · " + formatMicroAmount21(it, english) + tr(" г", " g") }.orEmpty()
    Txt(source + grams, 12, Muted)
}