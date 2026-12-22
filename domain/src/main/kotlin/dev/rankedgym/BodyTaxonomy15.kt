package dev.rankedgym

import java.util.Locale

enum class TrainingSide15 { UNSPECIFIED, LEFT, RIGHT, BOTH }

data class MuscleGroup15(val id: String, val muscle: Muscle, val ru: String, val en: String)
data class MuscleSubgroup15(val id: String, val group: Muscle, val ru: String, val en: String)
data class AnatomyObject15(
    val id: String, val meshName: String, val group: Muscle, val subgroupIds: Set<String>, val side: TrainingSide15,
)

/** Gameplay group IDs, named regions, and asset object IDs are independent.
 * The object catalogue is an allowlist for the current Ecorche asset, not a fuzzy scoring lookup.
 * One unsplit asset mesh may cover multiple named regions without inventing geometry or load.
 */
object BodyTaxonomy15 {
    private val groupKeys = linkedMapOf(
        Muscle.CHEST to "chest",
        Muscle.SHOULDERS to "shoulders",
        Muscle.BICEPS to "biceps",
        Muscle.BRACHIALIS to "brachialis",
        Muscle.TRICEPS to "triceps",
        Muscle.FOREARMS to "forearms",
        Muscle.TRAPS to "traps",
        Muscle.LATS to "lats",
        Muscle.BACK to "back",
        Muscle.LOWER to "lower",
        Muscle.ABS to "abs",
        Muscle.OBLIQUES to "obliques",
        Muscle.SERRATUS to "serratus",
        Muscle.GLUTES to "glutes",
        Muscle.QUADS to "quads",
        Muscle.HAMS to "hams",
        Muscle.ADDUCTORS to "adductors",
        Muscle.CALVES to "calves",
        Muscle.SHINS to "shins",
        Muscle.NECK to "neck",
    )
    val groups: List<MuscleGroup15> = groupKeys.map { (m,key) -> MuscleGroup15("grp:$key",m,m.ru,m.en) }
    private val groupById = groups.associateBy { it.id }
    fun group(id: String): MuscleGroup15? = groupById[id]
    fun group(muscle: Muscle): MuscleGroup15 = groupById.getValue("grp:" + groupKeys.getValue(muscle))

    private fun regions(g: Muscle, vararg definitions: String) = definitions.map { raw ->
        val (key,ru,en) = raw.split('|')
        MuscleSubgroup15("sg:" + groupKeys.getValue(g) + "." + key, g, ru, en)
    }

