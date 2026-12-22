package dev.rankedgym

import androidx.room.*
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

data class FoodWriteResult20(val applied:Boolean,val mealIds:List<String>)
enum class FoodUndoResult20 { UNDONE, ALREADY_UNDONE, NOT_FOUND, STALE }

/** Authoritative new nutrition tables. The earlier Entry diary remains a separate read source. */
@Dao
abstract class FoodJournal20 {
    @Query("SELECT * FROM FoodShelfRow20 WHERE slot=0")
    protected abstract fun shelfFlow20():Flow<FoodShelfRow20?>

    @Query("SELECT * FROM FoodShelfRow20 WHERE slot=0")
    protected abstract suspend fun readShelf20():FoodShelfRow20?

    @Upsert protected abstract suspend fun upsertShelf20(row:FoodShelfRow20)
    @Query("DELETE FROM FoodShelfRow20") protected abstract suspend fun clearShelf20()

    fun catalogue20():Flow<FoodCatalogueState20> =
        shelfFlow20().map { it?.catalogue() ?: FoodCatalogueState20() }

    suspend fun readCatalogue20():FoodCatalogueState20 = readShelf20()?.catalogue() ?: FoodCatalogueState20()

    private suspend fun writeCatalogue20(value:FoodCatalogueState20) {
        upsertShelf20(FoodShelfRow20(payload=FoodShelfCodec20.encode(value)))
    }

    @Transaction
    open suspend fun putPersonalFood20(value:FoodProduct20):FoodProduct20 {
        require(value.source==FoodSource20.CUSTOM)
        val shelf=readCatalogue20()
        val prior=shelf.custom.firstOrNull { it.key==value.key }
        if(prior!=null && prior.copy(sourceRelease=value.sourceRelease)==value) return prior
        val release=prior?.sourceRelease?.removePrefix("local-")?.toIntOrNull()?.coerceAtLeast(0) ?: 0
        val next=value.copy(sourceRelease="local-"+Math.addExact(release,1))
        writeCatalogue20(shelf.putCustom(next))
        return next
    }

    @Transaction
    open suspend fun putScannedFoodIfMissing21(value: FoodProduct20): FoodProduct20 {
        require(value.source == FoodSource20.CUSTOM)
        require(
            value.sourceId.matches(Regex("gtin-[0-9]{14}")) ||
                value.sourceId.matches(Regex("label-[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}")),
        )
        val shelf = readCatalogue20()
        shelf.custom.firstOrNull { it.key == value.key }?.let { return it }
        val inserted = value.copy(sourceRelease = "local-1")
        writeCatalogue20(shelf.putCustom(inserted))
        return inserted
    }

    @Transaction
    open suspend fun removePersonalFood20(productKey:String) {
        val before=readCatalogue20()
        if(before.custom.none { it.key==productKey }) return
        writeCatalogue20(before.copy(custom=before.custom.filterNot { it.key==productKey },
            favoriteKeys=before.favoriteKeys-productKey,
            recentKeys=before.recentKeys.filterNot { it==productKey }))
    }

    @Transaction
    open suspend fun setFavorite20(productKey:String,active:Boolean) {
        writeCatalogue20(readCatalogue20().setFavorite(productKey,active))
    }

    @Transaction
    open suspend fun rememberFood20(productKey:String) {
        writeCatalogue20(readCatalogue20().rememberUse(productKey))
    }

    @Query("SELECT * FROM FoodMealRow20 ORDER BY day DESC,id")
    protected abstract fun mealRows20():Flow<List<FoodMealRow20>>

    @Query("SELECT * FROM FoodTemplateRow20 ORDER BY id")
    protected abstract fun templateRows20():Flow<List<FoodTemplateRow20>>

    @Query("SELECT * FROM FoodGoalRow20 ORDER BY version,id")
    protected abstract fun goalRows20():Flow<List<FoodGoalRow20>>

    suspend fun mealsForDay20(day:String):List<Meal20> {
        require(validDay20(day))
        return readDayMeals20(day).map(FoodMealRow20::meal)
    }

    suspend fun goalForDay20(day:String):ManualFoodGoal20? {
        require(validDay20(day))
        return foodGoalForDay20(readGoals20().map(FoodGoalRow20::goal),day)
    }

    fun meals20():Flow<List<Meal20>> = mealRows20().map { rows -> rows.map(FoodMealRow20::meal) }
    fun templates20():Flow<List<MealTemplate20>> = templateRows20().map { rows -> rows.map(FoodTemplateRow20::template) }
    fun goals20():Flow<List<ManualFoodGoal20>> = goalRows20().map { rows -> rows.map(FoodGoalRow20::goal) }

