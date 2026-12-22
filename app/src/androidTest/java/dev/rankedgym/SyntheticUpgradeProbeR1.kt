package dev.rankedgym

import android.app.Instrumentation
import android.database.Cursor
import android.database.DatabaseErrorHandler
import android.database.sqlite.SQLiteDatabase
import android.os.Build
import android.os.Bundle
import android.os.Process
import android.os.UserHandle
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.DataOutputStream
import java.io.File
import java.io.OutputStream
import java.security.DigestOutputStream
import java.security.MessageDigest
import org.junit.Assume.assumeNotNull
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Dedicated synthetic beta04 fixture only. Does not launch any activity, construct
 * Room/DataStore, read app PIN/signing material, initialize app records or write a proof file.
 * This test source belongs only to the instrumentation APK, never the customer APK.
 */
@RunWith(AndroidJUnit4::class)
class SyntheticUpgradeProbeR1 {
    @Test
    fun observeRetainedSyntheticFixture() {
        val args=InstrumentationRegistry.getArguments()
        val optIn=args.getString("rgUpgradeProbe")
        assumeNotNull(optIn)
        checkProbeR1(optIn=="synthetic-beta04-owner0-v1","invalid opt-in")
        checkProbeR1(Build.VERSION.SDK_INT==36,"requires Android API 36")
        checkProbeR1(Build.HARDWARE in setOf("ranchu","goldfish") &&
            (Build.PRODUCT.startsWith("sdk_") || Build.PRODUCT.startsWith("aosp_") ||
                Build.PRODUCT.startsWith("google_sdk")), "requires an Android emulator")
        checkProbeR1(Process.myUserHandle()==UserHandle.getUserHandleForUid(0),"requires Android owner 0")
        val expectedDb=args.getString("rgExpectedSqlSha256")
        checkProbeR1(expectedDb==null || SHA_PATTERN_R1.matches(expectedDb),"invalid expected digest")
        val instrumentation=InstrumentationRegistry.getInstrumentation()
        val ctx=instrumentation.targetContext
        checkProbeR1(ctx.packageName=="dev.rankedgym" && ctx.applicationInfo.uid==Process.myUid(),
            "unexpected target process")
        val proof=safeReadR1("could not read the existing synthetic fixture"){
            val appDir=ctx.dataDir.canonicalFile
            checkProbeR1(appDir.path=="/data/user/0/dev.rankedgym" || appDir.path=="/data/data/dev.rankedgym",
                "unexpected target data directory")
            val typed=existingFixtureFileR1(appDir,"files/datastore/ranked_profile14.preferences_pb")
            val prefs=existingFixtureFileR1(appDir,"shared_prefs/profile.xml")
            val typedHash=boundedRawHashR1(typed)
            val prefsHash=boundedRawHashR1(prefs)
            // Establish the exact authorized fixture BEFORE opening the journal, not merely four
            // counts that could coincidentally match a different user's data.
            checkProbeR1(typedHash==TYPED_PROFILE_R1 && prefsHash==SHARED_PROFILE_R1,"fixture fingerprint mismatch")
            val dbFile=existingFixtureFileR1(appDir,"databases/gym.db")
            checkProbeR1(!File(dbFile.path+"-wal").exists() || File(dbFile.path+"-shm").isFile,
                "cannot guarantee a read-only WAL opening")
            val proof=observeDatabaseR1(dbFile)
            checkProbeR1(typedHash==boundedRawHashR1(typed) && prefsHash==boundedRawHashR1(prefs),
                "fixture changed during observation")
            checkProbeR1(expectedDb==null || expectedDb==proof.db,"SQL digest differs from baseline")
            Triple(typedHash,prefsHash,proof)
        }
        instrumentation.sendStatus(2,Bundle().apply {
            putString(Instrumentation.REPORT_KEY_STREAMRESULT,
                "\nRG_UPGRADE_SQL_SHA256=${proof.third.db}\n"+
                "RG_UPGRADE_TYPED_SHA256=${proof.first}\n"+
                "RG_UPGRADE_PREFS_SHA256=${proof.second}\n"+
                "RG_UPGRADE_COUNTS=${proof.third.counts}\n")
        })
    }
}

private const val TYPED_PROFILE_R1="214af7899cd66b2a7dad374f71af948cda1ea3d29103a05872c86b27ef03b677"
private const val SHARED_PROFILE_R1="f8a5b08bc8a506ed2e6795af3f595d9ee9cfba93bfeccfbcafd18a38657b884a"
private val SHA_PATTERN_R1=Regex("[a-f0-9]{64}")
private const val MAX_PROFILE_BYTES_R1=262144
private const val MAX_CELL_CHARS_R1=65536

private class ProbeFailureR1(msg:String):AssertionError("Synthetic upgrade probe: $msg")
private fun checkProbeR1(ok:Boolean,msg:String){if(!ok)throw ProbeFailureR1(msg)}
private inline fun <T> safeReadR1(label:String,read:()->T):T=try{
    read()
}catch(e:ProbeFailureR1){
    throw e
}catch(_:Exception){
    // A provider/decoder exception can include a value or a path. Keep the runner generic.
    throw ProbeFailureR1(label)
}