    private val index: Map<String, MuscleSubgroup15> = listOf(
        regions(Muscle.CHEST,"upper|Верх груди|Upper chest","middle|Середина груди|Mid chest","lower|Низ груди|Lower chest","minor|Малая грудная|Pectoralis minor"),
        regions(Muscle.SHOULDERS,"front|Передняя дельта|Front deltoid","middle|Средняя дельта|Middle deltoid","rear|Задняя дельта|Rear deltoid"),
        regions(Muscle.BICEPS,"long|Длинная головка|Long head","short|Короткая головка|Short head"),
        regions(Muscle.BRACHIALIS,"main|Плечевая мышца|Brachialis"),
        regions(Muscle.TRICEPS,"long|Длинная головка|Long head","lateral|Латеральная головка|Lateral head","medial|Медиальная головка|Medial head"),
        regions(Muscle.FOREARMS,"flexors|Сгибатели|Flexors","extensors|Разгибатели|Extensors","brachioradialis|Плечелучевая мышца|Brachioradialis","rotators|Ротаторы предплечья|Forearm rotators"),
        regions(Muscle.TRAPS,"upper|Верх трапеции|Upper trapezius","middle|Середина трапеции|Middle trapezius","lower|Низ трапеции|Lower trapezius"),
        regions(Muscle.LATS,"upper|Верхняя зона широчайшей|Upper lat region","lower|Нижняя зона широчайшей|Lower lat region","teres_major|Большая круглая|Teres major"),
        regions(Muscle.BACK,"rhomboids|Ромбовидные|Rhomboids","infraspinatus|Подостная|Infraspinatus","teres_minor|Малая круглая|Teres minor","supraspinatus|Надостная|Supraspinatus","subscapularis|Подлопаточная|Subscapularis"),
        regions(Muscle.LOWER,"erectors|Разгибатели позвоночника|Spinal erectors","multifidus|Многораздельные|Multifidus","quadratus|Квадратная мышца поясницы|Quadratus lumborum"),
        regions(Muscle.ABS,"upper|Верхняя зона пресса|Upper abdominal region","lower|Нижняя зона пресса|Lower abdominal region"),
        regions(Muscle.OBLIQUES,"external|Наружные косые|External obliques","internal|Внутренние косые|Internal obliques","transverse|Поперечная мышца живота|Transversus abdominis"),
        regions(Muscle.SERRATUS,"anterior|Передняя зубчатая|Serratus anterior"),
        regions(Muscle.GLUTES,"maximus|Большая ягодичная|Gluteus maximus","medius|Средняя ягодичная|Gluteus medius","minimus|Малая ягодичная|Gluteus minimus"),
        regions(Muscle.QUADS,"rectus|Прямая мышца бедра|Rectus femoris","lateralis|Латеральная широкая|Vastus lateralis","medialis|Медиальная широкая|Vastus medialis","intermedius|Промежуточная широкая|Vastus intermedius"),
        regions(Muscle.HAMS,"biceps_femoris|Двуглавая мышца бедра|Biceps femoris","semitendinosus|Полусухожильная|Semitendinosus","semimembranosus|Полуперепончатая|Semimembranosus"),
        regions(Muscle.ADDUCTORS,"main|Приводящие мышцы|Adductors","gracilis|Тонкая мышца|Gracilis","pectineus|Гребенчатая мышца|Pectineus"),
        regions(Muscle.CALVES,"gastroc|Икроножная мышца|Gastrocnemius","soleus|Камбаловидная|Soleus"),
        regions(Muscle.SHINS,"tibialis|Передняя большеберцовая|Tibialis anterior","extensors|Разгибатели пальцев|Toe extensors"),
        regions(Muscle.NECK,"scm|Грудино-ключично-сосцевидная|Sternocleidomastoid","scalene|Лестничные|Scalenes","posterior|Задняя группа шеи|Posterior neck","hyoid|Подъязычные|Hyoid muscles"),
    ).flatten().associateBy { it.id }
    private val perGroup = index.values.groupBy { it.group }
    fun subgroups(group: Muscle): List<MuscleSubgroup15> = perGroup[group].orEmpty()
    fun subgroup(id: String): MuscleSubgroup15? = index[id]

