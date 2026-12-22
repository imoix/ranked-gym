package dev.rankedgym

import android.content.SharedPreferences
import androidx.compose.runtime.*
import androidx.core.content.edit
import java.util.Locale
import kotlinx.serialization.*
import kotlinx.serialization.json.Json

val LocalBook = compositionLocalOf { ExerciseBook() }
val LocalJournal = compositionLocalOf<State> { error("Missing journal") }
private val ownCode = Regex("own-([BDSPCWMR])-[0-9a-f-]{36}")
val movementEquipment15 = setOf("B","D","S","P","C","W","M","R")

/** A Room row that predates a stamped revision can still reconstruct its original descriptor. */
fun personalMovement(id: String, name: String, muscle: Muscle): Movement? {
    val gear = ownCode.matchEntire(id)?.groupValues?.get(1) ?: return null
    return Movement(name, name, muscle, emptyMap(), id, gear)
}

@Serializable
data class PersonalMove(
    val name: String,
    val muscle: Muscle,
    val equipment: String,
    val id: String = "own-$equipment-" + uid(),
    val english: String? = null,
    val aliases: Set<String> = emptySet(),
    val factors: Map<Muscle, Double> = emptyMap(),
    val subgroupFactors: Map<String, Double> = emptyMap(),
) {
    fun asMovement() = original().asMovement()
    fun original() = MovementRevision15(id, 0, name, english ?: name, muscle, equipment, aliases,
        factors + (muscle to 1.0), subgroupFactors)
}

/** Immutable description. Its canonical movement ID remains stable even when names or equipment change. */
@Serializable
data class MovementRevision15(
    val movementId: String,
    val number: Int,
    val name: String,
    val en: String,
    val muscle: Muscle,
    val equipment: String,
    val aliases: Set<String> = emptySet(),
    val factors: Map<Muscle, Double> = emptyMap(),
    val subgroupFactors: Map<String, Double> = emptyMap(),
    val createdAtMs: Long = 0,
) {
    fun impact() = MuscleImpact15(muscle, factors + (muscle to 1.0), subgroupFactors)

    fun asMovement() = Movement(name, en, muscle, impact().groups - muscle, movementId, equipment)

    fun validate() {
        require(movementId.isNotBlank() && number >= 0 && createdAtMs >= 0)
        require(validMoveLabel15(name) && validMoveLabel15(en) && equipment in movementEquipment15)
        require(aliases.size <= 32 && aliases.all(::validMoveLabel15))
        require(factors[muscle] == null || factors[muscle] == 1.0)
        impact()
    }

    internal fun labels(): Set<String> = aliases + name + en
}

private fun validMoveLabel15(label: String) =
    label.length in 1..80 && label == label.trim() && label.none(Char::isISOControl)

@Serializable
data class Replacement15(
    val sessionId: String,
    val fromId: String,
    val toId: String,
    val reason: String,
)

