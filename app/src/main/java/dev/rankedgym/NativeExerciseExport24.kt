package dev.rankedgym

import android.content.Context
import android.health.connect.HealthConnectManager
import android.health.connect.datatypes.ExerciseSessionRecord
import android.health.connect.datatypes.ExerciseSessionType
import android.health.connect.datatypes.Metadata
import java.time.Instant
import java.time.ZoneOffset
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class NativeExerciseProvider24(context:Context):HealthExerciseProvider24 {
    private val app=context.applicationContext
    private val bridge=NativeHealthProvider24(app)
    override fun access24():ExerciseAccess24 = when{
        bridge.availability()!=HealthAvailability24.AVAILABLE -> ExerciseAccess24.UNAVAILABLE
        HealthKind24.EXERCISE.writePermission !in bridge.grants() -> ExerciseAccess24.PERMISSION
        else -> ExerciseAccess24.READY
    }
    override suspend fun write24(record:ExerciseWrite24){
        val access=access24()
        if(access!=ExerciseAccess24.READY)throw ExerciseWriteFailure24(access)
        val mgr=app.getSystemService(HealthConnectManager::class.java)
            ?: throw ExerciseWriteFailure24(ExerciseAccess24.UNAVAILABLE)
        val meta=Metadata.Builder().setClientRecordId(record.clientId).setClientRecordVersion(record.version)
            .setRecordingMethod(Metadata.RECORDING_METHOD_MANUAL_ENTRY).build()
        val rec=ExerciseSessionRecord.Builder(meta,Instant.ofEpochMilli(record.startMs),Instant.ofEpochMilli(record.endMs),
            ExerciseSessionType.EXERCISE_SESSION_TYPE_OTHER_WORKOUT)
            .setStartZoneOffset(ZoneOffset.ofTotalSeconds(record.startOffset))
            .setEndZoneOffset(ZoneOffset.ofTotalSeconds(record.endOffset)).build()
        try {
            awaitHealth24<android.health.connect.InsertRecordsResponse> { cb -> mgr.insertRecords(listOf(rec),healthExecutor24,cb) }
        } catch(c:CancellationException){throw c}
          catch(e:HealthProviderException24){throw ExerciseWriteFailure24(when(e.failure){
              HealthFailure24.PERMISSION->ExerciseAccess24.PERMISSION
              HealthFailure24.UNAVAILABLE,HealthFailure24.UNSUPPORTED->ExerciseAccess24.UNAVAILABLE
              else->ExerciseAccess24.FAILED
          })}
    }
}
private val exerciseExportMutex24=Mutex()
suspend fun syncExerciseExport24(context:Context,dao:HealthExerciseExportDao24,enabled:()->Boolean):ExerciseSyncResult24 =
    exerciseExportMutex24.withLock {HealthExerciseExport24.synchronize24(dao,NativeExerciseProvider24(context),enabled)}
