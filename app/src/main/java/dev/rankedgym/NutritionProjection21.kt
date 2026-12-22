package dev.rankedgym

/**
 * Supplements are energy-only entries. Do not copy them into the food journal or
 * infer macronutrients from an entered energy figure. Use this projection in both the
 * diary and the widget, so absence of a recorded energy value stays visible as partial.
 */
internal fun FoodDayTotals20.withSupplementEnergy21(contribution: FoodNutrientTotal20): FoodDayTotals20 {
    require(contribution.known.isFinite() && contribution.known >= 0.0)
    require(contribution.unknownCount >= 0)
    return copy(energyKcal = FoodNutrientTotal20(
        known = energyKcal.known + contribution.known,
        unknownCount = Math.addExact(energyKcal.unknownCount, contribution.unknownCount),
    ))
}
