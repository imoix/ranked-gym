package dev.rankedgym

import java.time.Duration
import java.time.Instant
import java.time.LocalDate

/** A local projection from a deduplicated provider result; not a diary/backup/AI model. */
data class WakeSleep24(
    val wakeDay:LocalDate,
    val minutes:Double?,
    val sources:List<String>,
    val end:Instant?,
    val refreshedAt:Instant?,
    val estimatedZone:Boolean=false,
)

data class SleepAccess24(
    val linked:Boolean=false,
    val readEnabled:Boolean=false,
    val granted:Boolean=false,
    val useForRecovery:Boolean=false,
) { val canUse:Boolean get()=linked && readEnabled && granted && useForRecovery }

enum class SleepReason24 { MANUAL, OFF, NO_ACCESS, HISTORICAL, MISSING, STALE, INCOMPLETE, HEALTH_CONNECT }

data class SleepProjection24(
    val context:RecoveryContext13,
    val reason:SleepReason24,
    val observedAt:Instant?=null,
    val refreshedAt:Instant?=null,
    val origins:List<String> = emptyList(),
    val estimatedZone:Boolean=false,
)

/** Read-only. Only the selected present-day overlay can use provider data. Never carries yesterday's sleep,
 * alters a manual row, invents a missing duration/adjustment, or feeds Ranks/XP/archive projections.
 * Same-day means the provider's attributed wake day (original end offset), not the UTC start day.
 * The 24h freshness rule is a cache policy, not a clinical threshold. Unknown is distinct from measured zero. */
data class RecoverySleepView24(
    val today:LocalDate,
    val now:Instant,
    val access:SleepAccess24=SleepAccess24(),
    val sleep:WakeSleep24?=null,
) {
    fun project(manual:RecoveryContext13,day:LocalDate):SleepProjection24 {
        val clean=manual.copy(sleepMinutes=manual.sleepMinutes?.takeIf { it in 0..1440 })
        fun manualOnly(reason:SleepReason24)=SleepProjection24(clean,reason)
        if(clean.sleepMinutes!=null) return manualOnly(SleepReason24.MANUAL)
        if(!access.useForRecovery) return manualOnly(SleepReason24.OFF)
        if(!access.canUse) return manualOnly(SleepReason24.NO_ACCESS)
        if(day!=today) return manualOnly(SleepReason24.HISTORICAL)
        val candidate=sleep ?: return manualOnly(SleepReason24.MISSING)
        val end=candidate.end ?: return manualOnly(SleepReason24.INCOMPLETE)
        val refreshed=candidate.refreshedAt ?: return manualOnly(SleepReason24.INCOMPLETE)
        if(day!=candidate.wakeDay || Duration.between(end,now)>Duration.ofDays(1) ||
            Duration.between(refreshed,now)>Duration.ofDays(1))return manualOnly(SleepReason24.STALE)
        if(end>now || refreshed>now || end>refreshed)return manualOnly(SleepReason24.INCOMPLETE)
        val m=candidate.minutes?.takeIf { it.isFinite() && it in 0.0..1440.0 }
            ?: return manualOnly(SleepReason24.INCOMPLETE)
        val sources=candidate.sources.map { it.trim() }.filter { it.isNotEmpty() && it.length<=255 && it.none(Char::isISOControl) }.distinct().sorted()
        if(sources.isEmpty()) return manualOnly(SleepReason24.INCOMPLETE)
        return SleepProjection24(clean.copy(sleepMinutes=Math.round(m).toInt()),SleepReason24.HEALTH_CONNECT,
            end,refreshed,sources,candidate.estimatedZone)
    }
}
