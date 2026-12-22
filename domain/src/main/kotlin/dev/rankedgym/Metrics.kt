package dev.rankedgym

import kotlin.math.roundToInt

enum class Muscle(val ru: String, val en: String, val pieces: String) {
    CHEST("Грудь", "Chest", "pectoralis"),
    SHOULDERS("Плечи", "Shoulders", "deltoid"),
    BICEPS("Бицепс", "Biceps", "biceps brachii"),
    BRACHIALIS("Брахиалис", "Brachialis", " brachialis"),
    TRICEPS("Трицепс", "Triceps", "triceps brachii"),
    FOREARMS(
        "Предплечья",
        "Forearms",
        "brachioradialis|carpi|pronator|supinator|palmaris|flexor digitorum profundus|flexor digitorum superficialis|extensor digitorum$",
    ),
    TRAPS("Трапеции", "Traps", "trapezius"),
    LATS("Широчайшие", "Lats", "latissimus|teres major"),
    BACK("Середина спины", "Mid back", "rhomboid|infraspinatus|teres minor|supraspinatus"),
    LOWER(
        "Поясница",
        "Lower back",
        "lumborum|longissimus thoracis|iliocostalis thoracis|thoracolumbar fascia|spinalis thoracis",
    ),
    ABS("Пресс", "Abs", "rectus abdominis|linea alba"),
    OBLIQUES("Косые", "Obliques", "internal oblique|external oblique|transversus abdominis"),
    SERRATUS("Зубчатые", "Serratus", "serratus anterior"),
    GLUTES("Ягодицы", "Glutes", "gluteus"),
    QUADS("Квадрицепс", "Quads", "rectus femoris|vastus"),
    HAMS("Задняя часть бедра", "Hamstrings", "biceps femoris|semimembranosus|semitendinosus"),
    ADDUCTORS(
        "Приводящие",
        "Adductors",
        "adductor (brevis|longus|magnus|minimus)|gracilis|pectineus",
    ),
    CALVES("Икры", "Calves", "soleus|gastrocnemius|calcaneal tendon"),
    SHINS("Передняя голень", "Shins", "tibialis anterior|extensor digitorum longus"),
    NECK("Шея", "Neck", "sternocleidomastoid|scalenus|splenius|cervicis|capitis|hyoid");

    private val pattern = Regex(pieces, RegexOption.IGNORE_CASE)

    companion object {
        fun forMesh(name: String) = entries.firstOrNull { it.pattern.containsMatchIn(name) }
    }
}

data class Lift(val kg: Double, val reps: Int)

data class Imported(val name: String, val lift: Lift)

data class Preview(val sets: List<Imported>, val skipped: List<String>)

object Metrics {
    fun maxKg(kg: Double, reps: Int): Double? =
        when {
            !kg.isFinite() || kg <= 0 || reps !in 1..12 -> null
            reps == 1 -> kg
            else -> (kg * (1 + reps / 30.0)).takeIf { it.isFinite() }
        }

    fun score(
        strength: Int,
        volume: Int,
        consistency: Int,
        progress: Int,
        cap: Int,
        idle: Int,
    ): Int {
        require(listOf(strength, volume, consistency, progress, cap).all { it in 0..2099 })
        val raw = (strength * .50 + volume * .20 + consistency * .15 + progress * .15).roundToInt()
        return (minOf(raw, cap) - penalty(idle)).coerceAtLeast(0)
    }

    fun penalty(days: Int): Int {
        val d = days.toLong().coerceAtLeast(0)
        return ((d - 14).coerceIn(0, 7) +
            2 * (d - 21).coerceIn(0, 9) +
            3 * (d - 30).coerceIn(0, 30) +
            4 * (d - 60).coerceAtLeast(0)).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
    }

    fun strength(exercises: Map<String, Int>): Int? {
        val best = exercises.values.sortedDescending().take(3)
        if (best.isEmpty()) return null
        val weights = listOf(5, 3, 2).take(best.size)
        return (best.zip(weights).sumOf { (rp, w) -> rp * w }.toDouble() / weights.sum())
            .roundToInt()
    }

    fun rank(rp: Int?) = rp?.let {
        require(it in 0..2099)
        Triple(it / 300, it % 300 / 100 + 1, if (it == 2099) 100 else it % 100)
    }

    private val pair =
        Regex(
            """^(?:(.+?)\s+)?(\d{1,4}(?:[.,]\d{1,3})?)\s*(?:кг|kg)?\s*[xх×*]\s*(\d{1,4})$""",
            RegexOption.IGNORE_CASE,
        )

    fun parse(text: String): Preview {
        var current = ""
        val rows = mutableListOf<Imported>()
        val skipped = mutableListOf<String>()
        for (line in text.lines().map { it.trim() }.filter { it.isNotBlank() }) {
            val m = pair.matchEntire(line)
            if (m == null) {
                if (line.none { it.isDigit() } && line.any { it.isLetter() })
                    current = line.take(80)
                else {
                    skipped += line
                    current = ""
                }
                continue
            }
            val (label, weight, count) = m.destructured
            if (label.isNotEmpty()) current = label.take(80)
            val lift = Lift(weight.replace(',', '.').toDouble(), count.toInt())
            if (current.isBlank() || lift.reps !in 1..999 || lift.kg > 2000) skipped += line
            else rows += Imported(current, lift)
        }
        return Preview(rows, skipped)
    }
}