    private fun normalized(name:String):String = name.trim().lowercase(Locale.ROOT).replace(Regex("\\s+")," ")
    private val meshIndex: Map<String,AnatomyObject15> = buildMap {
        fun both(keys: String, vararg patterns: String) {
            val ids = keys.split(',').map { "sg:" + it }.toSet()
            val groups = ids.map { index.getValue(it).group }.distinct()
            require(groups.size==1)
            val group=groups.single()
            for (side in listOf(TrainingSide15.LEFT,TrainingSide15.RIGHT)) for (pattern in patterns) {
                val label=pattern.replace("{s}",side.name.lowercase(Locale.ROOT))
                val name=normalized(label)
                val key="obj:ecorche:" + name.replace(Regex("[^a-z0-9]+"),"-").trim('-')
                require(put(name,AnatomyObject15(key,label,group,ids,side))==null)
            }
        }
        both("chest.upper","Clavicular part of {s} pectoralis major")
        both("chest.middle","Sternocostal part of {s} pectoralis major")
        both("chest.lower","Abdominal part of {s} pectoralis major")
        both("chest.minor","{s} pectoralis minor")
        both("shoulders.front","Clavicular part of {s} deltoid")
        both("shoulders.middle","Acromial part of {s} deltoid")
        both("shoulders.rear","Spinal part of {s} deltoid")
        both("biceps.long","Long head of {s} biceps brachii")
        both("biceps.short","Short head of {s} biceps brachii")
        both("brachialis.main","{s} brachialis")
        both("triceps.long","Long head of {s} triceps brachii")
        both("triceps.lateral","Lateral head of {s} triceps brachii")
        both("triceps.medial","Medial head of {s} triceps brachii")
        both("forearms.flexors","Humeral head of {s} flexor carpi ulnaris","Ulnar head of {s} flexor carpi ulnaris","{s} flexor carpi radialis","{s} flexor digitorum profundus","{s} flexor digitorum superficialis","{s} flexor digitorum superficialis (2)","{s} flexor pollicis longus","{s} palmaris longus")
        both("forearms.extensors","{s} extensor carpi radialis brevis","{s} extensor carpi radialis longus","{s} extensor carpi ulnaris","{s} extensor carpi ulnaris (2)","{s} extensor digitorum","{s} extensor indicis","{s} extensor digiti minimi","{s} extensor pollicis brevis","{s} extensor pollicis longus")
        both("forearms.brachioradialis","{s} brachioradialis")
        both("forearms.rotators","Humeral head of {s} pronator teres","Ulnar head of {s} pronator teres","{s} pronator quadratus","{s} supinator")
        both("traps.upper","Descending part of {s} trapezius")
        both("traps.middle","Transverse part of {s} trapezius")
        both("traps.lower","Ascending part of {s} trapezius")
        both("lats.upper,lats.lower","{s} latissimus dorsi")
        both("lats.teres_major","{s} teres major")
        both("back.rhomboids","{s} rhomboid major","{s} rhomboid minor")
        both("back.infraspinatus","{s} infraspinatus muscle")
        both("back.teres_minor","{s} teres minor")
        both("back.supraspinatus","{s} supraspinatus")
        both("back.subscapularis","{s} subscapularis")
        both("lower.erectors","{s} iliocostalis lumborum","{s} iliocostalis thoracis","{s} longissimus thoracis","{s} spinalis thoracis")
        both("lower.multifidus","{s} multifidus lumborum","{s} multifidus thoracis")
        both("lower.quadratus","{s} quadratus lumborum")
        both("abs.upper,abs.lower","{s} rectus abdominis")
        both("obliques.external","{s} external oblique")
        both("obliques.internal","{s} internal oblique")
        both("obliques.transverse","{s} transversus abdominis")
        both("serratus.anterior","{s} serratus anterior")
        both("glutes.maximus","{s} gluteus maximus")
        both("glutes.medius","{s} gluteus medius")
        both("glutes.minimus","{s} gluteus minimus")
        both("quads.rectus","{s} rectus femoris")
        both("quads.lateralis","{s} vastus lateralis")
        both("quads.medialis","{s} vastus medialis")
        both("quads.intermedius","{s} vastus intermedius")
        both("hams.biceps_femoris","Long head of {s} biceps femoris","Short head of {s} biceps femoris")
        both("hams.semitendinosus","{s} semitendinosus")
        both("hams.semimembranosus","{s} semimembranosus")
        both("adductors.main","{s} adductor brevis","{s} adductor longus","{s} adductor magnus","{s} adductor minimus")
        both("adductors.gracilis","{s} gracilis")
        both("adductors.pectineus","{s} pectineus")
        both("calves.gastroc","Lateral head of {s} gastrocnemius","Medial head of {s} gastrocnemius")
        both("calves.soleus","{s} soleus")
        both("shins.tibialis","{s} tibialis anterior")
        both("shins.extensors","{s} extensor digitorum longus","{s} extensor hallucis longus")
        both("neck.scm","{s} sternocleidomastoid")
        both("neck.scalene","{s} scalenus anterior","{s} scalenus medius","{s} scalenus posterior")
        both("neck.posterior","{s} splenius capitis","{s} splenius cervicis","{s} longissimus capitis","{s} longissimus cervicis","{s} iliocostalis cervicis","{s} multifidus cervicis")
        both("neck.hyoid","{s} omohyoid","{s} sternohyoid","{s} sternothyroid","{s} thyrohyoid")
    }
    val objects: List<AnatomyObject15> = meshIndex.values.toList()
    // Tendons, fascia, bones and unknown asset names do not acquire a muscle via arbitrary text.
    fun objectForMesh(name: String): AnatomyObject15? = meshIndex[normalized(name)]
}
