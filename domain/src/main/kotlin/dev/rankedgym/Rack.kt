package dev.rankedgym

import kotlin.math.abs
import kotlin.math.roundToInt

data class Load(val bar: Double, val side: List<Double>) {
    val total
        get() = (bar * 1000 + side.sum() * 2000).roundToInt() / 1000.0
}

val plateSizes = listOf(25.0, 20.0, 15.0, 10.0, 5.0, 2.5, 1.25, 1.0, 0.5, 0.25)

data class Rack(
    val bar: Double = 20.0,
    val pairs: Map<Double, Int> =
        mapOf(20.0 to 4, 15.0 to 1, 10.0 to 1, 5.0 to 1, 2.5 to 1, 1.25 to 1),
) {
    init {
        require(bar in 0.001..100.0 && pairs.all { it.key in plateSizes && it.value in 0..20 })
    }

    // Each pair adds twice its plate mass. Descending traversal uses each pair only once.
    private fun combinations(): List<Load> {
        val max = minOf(4100, pairs.entries.sumOf { (size, n) -> (size * 4).toInt() * n })
        val best = arrayOfNulls<List<Double>>(max + 1)
        best[0] = emptyList()
        var high = 0
        for (size in plateSizes) {
            val step = (size * 4).toInt()
            repeat(pairs[size] ?: 0) {
                for (i in minOf(high, max - step) downTo 0) {
                    val prev = best[i] ?: continue
                    if (prev.size + 1 < (best[i + step]?.size ?: Int.MAX_VALUE))
                        best[i + step] = prev + size
                }
                high = minOf(max, high + step)
            }
        }
        return best.mapNotNull { it?.let { Load(bar, it) } }.filter { it.total <= 2000 }
    }

    private val available by lazy { combinations() }

    fun options(target: Double): List<Load> {
        val all = available
        return listOfNotNull(
                all.lastOrNull { it.total <= target },
                all.firstOrNull { it.total >= target },
            )
            .distinct()
            .sortedWith(
                compareBy<Load> { abs(((it.total - target) * 1000).roundToInt()) }
                    .thenBy { it.total }
            )
    }

    fun warmups(work: Double, percent: List<Int>): List<Double> {
        val all = available.filter { it.total < work }
        return percent
            .sorted()
            .mapNotNull { p -> all.minByOrNull { abs(it.total - work * p / 100) }?.total }
            .distinct()
    }
}
