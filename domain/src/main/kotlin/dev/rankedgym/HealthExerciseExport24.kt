package dev.rankedgym

import java.time.Instant
import java.time.ZoneId
import java.security.MessageDigest
import java.util.concurrent.CancellationException

/** The journal's explicit recording, intentionally without title, notes, profile, sets or biometrics. */
data class ExerciseSource24(val id: String, val started: Long, val ended: Long?, val deletedAt: Long?, val diaryZone: String?)
data class ExerciseWrite24(val clientId: String, val version: Long, val startMs: Long, val endMs: Long,
                           val startOffset: Int, val endOffset: Int)
data class ExerciseTicket24(val sessionId: String, val payload: ExerciseWrite24, val ack: Boolean = false)

enum class ExerciseAccess24 { READY, DISCONNECTED, UNAVAILABLE, PERMISSION, FAILED }
data class ExerciseSyncResult24(val state: ExerciseAccess24, val written: Int, val skipped: Int)

object ExercisePlan24 {
    /** Never expose raw IDs: legacy imports may contain descriptive identifiers. This is not an access token. */
    fun clientId(id: String): String {
        require(id.isNotBlank())
        val hash=MessageDigest.getInstance("SHA-256").digest(id.toByteArray(Charsets.UTF_8))
        val digits="0123456789abcdef"
        return buildString { append("rankedgym.workout.v1."); for(b in hash){val v=b.toInt() and 255; append(digits[v ushr 4]);append(digits[v and 15])} }
    }
    fun reserve(s: ExerciseSource24?, previous: ExerciseTicket24?, nowMs: Long): ExerciseTicket24? {
        val end=s?.ended ?: return null
        if(s.id.isBlank() || s.deletedAt!=null || end<=s.started) return null
        require(previous == null || previous.sessionId == s.id)
        val zone = s.diaryZone?.let { runCatching { ZoneId.of(it) }.getOrNull() } ?: ZoneId.of("UTC")
        val p=ExerciseWrite24(clientId(s.id),previous?.payload?.version ?: 1L,s.started,end,
            zone.rules.getOffset(Instant.ofEpochMilli(s.started)).totalSeconds,zone.rules.getOffset(Instant.ofEpochMilli(end)).totalSeconds)
        if(previous?.payload==p) return previous.takeUnless{it.ack}
        val version = maxOf(1L, nowMs, previous?.payload?.version?.let(Math::incrementExact) ?: 1L)
        return ExerciseTicket24(s.id,p.copy(version=version))
    }
}

interface ExerciseStore24 {
    suspend fun idsAfter24(after: String?, limit: Int): List<String>
    /** Atomically examines the latest journal row; allocates and persists a version before remote I/O. */
    suspend fun reserve24(id: String, nowMs: Long): ExerciseTicket24?
    suspend fun acknowledge24(ticket: ExerciseTicket24)
}
interface HealthExerciseProvider24 {
    fun access24(): ExerciseAccess24
    suspend fun write24(record: ExerciseWrite24)
}
class ExerciseWriteFailure24(val state: ExerciseAccess24): Exception()

object HealthExerciseExport24 {
    suspend fun synchronize24(store: ExerciseStore24, provider: HealthExerciseProvider24,
                              enabled: () -> Boolean, nowMs: () -> Long = System::currentTimeMillis): ExerciseSyncResult24 {
        var written=0; var skipped=0; var last:String?=null
        fun ready() = if (!enabled()) ExerciseAccess24.DISCONNECTED else provider.access24()
        fun result(state:ExerciseAccess24)=ExerciseSyncResult24(state,written,skipped)
        try {
            while (true) {
                val access=ready(); if(access!=ExerciseAccess24.READY)return result(access)
                val ids=store.idsAfter24(last,100); if(ids.isEmpty())return result(ExerciseAccess24.READY)
                for(id in ids){
                    val before=ready(); if(before!=ExerciseAccess24.READY)return result(before)
                    val ticket=store.reserve24(id,nowMs())
                    if(ticket==null){skipped++; continue}
                    val dispatch=ready(); if(dispatch!=ExerciseAccess24.READY)return result(dispatch)
                    provider.write24(ticket.payload)
                    store.acknowledge24(ticket); written++
                }
                last=ids.last()
            }
        } catch(c:CancellationException){throw c}
          catch(e:ExerciseWriteFailure24){return result(e.state)}
          catch(_:SecurityException){return result(ExerciseAccess24.PERMISSION)}
          catch(_:Exception){return result(ExerciseAccess24.FAILED)}
    }
}
