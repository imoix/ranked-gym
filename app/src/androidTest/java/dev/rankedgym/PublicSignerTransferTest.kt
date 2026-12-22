package dev.rankedgym

import android.content.Context
import android.os.Build
import android.os.Bundle
import android.util.Base64
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume.assumeNotNull
import org.junit.Test

/** An explicitly opted-in, disposable emulator fixture; never reads the owner's journal. */
class PublicSignerTransferTest {
    @Test fun syntheticTransferAcrossSigningIdentities() = runBlocking {
        val ins = InstrumentationRegistry.getInstrumentation()
        val args = InstrumentationRegistry.getArguments()
        val mode = args.getString("rgPublicTransfer")
        assumeNotNull(mode)
        require(mode in listOf("export-old-33", "restore-public-34"))
        require(Build.VERSION.SDK_INT == 36 && Build.HARDWARE in setOf("ranchu", "goldfish"))
        val c = ins.targetContext
        require(c.packageName == "dev.rankedgym")
        val installed = c.packageManager.getPackageInfo(c.packageName, 0).longVersionCode
        require(installed == if (mode == "export-old-33") 33L else 34L)
        val stamp = 1767268800000L
        val session = Session(id="public-qa-training", title="Synthetic release test", started=stamp, ended=stamp+1000, diaryZone="UTC")
        val set = Effort(id="public-qa-set", session=session.id, name="Bench press", muscle=Muscle.CHEST, kg=42.0, reps=8, recorded=stamp)
        val food = Entry(id="public-qa-water", day="2026-01-01", water=350, stamped=stamp)
        val profile = ProfileState14(profile=Profile14(name="Synthetic QA"), settings=ProfileSettings14(glassMl=410))
        val original = Archive(created=stamp, sessions=listOf(session), sets=listOf(set), entries=listOf(food), profile14=profile)
        val tag="rg-public-transfer-"+uid()
        val pref=c.getSharedPreferences(tag,Context.MODE_PRIVATE)
        val file=File(c.cacheDir,"$tag.preferences_pb")
        val scope=SupervisorJob()
        val store=ProfileStore14.forTest(file,pref,CoroutineScope(scope+Dispatchers.IO))
        val db=Room.databaseBuilder(c,GymDb::class.java,tag).build()
        val journal=db.journal().apply { profileStore=store }
        try {
            val archive=if (mode=="export-old-33") original else {
                val code=requireNotNull(args.getString("rgPublicSyntheticArchive"))
                require(code.length in 100..12000)
                val bytes=Base64.decode(code,Base64.NO_WRAP)
                assertTrue(runCatching { ArchiveCodec.decrypt(bytes,"wrong-synthetic-password") }.isFailure)
                ArchiveCodec.decrypt(bytes,"fixture-only-password")
            }
            journal.replaceAndFinish26(archive,pref)
            val snapshot=journal.snapshot(pref.portable())
            assertEquals(session.id,snapshot.sessions.single().id)
            assertEquals(session.title,snapshot.sessions.single().title)
            assertEquals(set.id,snapshot.sets.single().id)
            assertEquals(42.0,snapshot.sets.single().kg,0.0)
            assertEquals(8,snapshot.sets.single().reps)
            assertEquals(350,snapshot.entries.single().water)
            assertEquals("Synthetic QA",snapshot.profile14?.profile?.name)
            assertEquals(410,snapshot.profile14?.settings?.glassMl)
            if(mode=="export-old-33"){
                val encoded=ArchiveCodec.encrypt(snapshot,"fixture-only-password")
                val packet=Bundle()
                packet.putString("rg_synthetic_archive_base64",Base64.encodeToString(encoded,Base64.NO_WRAP))
                ins.sendStatus(0,packet)
            } else {
                ins.sendStatus(0,Bundle().apply { putString("rg_public_transfer","synthetic archive restored across signing identities") })
            }
        } finally {
            db.close()
            scope.cancelAndJoin()
            c.deleteDatabase(tag)
            c.deleteSharedPreferences(tag)
            file.delete()
        }
    }
}