    @Query("SELECT * FROM FoodMealRow20 ORDER BY day DESC,id")
    protected abstract suspend fun readMeals20():List<FoodMealRow20>
    @Query("SELECT * FROM FoodMealRow20 WHERE day=:day ORDER BY id")
    protected abstract suspend fun readDayMeals20(day:String):List<FoodMealRow20>
    @Query("SELECT * FROM FoodMealRow20 WHERE id=:id")
    protected abstract suspend fun readMeal20(id:String):FoodMealRow20?
    @Query("SELECT * FROM FoodTemplateRow20 WHERE id=:id")
    protected abstract suspend fun readTemplate20(id:String):FoodTemplateRow20?
    @Query("SELECT * FROM FoodTemplateRow20 ORDER BY id")
    protected abstract suspend fun readTemplates20():List<FoodTemplateRow20>
    @Query("SELECT * FROM FoodGoalRow20 ORDER BY version,id")
    protected abstract suspend fun readGoals20():List<FoodGoalRow20>
    @Query("SELECT * FROM FoodGoalRow20 WHERE id=:id")
    protected abstract suspend fun readGoal20(id:String):FoodGoalRow20?
    @Query("SELECT COALESCE(MAX(version),0) FROM FoodGoalRow20")
    protected abstract suspend fun lastGoalVersion20():Int
    @Query("SELECT * FROM FoodOperation20 WHERE id=:id")
    protected abstract suspend fun readOperation20(id:String):FoodOperation20?
    @Query("SELECT * FROM FoodOperation20 ORDER BY changedAtMs,id")
    protected abstract suspend fun readOperations20():List<FoodOperation20>

    @Upsert protected abstract suspend fun upsertMeal20(row:FoodMealRow20)
    @Upsert protected abstract suspend fun upsertTemplate20(row:FoodTemplateRow20)
    @Insert protected abstract suspend fun insertGoal20(row:FoodGoalRow20)
    @Insert protected abstract suspend fun insertOperation20(row:FoodOperation20)
    @Update protected abstract suspend fun updateOperation20(row:FoodOperation20)

    @Query("DELETE FROM FoodTemplateRow20 WHERE id=:id")
    abstract suspend fun removeTemplate20(id:String):Int

    @Query("DELETE FROM FoodMealRow20") protected abstract suspend fun clearMeals20()
    @Query("DELETE FROM FoodTemplateRow20") protected abstract suspend fun clearTemplates20()
    @Query("DELETE FROM FoodGoalRow20") protected abstract suspend fun clearGoals20()
    @Query("DELETE FROM FoodOperation20") protected abstract suspend fun clearOperations20()

    suspend fun saveTemplate20(value:MealTemplate20) { upsertTemplate20(FoodTemplateRow20.from(value)) }

    @Transaction
    open suspend fun saveGoal20(value:ManualFoodGoal20):ManualFoodGoal20 {
        value.validate()
        val prior=readGoal20(value.id)?.goal()
        if(prior!=null) {
            require(prior.copy(version=value.version)==value) { "Goal ID already used for a different value" }
            return prior
        }
        val saved=value.copy(version=Math.addExact(lastGoalVersion20(),1))
        insertGoal20(FoodGoalRow20.from(saved))
        return saved
    }

    private suspend fun already20(operationId:String,action:String):FoodWriteResult20? {
        require(validFoodId20(operationId))
        val prior=readOperation20(operationId) ?: return null
        require(prior.action==action) { "Operation ID already used for a different action" }
        return FoodWriteResult20(false,prior.mutation().afterRevision.keys.toList())
    }

    private suspend fun commit20(op:String,action:String,at:Long,before:List<Meal20>,after:List<Meal20>):FoodWriteResult20 {
        if(after.isEmpty()) return FoodWriteResult20(false,emptyList())
        val operation=FoodOperation20.make(op,action,at,before,after)
        after.forEach { upsertMeal20(FoodMealRow20.from(it)) }
        insertOperation20(operation)
        return FoodWriteResult20(true,after.map { it.id })
    }

    @Transaction
    open suspend fun saveMeal20(value:Meal20,operationId:String,nowMs:Long=now()):FoodWriteResult20 {
        val safe=value.copy(portions=value.portions.toList()).validate()
        val action="save:"+safe.id
        already20(operationId,action)?.let { return it }
        val prior=readMeal20(safe.id)?.meal()
        if(prior!=null && (safe.revision!=prior.revision || prior.deletedAtMs!=null))
            return FoodWriteResult20(false,listOf(safe.id))
        require(safe.deletedAtMs==null)
        val next=safe.copy(createdAtMs=prior?.createdAtMs ?: safe.createdAtMs,
            revision=prior?.let { Math.addExact(it.revision,1) } ?: 0)
        return commit20(operationId,action,nowMs,listOfNotNull(prior),listOf(next))
    }

    @Transaction
    open suspend fun moveMeal20(id:String,targetDay:String,operationId:String,nowMs:Long=now()):FoodWriteResult20 {
        require(validDay20(targetDay))
        val action="move:"+id+":"+targetDay
        already20(operationId,action)?.let { return it }
        val prior=readMeal20(id)?.meal()?.takeIf { it.deletedAtMs==null && it.day!=targetDay }
            ?: return FoodWriteResult20(false,emptyList())
        return commit20(operationId,action,nowMs,listOf(prior),
            listOf(prior.copy(day=targetDay,revision=Math.addExact(prior.revision,1))))
    }