private fun existingFixtureFileR1(root:File,relative:String):File {
    val expected=File(root,relative)
    val actual=expected.canonicalFile
    checkProbeR1(actual==expected && actual.isFile,"unexpected or missing fixture file")
    return actual
}

private fun boundedRawHashR1(file:File):String {
    val digest=MessageDigest.getInstance("SHA-256")
    val buf=ByteArray(4096)
    var total=0
    file.inputStream().use { source ->
        while(true){
            val n=source.read(buf,0,minOf(buf.size,MAX_PROFILE_BYTES_R1+1-total))
            if(n<0)break
            checkProbeR1(n>0 && n<=MAX_PROFILE_BYTES_R1-total,"fixture file exceeds bound")
            total+=n
            digest.update(buf,0,n)
        }
    }
    checkProbeR1(total>0,"empty fixture file")
    return digest.digest().hexR1()
}

private data class TableR1(val name:String,val expectedRows:Int,val fields:String)
private val TABLES_R1=listOf(
    TableR1("Session",4,"id,title,started,ended,deletedAt,note,repeatId,diaryZone,focus16,touchLock16,wellbeing16,frozenProgram17"),
    TableR1("Effort",9,"id,session,name,muscle,kg,reps,rir,warmup,recorded,note,restSec,rpe,movementId,kind,arms,assisted,techniqueViolation,typedLoadJson,movementRevision,side15,link16Json,complex16Json"),
    TableR1("Entry",1,"id,day,name,kcal,protein,fat,carbs,water,stamped"),
    TableR1("BodyMeasurement14",0,"id,metric,side,day,value,unit,source,method,methodVersion,recordedAtMs,deletedAtMs"),
)
private data class ProbeR1(val db:String,val counts:String)

private fun observeDatabaseR1(file:File):ProbeR1 {
    // The Android default handler can delete a database after corruption. A rejecting
    // handler explicitly avoids that even on an unexpected error in this read-only probe.
    val rejectCorruption=DatabaseErrorHandler { throw ProbeFailureR1("journal corruption reported") }
    return SQLiteDatabase.openDatabase(file.path,null,
        SQLiteDatabase.OPEN_READONLY or SQLiteDatabase.NO_LOCALIZED_COLLATORS,rejectCorruption).use { db->
        checkProbeR1(db.isReadOnly,"journal is not read-only")
        db.beginTransactionReadOnly()
        try {
            val counts=TABLES_R1.map { t ->
                db.rawQuery("SELECT count(*) FROM ${t.name}",null).use {
                    checkProbeR1(it.moveToFirst(),"fixture count missing")
                    it.getLong(0).also { n->checkProbeR1(n==t.expectedRows.toLong(),"fixture row count mismatch") }
                }
            }
            val digest=MessageDigest.getInstance("SHA-256")
            DataOutputStream(DigestOutputStream(OutputStream.nullOutputStream(),digest)).use { framed->
                framed.fieldR1("ranked-gym-synthetic-upgrade-probe-r1")
                TABLES_R1.forEach { t->
                    framed.fieldR1(t.name);framed.fieldR1(t.fields);framed.writeInt(t.expectedRows)
                    db.rawQuery("SELECT ${t.fields} FROM ${t.name} ORDER BY id COLLATE BINARY LIMIT ${t.expectedRows+1}",null).use { rows->
                        var n=0
                        while(rows.moveToNext()){
                            checkProbeR1(++n<=t.expectedRows,"fixture row count changed")
                            repeat(rows.columnCount) { col->framed.valueR1(rows,col) }
                        }
                        checkProbeR1(n==t.expectedRows,"fixture row count changed")
                    }
                }
            }
            ProbeR1(digest.digest().hexR1(),counts.joinToString("|"))
        }finally{
            // End without a commit path; all SELECTs used the same read-only snapshot.
            db.endTransaction()
        }
    }
}

private fun DataOutputStream.fieldR1(s:String){
    checkProbeR1(s.length<=MAX_CELL_CHARS_R1,"fixture cell exceeds bound")
    val bytes=s.toByteArray(Charsets.UTF_8)
    writeInt(bytes.size);write(bytes)
}
private fun DataOutputStream.valueR1(cursor:Cursor,col:Int){
    val type=cursor.getType(col)
    writeByte(type)
    when(type){
        Cursor.FIELD_TYPE_NULL -> Unit
        Cursor.FIELD_TYPE_INTEGER -> writeLong(cursor.getLong(col))
        Cursor.FIELD_TYPE_FLOAT -> writeLong(cursor.getDouble(col).toRawBits())
        Cursor.FIELD_TYPE_STRING -> fieldR1(cursor.getString(col))
        else -> throw ProbeFailureR1("unsupported fixture cell type")
    }
}
private fun ByteArray.hexR1()=joinToString(""){(it.toInt() and 255).toString(16).padStart(2,'0')}
