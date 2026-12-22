package dev.rankedgym

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

/** Synthetic only: never opens gym.db or shared preferences. Each case receives its own database.
 * Direct = the current production Room builder opens the saved source; chain = explicitly execute
 * and durably close the real adjacent migration at every hop, then open with production Room.
 * This is NOT the older APK's UI, restore engine, or signer/install test. */
class Beta01SchemaMatrixTest {
    private val ins get()=InstrumentationRegistry.getInstrumentation()
    private val ctx:Context get()=ins.targetContext
    private val prefix="dev.rankedgym.GymDb/"
    private val stamp=1_730_721_600_000L
    private val sourceVersions get()=ins.context.assets.list(prefix.removeSuffix("/")).orEmpty()
        .mapNotNull { it.removeSuffix(".json").toIntOrNull() }.sorted()
    private fun schema(v:Int)=ins.context.assets.open(prefix+v+".json").bufferedReader().use { JSONObject(it.readText()).getJSONObject("database") }
    private fun entities(x:JSONObject)=(0 until x.getJSONArray("entities").length()).map { x.getJSONArray("entities").getJSONObject(it) }
    private fun fields(entity:JSONObject)=(0 until entity.getJSONArray("fields").length()).map { entity.getJSONArray("fields").getJSONObject(it).getString("columnName") }.toSet()
    private fun seed(name:String,v:Int) {
        val x=schema(v)
        ctx.openOrCreateDatabase(name,Context.MODE_PRIVATE,null).use { db ->
            db.beginTransaction()
            try {
                for(e in entities(x)) {
                    val table=e.getString("tableName")
                    fun sql(raw:String)=raw.replace("${'$'}{TABLE_NAME}",table)
                    db.execSQL(sql(e.getString("createSql")))
                    val indices=e.optJSONArray("indices") ?: continue
                    for(i in 0 until indices.length()) db.execSQL(sql(indices.getJSONObject(i).getString("createSql")))
                }
                val views=x.optJSONArray("views")
                if(views!=null) for(i in 0 until views.length()) {
                    val view=views.getJSONObject(i);db.execSQL(view.getString("createSql").replace("${'$'}{VIEW_NAME}",view.getString("viewName")))
                }
                val setup=x.getJSONArray("setupQueries");for(i in 0 until setup.length()) db.execSQL(setup.getString(i))
                val tables=entities(x).associateBy { it.getString("tableName") }
                fun insert(table:String,values:Map<String,Any>) {
                    val data=values.filterKeys { it in fields(tables.getValue(table)) }
                    val names=data.keys.joinToString(",") { "`"+it+"`" }
                    db.execSQL("INSERT INTO `$table` ($names) VALUES ("+data.keys.joinToString(","){"?"}+")",data.values.toTypedArray())
                }
                insert("Session",mapOf("id" to "qa-b01-session","title" to "QA Pull","started" to stamp,"ended" to stamp+90_000L,"note" to "QA заметка"))
                insert("Effort",mapOf("id" to "qa-b01-set","session" to "qa-b01-session","name" to "Bench press","muscle" to "CHEST","kg" to 67.5,"reps" to 8,"rir" to 2,"warmup" to 0,"recorded" to stamp+30_000L,"note" to "QA set","kind" to "WORK","movementId" to "rg001"))
                insert("Entry",mapOf("id" to "qa-b01-food","day" to "2024-11-04","name" to "QA meal","kcal" to 250,"protein" to 10.5,"fat" to 5.25,"carbs" to 28.0,"water" to 200,"stamped" to stamp))
                if("LocalSnapshot" in tables) insert("LocalSnapshot",mapOf("slot" to "rollback","content" to byteArrayOf(17,31,93)))
                db.version=v;db.setTransactionSuccessful()
            } finally { db.endTransaction() }
        }
    }
    private fun hop(name:String,from:Int,to:Int) {
        val expected=schema(to)
        val helper=FrameworkSQLiteOpenHelperFactory().create(SupportSQLiteOpenHelper.Configuration.builder(ctx).name(name)
            .callback(object:SupportSQLiteOpenHelper.Callback(to) {
                override fun onCreate(db:SupportSQLiteDatabase){error("No synthetic source DB")}
                override fun onUpgrade(db:SupportSQLiteDatabase,oldVersion:Int,newVersion:Int) {
                    assertEquals(from,oldVersion);assertEquals(to,newVersion)
                    val m=GymDb.allMigrations().single { it.startVersion==oldVersion && it.endVersion==newVersion }
                    m.migrate(db)
                    // Validate the intermediate column sets before marking the historical identity.
                    for(e in entities(expected)) {
                        val table=e.getString("tableName")
                        val actual=db.query("PRAGMA table_info(`$table`)").use { cur ->
                            buildSet { while(cur.moveToNext()) add(cur.getString(cur.getColumnIndexOrThrow("name"))) }
                        }
                        assertEquals("schema $to table $table",fields(e),actual)
                    }
                    val setup=expected.getJSONArray("setupQueries");for(i in 0 until setup.length())db.execSQL(setup.getString(i))
                }
            }).build())
        try { assertEquals(to,helper.writableDatabase.version) } finally { helper.close() }
    }
    private suspend fun assertFinal(name:String,from:Int) {
        val db=Room.databaseBuilder(ctx,GymDb::class.java,name).addMigrations(*GymDb.allMigrations()).build()
        val oldTables=entities(schema(from)).associateBy { it.getString("tableName") }
        try {
            val j=db.journal();val s=j.readSessions().single();val e=j.readSets().single();val f=j.readEntries().single()
            assertEquals("qa-b01-session",s.id);assertEquals("QA Pull",s.title); assertEquals(stamp,s.started);assertEquals(stamp+90_000L,s.ended)
            assertEquals(if("note" in fields(oldTables.getValue("Session")))"QA заметка" else null,s.note)
            assertEquals("qa-b01-set",e.id);assertEquals(s.id,e.session);assertEquals(67.5,e.kg,0.0);assertEquals(8,e.reps)
            assertEquals(2,e.rir);assertFalse(e.warmup);assertEquals(stamp+30_000L,e.recorded)
            assertEquals(if("note" in fields(oldTables.getValue("Effort")))"QA set" else null,e.note)
            assertEquals(Entry("qa-b01-food","2024-11-04","QA meal",250,10.5,5.25,28.0,200,stamp),f)
            if("LocalSnapshot" in oldTables) assertArrayEquals(byteArrayOf(17,31,93),j.slot("rollback"))
            db.openHelper.readableDatabase.query("PRAGMA foreign_key_check").use { assertFalse(it.moveToFirst()) }
            db.openHelper.readableDatabase.query("PRAGMA integrity_check").use { assertTrue(it.moveToFirst());assertEquals("ok",it.getString(0)) }
        } finally {db.close()}
    }
    private fun runMatrix(chain:Boolean)=runBlocking<Unit> {
        val versions=sourceVersions
        require(versions.isNotEmpty() && versions==(1..versions.last()).toList()){"Missing exported Room schemas"}
        val actual=GymDb.allMigrations().maxOf { it.endVersion }
        assertEquals("Current schema must be exported",actual,versions.last())
        for(v in versions) {
            val name="qa-beta01-"+java.util.UUID.randomUUID()
            try {seed(name,v); if(chain) for(next in v+1..actual) hop(name,next-1,next)
                assertFinal(name,v);assertFinal(name,v)
            } catch(e:Exception) {throw AssertionError("source=$v destination=$actual adjacent=$chain",e)}
            finally {ctx.deleteDatabase(name)}
        }
    }
    @Test fun directFromEveryExportedSchema()=runMatrix(false)
    @Test fun closeReopenEveryProductionMigrationFromEveryExportedSchema()=runMatrix(true)
}