@Serializable
data class ExerciseBook(
    val custom: List<PersonalMove> = emptyList(),
    val stars: Set<String> = emptySet(),
    val hidden: Set<String> = emptySet(),
    val day: String? = null,
    val swaps: Map<String, String> = emptyMap(),
    val revisions: List<MovementRevision15> = emptyList(),
    val activeRevisions: Map<String, Int> = emptyMap(),
    val notes: Map<String, String> = emptyMap(),
    val restricted: Set<String> = emptySet(),
    val replacements: List<Replacement15> = emptyList(),
) {
    private fun original(id: String): MovementRevision15? = byCode[id]?.let {
        MovementRevision15(it.id, 0, it.name, it.en, it.muscle, it.equipment,
            builtinAliases15[id].orEmpty(), it.extra + (it.muscle to 1.0))
    } ?: custom.firstOrNull { it.id == id }?.original()

    fun revision(id: String, number: Int? = null): MovementRevision15? {
        val selected = number ?: activeRevisions[id] ?: 0
        return if (selected == 0) original(id)
            else revisions.firstOrNull { it.movementId == id && it.number == selected }
    }

    fun versions(id: String): List<MovementRevision15> =
        listOfNotNull(original(id)) + revisions.filter { it.movementId == id }.sortedBy { it.number }

    val all: List<Movement>
        get() = (catalogue.map { it.id } + custom.map { it.id }).mapNotNull(::resolve)

    fun resolve(id: String): Movement? = revision(id)?.asMovement()

    fun aliases(id: String): Set<String> =
        versions(id).flatMapTo(linkedSetOf()) { it.labels() }

    fun find(idOrName: String): Movement? {
        if (idOrName.isBlank()) return null
        resolve(idOrName)?.let { return it }
        val text = movementText15(idOrName)
        val list = all
        // Before alpha15 a custom name could differ only by ё/е; don't guess if migration finds two.
        val exact = list.firstOrNull { it.name.equals(idOrName.trim(), true) || it.en.equals(idOrName.trim(), true) }
        if (exact != null) return exact
        val exactHistorical = list.filter { m -> aliases(m.id).any { it.equals(idOrName.trim(), true) } }
        if (exactHistorical.size == 1) return exactHistorical.single()
        return list.singleOrNull { m -> aliases(m.id).any { movementText15(it) == text } }
    }

    fun matches(m: Movement, query: String): Boolean {
        val text = movementText15(query)
        return text.isBlank() || (aliases(m.id) + m.muscle.ru + m.muscle.en + m.id).any {
            movementText15(it).contains(text)
        }
    }

    fun labelAvailable(label: String, sameId: String? = null): Boolean {
        if (!validMoveLabel15(label) || resolve(label) != null && label != sameId) return false
        val key = movementText15(label)
        return all.none { it.id != sameId && aliases(it.id).any { old -> movementText15(old) == key } }
    }

    fun writeRevision(candidate: MovementRevision15): ExerciseBook {
        require(original(candidate.movementId) != null)
        require(candidate.labels().all { labelAvailable(it, candidate.movementId) })
        val max = revisions.filter { it.movementId == candidate.movementId }.maxOfOrNull { it.number } ?: 0
        val next = candidate.copy(number = Math.addExact(max, 1)).also(MovementRevision15::validate)
        return copy(revisions = revisions + next, activeRevisions = activeRevisions + (next.movementId to next.number))
    }

    fun useRevision(id: String, number: Int): ExerciseBook {
        require(revision(id, number) != null)
        return copy(activeRevisions = if (number == 0) activeRevisions - id else activeRevisions + (id to number))
    }

    fun visible() = all.filterNot { it.id in hidden }.sortedByDescending { it.id in stars }

    fun repeatNames(session: String, prior: List<Effort>) = prior.map { row ->
        (row.movementId?.let(::resolve) ?: row.movement())?.let { forDay(session, it).name } ?: row.name
    }

    fun lastChoice(session: String): Movement? =
        if (day != session) null else swaps.values.lastOrNull()?.let(::resolve)?.takeUnless { it.id in hidden }

    fun swap(session: String, from: String, to: String, reason: String = ""): ExerciseBook {
        require(from != to && resolve(from)?.muscle == resolve(to)?.muscle && to !in hidden && to !in restricted)
        val why = reason.trim().take(1000)
        return copy(
            day = session,
            swaps = (if (day == session) swaps else emptyMap()) + (from to to),
            replacements = replacements.filterNot { it.sessionId == session && it.fromId == from } +
                Replacement15(session, from, to, why),
        )
    }

    fun forDay(session: String, m: Movement): Movement {
        if (session != day) return m
        return swaps[m.id]?.let(::resolve)?.takeUnless { it.id in hidden || it.id in restricted || it.muscle != m.muscle } ?: m
    }

    fun checkValid() {
        val index = all.associateBy { it.id }
        require(index.size == catalogue.size + custom.size)
        require(custom.map { it.name.lowercase(Locale.ROOT) }.distinct().size == custom.size)
        custom.forEach {
            require(validMoveLabel15(it.name))
            require(exercise(it.name) == null && ownCode.matchEntire(it.id)?.groupValues?.get(1) == it.equipment)
            it.original().validate()
        }
        require(revisions.map { it.movementId to it.number }.distinct().size == revisions.size)
        revisions.forEach { require(it.number > 0 && original(it.movementId) != null); it.validate() }
        require(activeRevisions.all { (id, number) -> number > 0 && revision(id, number) != null })
        require((stars + hidden + restricted + notes.keys).all { it in index })
        require(notes.values.all { it.length <= 1000 })
        swaps.forEach { (from, to) -> require(from != to && from in index && to in index) }
        require(replacements.all {
            it.sessionId.isNotBlank() && it.fromId != it.toId && it.fromId in index &&
                it.toId in index && it.reason.length <= 1000
        })
        require(replacements.map { it.sessionId to it.fromId }.distinct().size == replacements.size)
    }

    fun encode(): String {
        checkValid()
        return Json.encodeToString(this)
    }
}

fun decodeBook(raw: String?) =
    if (raw == null) ExerciseBook()
    else Json.decodeFromString<ExerciseBook>(raw).also { it.checkValid() }

fun SharedPreferences.book() = decodeBook(getString("library", null))

fun SharedPreferences.updateBook(book: ExerciseBook) {
    edit { putString("library", book.encode()) }
}

fun State.progress(m: Movement, book: ExerciseBook = ExerciseBook()): List<Pair<Session, List<Effort>>> {
    val names = (book.aliases(m.id) + m.name).map(::movementText15).toSet()
    val grouped = sets.filter {
        it.movementId == m.id || (it.movementId == null && m.id.startsWith("own-") &&
            it.muscle == m.muscle && movementText15(it.name) in names)
    }.groupBy { it.session }
    return history.mapNotNull { day -> grouped[day.id]?.let { day to it } }
}