    @Transaction
    open suspend fun trashMeal20(id:String,operationId:String,nowMs:Long=now()):FoodWriteResult20 {
        val action="trash:"+id
        already20(operationId,action)?.let { return it }
        val prior=readMeal20(id)?.meal()?.takeIf { it.deletedAtMs==null }
            ?: return FoodWriteResult20(false,emptyList())
        return commit20(operationId,action,nowMs,listOf(prior),
            listOf(prior.copy(deletedAtMs=nowMs,revision=Math.addExact(prior.revision,1))))
    }

    @Transaction
    open suspend fun copyMeal20(id:String,targetDay:String,operationId:String,nowMs:Long=now()):FoodWriteResult20 {
        require(validDay20(targetDay))
        val action="copy:"+id+":"+targetDay
        already20(operationId,action)?.let { return it }
        val from=readMeal20(id)?.meal()?.takeIf { it.deletedAtMs==null }
            ?: return FoodWriteResult20(false,emptyList())
        val next=Meal20(day=targetDay,category=from.category,portions=from.portions.map { it.copy(id=foodId20()) },
            createdAtMs=nowMs)
        return commit20(operationId,action,nowMs,emptyList(),listOf(next))
    }

    @Transaction
    open suspend fun copyDay20(sourceDay:String,targetDay:String,operationId:String,nowMs:Long=now(),
        additionalManual:List<MealPortionSnapshot20> = emptyList(),manualCategory:String="Manual"):FoodWriteResult20 {
        require(validDay20(sourceDay)&&validDay20(targetDay)&&sourceDay!=targetDay)
        require(additionalManual.size<=100 && additionalManual.all { it.source=="MANUAL" })
        val action="copyday:"+sourceDay+":"+targetDay
        already20(operationId,action)?.let { return it }
        val next=readDayMeals20(sourceDay).map(FoodMealRow20::meal).filter { it.deletedAtMs==null }
            .map { Meal20(day=targetDay,category=it.category,portions=it.portions.map { p -> p.copy(id=foodId20()) },
                createdAtMs=nowMs) } + if(additionalManual.isEmpty()) emptyList() else listOf(
            Meal20(day=targetDay,category=manualCategory,portions=additionalManual.map { it.copy(id=foodId20()) },
                createdAtMs=nowMs))
        return commit20(operationId,action,nowMs,emptyList(),next)
    }

    @Transaction
    open suspend fun applyTemplate20(id:String,day:String,operationId:String,nowMs:Long=now()):FoodWriteResult20 {
        require(validDay20(day))
        val action="template:"+id+":"+day
        already20(operationId,action)?.let { return it }
        val from=readTemplate20(id)?.template() ?: return FoodWriteResult20(false,emptyList())
        val next=Meal20(day=day,category=from.category,portions=from.portions.map { it.copy(id=foodId20()) },createdAtMs=nowMs)
        return commit20(operationId,action,nowMs,emptyList(),listOf(next))
    }

    @Transaction
    open suspend fun undoFood20(operationId:String,nowMs:Long=now()):FoodUndoResult20 {
        val op=readOperation20(operationId) ?: return FoodUndoResult20.NOT_FOUND
        if(op.undoneAtMs!=null) return FoodUndoResult20.ALREADY_UNDONE
        require(nowMs in op.changedAtMs..LAST_FOOD_INSTANT20)
        val change=op.mutation()
        val before=change.before.associateBy { it.id }
        val edits=change.afterRevision.map { (id,rev) ->
            val saved=readMeal20(id)?.meal() ?: return FoodUndoResult20.STALE
            if(saved.revision!=rev) return FoodUndoResult20.STALE
            val version=Math.addExact(saved.revision,1)
            before[id]?.copy(revision=version) ?: saved.copy(deletedAtMs=nowMs,revision=version)
        }
        edits.forEach { upsertMeal20(FoodMealRow20.from(it)) }
        updateOperation20(op.copy(undoneAtMs=nowMs))
        return FoodUndoResult20.UNDONE
    }

    @Transaction
    open suspend fun snapshotFood20():FoodArchive20 =
        FoodArchive20(readMeals20().map(FoodMealRow20::meal),readTemplates20().map(FoodTemplateRow20::template),
            readGoals20().map(FoodGoalRow20::goal),readOperations20(),readShelf20()?.catalogue()?.let(FoodShelf20::from))

    @Transaction
    open suspend fun replaceFood20(archive:FoodArchive20) {
        archive.validate()
        clearOperations20();clearMeals20();clearTemplates20();clearGoals20();clearShelf20()
        archive.catalogue?.state()?.let { writeCatalogue20(it) }
        archive.meals.forEach { upsertMeal20(FoodMealRow20.from(it)) }
        archive.templates.forEach { upsertTemplate20(FoodTemplateRow20.from(it)) }
        archive.goals.forEach { insertGoal20(FoodGoalRow20.from(it)) }
        archive.operations.forEach { insertOperation20(it) }
    }
}
