package dev.rankedgym

data class TemplateSlot17(val movementId: String, val sets: Int, val reps: Int)
data class TemplateDay17(val ru:String,val en:String,val items:List<TemplateSlot17>)
data class ProgramTemplate17(val id:String,val ru:String,val en:String,val days:List<TemplateDay17>)
data class ProgramDayDraft17(val id:String,val title:String,val slots:List<ProgramSlot17>)
data class TemplateDraft17(
    val plan:ProgramSnapshot17?,val omitted:Set<String>,val emptyDayNames:List<String>,
    val editableDays:List<ProgramDayDraft17>,
)
fun completeTemplate17(programId:String,title:String,edited:List<ProgramDayDraft17>):ProgramSnapshot17? =
    runCatching { ProgramSnapshot17(programId,1,title,edited.map { ProgramDay17(it.id,it.title,it.slots) }) }.getOrNull()

object ProgramTemplates17 {
    private fun e(number:Int,sets:Int,reps:Int)=TemplateSlot17("rg"+number.toString().padStart(3,'0'),sets,reps)
    private fun d(ru:String,en:String,vararg exercise:TemplateSlot17)=TemplateDay17(ru,en,exercise.toList())
    val all:List<ProgramTemplate17> = listOf(
        ProgramTemplate17("full-body","Всё тело","Full Body",listOf(
            d("Всё тело A","Full Body A",e(29,3,8),e(1,3,8),e(21,3,10),e(34,2,10)),
            d("Всё тело B","Full Body B",e(30,3,10),e(9,3,8),e(19,3,10),e(28,2,12)))),
        ProgramTemplate17("upper-lower","Верх / низ","Upper/Lower",listOf(
            d("Верх","Upper",e(1,3,8),e(20,3,8),e(7,2,12),e(14,2,12)),
            d("Низ","Lower",e(29,3,8),e(33,3,8),e(192,2,12),e(36,2,12)))),
        ProgramTemplate17("ppl","Жим / тяга / ноги","PPL",listOf(
            d("Жим","Push",e(1,3,8),e(6,3,8),e(10,2,12)),d("Тяга","Pull",e(19,3,8),e(21,3,8),e(15,2,10)),
            d("Ноги","Legs",e(29,3,8),e(34,3,10),e(36,2,12)))),
        ProgramTemplate17("bro-split","Сплит по мышцам","Bro Split",listOf(
            d("Грудь","Chest",e(1,3,8),e(2,3,10),e(4,2,12)),d("Спина","Back",e(20,3,8),e(19,3,10)),
            d("Плечи","Shoulders",e(6,3,8),e(7,3,12),e(8,2,12)),d("Ноги","Legs",e(30,3,10),e(34,3,10)),
            d("Руки","Arms",e(14,3,10),e(10,3,10),e(15,2,12)))),
        ProgramTemplate17("arnold","Арнольд-сплит","Arnold Split",listOf(
            d("Грудь и спина","Chest & Back",e(1,3,8),e(20,3,8),e(4,2,12),e(19,2,10)),
            d("Плечи и руки","Shoulders & Arms",e(9,3,8),e(7,3,12),e(14,2,10),e(10,2,10)),
            d("Ноги","Legs",e(29,3,8),e(33,3,8),e(36,2,12)))),
        ProgramTemplate17("five-by-five","Пять по пять","5×5",listOf(
            d("Пять по пять A","5×5 A",e(29,5,5),e(1,5,5),e(20,5,5)),
            d("Пять по пять B","5×5 B",e(29,5,5),e(9,5,5),e(22,1,5)))),
        ProgramTemplate17("five-three-one","Волна 5 / 3 / 1","5/3/1-style",listOf(
            d("Фаза 5","5 phase",e(1,3,5),e(21,2,10)),
            d("Фаза 3","3 phase",e(1,3,3),e(21,2,10)),
            d("Фаза 1","1 phase",e(1,3,1),e(21,2,10)))),
        ProgramTemplate17("powerbuilding","Пауэрбилдинг","Powerbuilding",listOf(
            d("Сила и объём — верх","Strength & Volume Upper",e(1,4,5),e(20,3,6),e(2,3,10),e(7,2,12)),
            d("Сила и объём — низ","Strength & Volume Lower",e(29,4,5),e(33,3,6),e(31,3,10),e(34,2,12)))),
        ProgramTemplate17("bodybuilding","Бодибилдинг","Bodybuilding",listOf(
            d("Верх, объём","Upper Volume",e(2,3,10),e(5,3,12),e(19,3,10),e(7,3,15),e(14,2,15)),
            d("Низ, объём","Lower Volume",e(30,3,12),e(31,3,15),e(191,3,12),e(37,3,15)))),
        ProgramTemplate17("powerlifting","Пауэрлифтинг","Powerlifting",listOf(
            d("Присед","Squat",e(29,4,4),e(33,2,8)),
            d("Жим","Bench",e(1,4,4),e(20,3,6)),
            d("Тяга","Deadlift",e(22,3,4),e(30,2,8)))),
        ProgramTemplate17("home","Дом","Home",listOf(
            d("Дом A","Home A",e(3,3,8),e(184,3,10),e(141,2,8)),
            d("Дом B","Home B",e(27,3,8),e(186,3,10),e(28,2,12),e(198,2,12)))),
        ProgramTemplate17("specialization","Акцент на спину","Back Specialization",listOf(
            d("Спина A","Back A",e(19,4,8),e(20,3,8),e(8,3,12)),
            d("Спина B","Back B",e(21,4,10),e(130,3,10),e(15,2,12)))),
        ProgramTemplate17("custom","Своя программа","Custom",listOf(d("Новый день","New day"))),
    )

    /** Editable draft only. An excluded or unavailable movement is never proposed; a now-empty
     * day stays visible as incomplete instead of replacing it with an invented plan. */
    fun open(id:String,programId:String,english:Boolean,excluded:Set<String> = emptySet(),
        resolveTitle:(String)->String?):TemplateDraft17 {
        val t=all.single { it.id==id }
        val omitted=linkedSetOf<String>()
        val prepared=t.days.mapIndexed { n,d ->
            val dayId="$programId:d${n+1}"
            val slots=d.items.mapIndexedNotNull item@{ i,ex ->
                val title=if(ex.movementId in excluded) null else resolveTitle(ex.movementId)
                if(title==null) {
                    omitted+=ex.movementId
                    return@item null
                }
                val slotId="$dayId:m${i+1}"
                ProgramSlot17(slotId,ex.movementId,title,List(ex.sets) { j -> ProgramStep17("$slotId:s${j+1}",SetGoal(ex.reps)) })
            }
            val title=if(english) d.en else d.ru
            ProgramDayDraft17(dayId,title,slots)
        }
        val empty=prepared.filter { it.slots.isEmpty() }.map { it.title }
        return TemplateDraft17(completeTemplate17(programId,if(english)t.en else t.ru,prepared),omitted,empty,prepared)
    }
}
