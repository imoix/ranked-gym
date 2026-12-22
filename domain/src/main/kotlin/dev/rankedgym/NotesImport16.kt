package dev.rankedgym

import java.time.LocalDate
import java.util.Locale

enum class NotesIssueReason16 { NO_MOVEMENT, INVALID_LOAD, AMBIGUOUS, INVALID_DATE, MULTIPLE_DATES, TOO_LONG }
data class NotesIssue16(val line:Int,val text:String,val reason:NotesIssueReason16)
data class NotesSet16(val name:String,val load:TypedLoad15,val assumedKg:Boolean,val line:Int)
data class NotesPreview16(
    val sets:List<NotesSet16>,val issues:List<NotesIssue16>,val date:LocalDate?,val dateConflict:Boolean,
)

private val noteDate16 = Regex("""^(?:(?:дата|date)\s*[:=]\s*)?(\d{4}-\d\d-\d\d)$""",RegexOption.IGNORE_CASE)
private val dateLabel16 = Regex("""^(?:дата|date)\s*[:=]""",RegexOption.IGNORE_CASE)
private val dateLooks16 = Regex("""^\d{4}[-/.]\d""")
private val noteStrength16 = Regex(
    """^(?:(.*?)\s+)?(\d{1,5}(?:[.,]\d{1,4})?)\s*(кг|kg|lb|lbs|фунт(?:а|ов)?)?\s*[xх×*]\s*(\d{1,4})$""",
    RegexOption.IGNORE_CASE,
)
private val noteBody16 = Regex(
    """^(?:(.*?)\s+)?(?:bw|bodyweight|свой вес|собственный вес)\s*[xх×*]\s*(\d{1,4})$""",
    RegexOption.IGNORE_CASE,
)
private val noteHold16 = Regex(
    """^(?:(.*?)\s+)?(?:hold|удержание)\s+(\d{1,5})\s*(?:s|sec|с|сек)(?:\.)?$""",
    RegexOption.IGNORE_CASE,
)
private val noteDistance16 = Regex(
    """^(?:(.*?)\s+)?(?:distance|дистанция)\s+(\d{1,7}(?:[.,]\d{1,4})?)\s*(m|km|м|км)$""",
    RegexOption.IGNORE_CASE,
)
private fun String.title16() = trim().removeSuffix(":").trim().takeIf {
    it.length in 1..80 && it.any(Char::isLetter) && it.none { c -> c.isISOControl() || c in "!?;" }
}

/** Parse one diary day, never write. The legacy unmarked kg convention is visible in the preview;
 * uncertain duration/assistance/malformed rows do not become numeric attempts. */
fun parseNotesImport16(text:String,today:LocalDate):NotesPreview16 {
    if(text.length > 120_000) return NotesPreview16(emptyList(),
        listOf(NotesIssue16(0,"",NotesIssueReason16.TOO_LONG)),null,true)
    val sets=mutableListOf<NotesSet16>()
    val issues=mutableListOf<NotesIssue16>()
    var heading:String?=null
    var date:LocalDate?=null
    var dateConflict=false
    for ((i,raw) in text.lineSequence().withIndex()) {
        val n=i+1
        val line=raw.trim()
        if(line.isEmpty()) continue
        fun issue(kind:NotesIssueReason16) { issues+=NotesIssue16(n,line.take(220),kind) }
        if (line.length > 240) { issue(NotesIssueReason16.TOO_LONG);heading=null;continue }
        val d=noteDate16.matchEntire(line)
        if(d != null || dateLabel16.containsMatchIn(line) || dateLooks16.containsMatchIn(line)) {
            val parsed=d?.groups?.get(1)?.value?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
            when {
                parsed == null || parsed.year<1971 || parsed>today -> {
                    dateConflict=true
                    issue(NotesIssueReason16.INVALID_DATE)
                }
                date != null && date != parsed -> { dateConflict=true;issue(NotesIssueReason16.MULTIPLE_DATES) }
                else -> date=parsed
            }
            continue
        }
        val body=noteBody16.matchEntire(line)
        val hold=noteHold16.matchEntire(line)
        val distance=noteDistance16.matchEntire(line)
        val strength=noteStrength16.matchEntire(line)
        val candidate=body ?: hold ?: distance ?: strength
        if(candidate==null) {
            val title=line.title16()
            if(title != null && line.none(Char::isDigit) && line.none { it in ".=+" } && line.split(' ').size<=12)
                heading=title
            else { issue(NotesIssueReason16.AMBIGUOUS);heading=null }
            continue
        }
        val prefix=candidate.groupValues[1]
        val named=if (prefix.isBlank()) heading else prefix.title16()
        if(named==null) { issue(NotesIssueReason16.NO_MOVEMENT);heading=null;continue }
        heading=named
        val ambiguousPrefix = Regex("""(?:assist(?:ed|ance)?|counterweight|помощь|противовес|резинка|\bband\b)\s*$""",RegexOption.IGNORE_CASE)
        if (ambiguousPrefix.containsMatchIn(named)) { issue(NotesIssueReason16.AMBIGUOUS);continue }
        fun decimal(s:String)=s.replace(',','.').toDoubleOrNull()
        val assumed=strength!=null && strength.groupValues[3].isEmpty()
        val load= when {
            body != null -> TypedLoad15(LoadKind15.BODYWEIGHT,reps=body.groupValues[2].toIntOrNull())
            hold != null -> TypedLoad15(LoadKind15.HOLD,seconds=hold.groupValues[2].toIntOrNull())
            distance != null -> TypedLoad15(LoadKind15.DISTANCE,distance=decimal(distance.groupValues[2]),
                distanceUnit=if(distance.groupValues[3].lowercase(Locale.ROOT) in setOf("км","km")) DistanceUnit15.KM else DistanceUnit15.M)
            strength != null -> {
                val kg=strength.groupValues[3].lowercase(Locale.ROOT) in setOf("","kg","кг")
                val amount=decimal(strength.groupValues[2]);val reps=strength.groupValues[4].toIntOrNull()
                if(amount==0.0 && kg) TypedLoad15(LoadKind15.BODYWEIGHT,reps=reps)
                else TypedLoad15(LoadKind15.EXTERNAL,amount,if(kg) MassUnit15.KG else MassUnit15.LB,
                    MassEntry15.EQUIPMENT,reps)
            }
            else -> error("Unreachable note syntax")
        }
        if(runCatching { load.validate() }.isFailure) issue(NotesIssueReason16.INVALID_LOAD)
        else sets+=NotesSet16(named,load,assumed,n)
    }
    return NotesPreview16(sets,issues,date,dateConflict)
}
