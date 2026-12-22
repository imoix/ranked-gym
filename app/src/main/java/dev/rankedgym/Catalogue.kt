package dev.rankedgym

import dev.rankedgym.Muscle.*

// Literal IDs are permanent. The first release used rg001..rg039.
private const val library =
    """
rg001|CHEST|B|Жим штанги лёжа|Bench press|TRICEPS:.6,SHOULDERS:.5
rg002|CHEST|D|Жим гантелей на наклонной|Incline dumbbell press|TRICEPS:.5,SHOULDERS:.6
rg003|CHEST|W|Отжимания|Push-ups|TRICEPS:.5,SHOULDERS:.4
rg004|CHEST|C|Сведение рук в кроссовере|Cable fly|
rg005|CHEST|M|Жим в тренажёре|Machine chest press|TRICEPS:.5
rg006|SHOULDERS|D|Жим гантелей сидя|Seated dumbbell press|TRICEPS:.5
rg007|SHOULDERS|D|Махи в стороны|Lateral raise|
rg008|SHOULDERS|M|Обратная бабочка|Reverse pec deck|BACK:.5
rg009|SHOULDERS|B|Жим штанги стоя|Overhead press|TRICEPS:.5
rg010|TRICEPS|C|Разгибание рук на блоке|Triceps pushdown|
rg011|TRICEPS|B|Французский жим|Skull crusher|
rg012|TRICEPS|W|Отжимания на брусьях|Dips|CHEST:.6
rg013|BICEPS|B|Подъём штанги на бицепс|Barbell curl|BRACHIALIS:.5
rg014|BICEPS|D|Подъём гантелей на бицепс|Dumbbell curl|
rg015|BRACHIALIS|D|Молотковые сгибания|Hammer curl|BICEPS:.6,FOREARMS:.4
rg016|FOREARMS|B|Сгибание запястий|Wrist curl|
rg017|TRAPS|B|Шраги|Shrugs|
rg018|LATS|W|Подтягивания|Pull-ups|BICEPS:.5
rg019|LATS|C|Тяга верхнего блока|Lat pulldown|BICEPS:.5
rg020|BACK|B|Тяга штанги в наклоне|Barbell row|LATS:.6,BICEPS:.4
rg021|BACK|C|Тяга горизонтального блока|Cable row|LATS:.5,BICEPS:.4
rg022|LOWER|B|Становая тяга|Deadlift|HAMS:.75,GLUTES:.75,TRAPS:.5
rg023|LOWER|W|Гиперэкстензия|Back extension|GLUTES:.6
rg024|ABS|W|Скручивания|Crunches|
rg025|ABS|W|Подъём ног в висе|Hanging leg raise|
rg026|OBLIQUES|W|Косые скручивания|Oblique crunch|
rg027|SERRATUS|W|Лопаточные отжимания|Scapular push-ups|
rg028|GLUTES|W|Ягодичный мост|Hip thrust|HAMS:.35
rg029|QUADS|B|Приседания со штангой|Back squat|GLUTES:.7,ADDUCTORS:.4
rg030|QUADS|M|Жим ногами|Leg press|GLUTES:.5
rg031|QUADS|M|Разгибание ног|Leg extension|
rg032|QUADS|P|Выпады с гантелями|Dumbbell lunges|GLUTES:.7
rg033|HAMS|B|Румынская тяга|Romanian deadlift|GLUTES:.6,LOWER:.4
rg034|HAMS|M|Сгибание ног|Leg curl|
rg035|ADDUCTORS|M|Сведение ног|Hip adduction|
rg036|CALVES|M|Подъём на носки стоя|Standing calf raise|
rg037|CALVES|M|Подъём на носки сидя|Seated calf raise|
rg038|SHINS|W|Подъём носков|Tibialis raise|
rg039|NECK|W|Сгибание шеи|Neck flexion|
rg040|CHEST|B|Жим штанги на наклонной|Incline bench press|
rg041|CHEST|B|Жим штанги на отрицательной скамье|Decline bench press|
rg042|CHEST|B|Жим штанги с пола|Barbell floor press|
rg043|CHEST|D|Жим гантелей лёжа|Dumbbell bench press|
rg044|CHEST|D|Жим гантелей с пола|Dumbbell floor press|
rg045|CHEST|D|Жим гантелей на отрицательной скамье|Decline dumbbell press|
rg046|CHEST|D|Разводка гантелей лёжа|Dumbbell fly|
rg047|CHEST|D|Разводка гантелей на наклонной|Incline dumbbell fly|
rg048|CHEST|D|Жим гантелей со сведением|Dumbbell squeeze press|
rg049|CHEST|M|Бабочка|Pec deck fly|
rg050|CHEST|M|Жим в Смите лёжа|Smith bench press|
rg051|CHEST|M|Наклонный жим в Смите|Smith incline press|
rg052|CHEST|C|Сведение рук снизу вверх|Low cable fly|
rg053|CHEST|C|Кроссовер сверху вниз|High cable fly|
rg054|CHEST|C|Жим на блоках стоя|Standing cable press|
rg055|CHEST|W|Отжимания с ногами на опоре|Decline push-ups|
rg056|CHEST|W|Отжимания от скамьи|Incline push-ups|
rg057|CHEST|W|Широкие отжимания|Wide push-ups|
rg058|CHEST|R|Жим резинки от груди|Band chest press|
rg059|CHEST|R|Сведение рук с резинкой|Band fly|
rg060|SHOULDERS|D|Жим Арнольда|Arnold press|
rg061|SHOULDERS|D|Жим гантелей стоя|Standing dumbbell press|
rg062|SHOULDERS|D|Подъём гантелей перед собой|Dumbbell front raise|
rg063|SHOULDERS|D|Махи гантелями в наклоне|Bent-over rear delt fly|
rg064|SHOULDERS|D|Разведение гантелей сидя|Seated lateral raise|
rg065|SHOULDERS|D|Тяга гантелей к подбородку|Dumbbell upright row|
rg066|SHOULDERS|B|Жим штанги сидя|Seated barbell press|
rg067|SHOULDERS|B|Тяга штанги к подбородку|Upright row|
rg068|SHOULDERS|B|Подъём штанги перед собой|Barbell front raise|
rg069|SHOULDERS|C|Тяга каната к лицу|Face pull|
rg070|SHOULDERS|C|Отведение руки на блоке|Cable lateral raise|
rg071|SHOULDERS|C|Подъём рук перед собой на блоке|Cable front raise|
rg072|SHOULDERS|M|Жим на плечи в тренажёре|Machine shoulder press|
rg073|SHOULDERS|M|Отведение рук в тренажёре|Machine lateral raise|
rg074|SHOULDERS|R|Разведение резинки перед собой|Band pull-apart|
rg075|SHOULDERS|R|Жим резинки вверх|Band overhead press|
rg076|SHOULDERS|W|Отжимания уголком|Pike push-ups|
rg077|TRICEPS|B|Жим узким хватом|Close grip bench press|
rg078|TRICEPS|B|Французский жим сидя|Seated French press|
rg079|TRICEPS|S|Разгибание гантели из-за головы|Two-hand dumbbell extension|
rg080|TRICEPS|D|Разгибание гантелей лёжа|Dumbbell skull crusher|
rg081|TRICEPS|D|Разгибание рук с гантелями в наклоне|Dumbbell kickback|
rg082|TRICEPS|C|Разгибание с канатом|Rope pushdown|
rg083|TRICEPS|C|Разгибание на блоке из-за головы|Cable overhead extension|
rg084|TRICEPS|C|Разгибание одной руки на блоке|Single-arm pushdown|
rg085|TRICEPS|C|Разгибание обратным хватом|Reverse grip pushdown|
rg086|TRICEPS|M|Разгибание рук в тренажёре|Machine triceps extension|
rg087|TRICEPS|W|Алмазные отжимания|Diamond push-ups|
rg088|TRICEPS|W|Обратные отжимания от скамьи|Bench dips|
rg089|TRICEPS|R|Разгибание рук с резинкой|Band pushdown|
rg090|BICEPS|B|Сгибание рук с EZ-грифом|EZ bar curl|
rg091|BICEPS|B|Сгибание штанги на скамье Скотта|Barbell preacher curl|
rg092|BICEPS|D|Подъём гантелей сидя|Seated dumbbell curl|
rg093|BICEPS|D|Сгибание гантелей на наклонной|Incline dumbbell curl|
rg094|BICEPS|D|Паучьи сгибания с гантелями|Dumbbell spider curl|
rg095|BICEPS|S|Концентрированное сгибание|Concentration curl|
rg096|BICEPS|S|Сгибание гантели на скамье Скотта|Dumbbell preacher curl|
rg097|BICEPS|C|Сгибание рук на нижнем блоке|Cable curl|
rg098|BICEPS|C|Сгибание рук на верхних блоках|High cable curl|
rg099|BICEPS|M|Сгибание рук в тренажёре|Machine curl|
rg100|BICEPS|R|Сгибание рук с резинкой|Band curl|
rg101|BICEPS|W|Подтягивания обратным хватом|Chin-ups|
rg102|BRACHIALIS|B|Сгибание штанги обратным хватом|Reverse curl|
rg103|BRACHIALIS|C|Молотковые сгибания с канатом|Rope hammer curl|
rg104|BRACHIALIS|D|Перекрёстные молотки|Cross-body hammer curl|
rg105|BRACHIALIS|D|Молотки сидя|Seated hammer curl|
rg106|BRACHIALIS|D|Сгибание Зоттмана|Zottman curl|
rg107|FOREARMS|B|Разгибание запястий со штангой|Reverse wrist curl|
rg108|FOREARMS|B|Сгибание запястий за спиной|Behind-back wrist curl|
rg109|FOREARMS|D|Сгибание запястий с гантелями|Dumbbell wrist curl|
rg110|FOREARMS|D|Разгибание запястий с гантелями|Dumbbell wrist extension|
rg111|FOREARMS|W|Вис на перекладине|Dead hang|
rg112|TRAPS|D|Шраги с гантелями|Dumbbell shrug|
rg113|TRAPS|M|Шраги в Смите|Smith shrug|
rg114|TRAPS|C|Шраги на блоке|Cable shrug|
rg115|LATS|W|Подтягивания широким хватом|Wide grip pull-ups|
rg116|LATS|W|Подтягивания нейтральным хватом|Neutral grip pull-ups|
rg117|LATS|M|Подтягивания в гравитроне|Assisted pull-ups|
rg118|LATS|C|Тяга верхнего блока узким хватом|Close grip pulldown|
rg119|LATS|C|Тяга верхнего блока обратным хватом|Reverse grip pulldown|
rg120|LATS|C|Тяга одной рукой сверху|Single-arm pulldown|
rg121|LATS|C|Тяга прямыми руками|Straight-arm pulldown|
rg122|LATS|S|Пуловер с гантелью|Dumbbell pullover|
rg123|LATS|S|Тяга гантели одной рукой|One-arm dumbbell row|
rg124|LATS|M|Пуловер в тренажёре|Machine pullover|
rg125|LATS|R|Тяга резинки сверху|Band pulldown|
rg126|BACK|B|Тяга Т-грифа|T-bar row|
rg127|BACK|B|Тяга Пендли|Pendlay row|
rg128|BACK|B|Тяга штанги обратным хватом|Underhand barbell row|
rg129|BACK|D|Тяга гантелей в наклоне|Bent-over dumbbell row|
rg130|BACK|D|Тяга гантелей с опорой грудью|Chest-supported dumbbell row|
rg131|BACK|C|Тяга блока к поясу одной рукой|Single-arm cable row|
rg132|BACK|C|Горизонтальная тяга широким хватом|Wide grip cable row|
rg133|BACK|M|Тяга в рычажном тренажёре|Lever row|
rg134|BACK|M|Тяга в Смите в наклоне|Smith bent-over row|
rg135|BACK|W|Австралийские подтягивания|Inverted row|
rg136|BACK|R|Тяга резинки к поясу|Band row|
rg137|LOWER|B|Становая тяга сумо|Sumo deadlift|
rg138|LOWER|B|Тяга с плинтов|Rack pull|
rg139|LOWER|B|Наклоны со штангой|Good morning|
rg140|LOWER|W|Лодочка|Superman|
rg141|LOWER|W|Птица-собака|Bird dog|
rg142|LOWER|M|Разгибание спины в тренажёре|Machine back extension|
rg143|ABS|W|Планка|Plank|
rg144|ABS|W|Обратные скручивания|Reverse crunch|
rg145|ABS|W|Подъём ног лёжа|Lying leg raise|
rg146|ABS|W|Подъём коленей в висе|Hanging knee raise|
rg147|ABS|W|Складка|V-ups|
rg148|ABS|W|Велосипед|Bicycle crunch|
rg149|ABS|W|Альпинист|Mountain climbers|
rg150|ABS|W|Скручивания на наклонной скамье|Decline crunch|
rg151|ABS|C|Скручивания на блоке|Cable crunch|
rg152|ABS|M|Скручивания в тренажёре|Machine crunch|
rg153|OBLIQUES|W|Боковая планка|Side plank|
rg154|OBLIQUES|W|Русский твист|Russian twist|
rg155|OBLIQUES|S|Наклон с гантелью в сторону|Dumbbell side bend|
rg156|OBLIQUES|C|Дровосек на блоке|Cable woodchop|
rg157|OBLIQUES|C|Жим Паллофа|Pallof press|
rg158|OBLIQUES|R|Повороты корпуса с резинкой|Band rotation|
rg159|SERRATUS|C|Удар на блоке|Cable serratus punch|
rg160|SERRATUS|R|Удар с резинкой|Band serratus punch|
rg161|GLUTES|W|Мост на полу|Glute bridge|
rg162|GLUTES|W|Мост на одной ноге|Single-leg bridge|
rg163|GLUTES|W|Отведение ноги на четвереньках|Donkey kick|
rg164|GLUTES|B|Ягодичный мост со штангой|Barbell hip thrust|
rg165|GLUTES|S|Ягодичный мост с гантелью|Dumbbell hip thrust|
rg166|GLUTES|C|Отведение ноги назад на блоке|Cable kickback|
rg167|GLUTES|C|Протяжка каната между ног|Cable pull-through|
rg168|GLUTES|M|Разведение ног в тренажёре|Hip abduction|
rg169|GLUTES|R|Шаги в сторону с резинкой|Band lateral walk|
rg170|GLUTES|R|Мост с резинкой|Banded glute bridge|
rg171|QUADS|B|Фронтальный присед|Front squat|
rg172|QUADS|B|Присед на ящик|Box squat|
rg173|QUADS|B|Выпады со штангой|Barbell lunge|
rg174|QUADS|B|Сплит-присед со штангой|Barbell split squat|
rg175|QUADS|S|Кубковый присед с гантелью|Goblet squat|
rg176|QUADS|P|Присед с гантелями|Dumbbell squat|
rg177|QUADS|P|Болгарский присед с гантелями|Dumbbell Bulgarian split squat|
rg178|QUADS|P|Обратные выпады с гантелями|Reverse dumbbell lunge|
rg179|QUADS|P|Зашагивания с гантелями|Dumbbell step-up|
rg180|QUADS|M|Гакк-присед|Hack squat|
rg181|QUADS|M|Присед в Смите|Smith squat|
rg182|QUADS|M|Жим одной ногой|Single-leg press|
rg183|QUADS|M|Разгибание одной ноги|Single-leg extension|
rg184|QUADS|W|Приседания без веса|Bodyweight squat|
rg185|QUADS|W|Стульчик у стены|Wall sit|
rg186|QUADS|W|Выпады назад|Reverse lunge|
rg187|QUADS|W|Болгарский присед|Bulgarian split squat|
rg188|QUADS|R|Приседания с резинкой|Band squat|
rg189|HAMS|P|Румынская тяга с гантелями|Dumbbell Romanian deadlift|
rg190|HAMS|B|Становая на прямых ногах|Stiff-leg deadlift|
rg191|HAMS|M|Сгибание ног сидя|Seated leg curl|
rg192|HAMS|M|Сгибание ног лёжа|Lying leg curl|
rg193|HAMS|W|Нордическое сгибание|Nordic curl|
rg194|HAMS|R|Сгибание ног с резинкой|Band leg curl|
rg195|ADDUCTORS|C|Приведение ноги на блоке|Cable hip adduction|
rg196|ADDUCTORS|W|Копенгагенская планка|Copenhagen plank|
rg197|CALVES|M|Подъём носками в жиме ногами|Leg press calf raise|
rg198|CALVES|W|Подъём на носок одной ноги|Single-leg calf raise|
rg199|SHINS|R|Сгибание стопы с резинкой|Band dorsiflexion|
rg200|NECK|W|Разгибание шеи|Neck extension|
"""

val catalogue: List<Movement> =
    library.trim().lines().map { line ->
        val parts = line.split('|')
        val extra =
            parts[5]
                .split(',')
                .filter { it.isNotBlank() }
                .associate {
                    Muscle.valueOf(it.substringBefore(':')) to it.substringAfter(':').toDouble()
                }
        Movement(parts[3], parts[4], Muscle.valueOf(parts[1]), extra, parts[0], parts[2])
    }

val byCode = catalogue.associateBy { it.id }
val originalLibrary = catalogue.filter { it.id <= "rg039" }

fun legacyCode(name: String) =
    originalLibrary.find { it.name.equals(name, true) || it.en.equals(name, true) }?.id


private val wordSeparator15 = Regex("[\\s‐‑–—-]+")

/** Case, ё/е, dashes and repeated whitespace do not make a different search term. */
internal fun movementText15(text: String): String =
    text.trim().lowercase(java.util.Locale.ROOT).replace('ё', 'е').replace(wordSeparator15, " ")

internal val builtinAliases15: Map<String, Set<String>> = mapOf(
    "rg001" to setOf("Жим лёжа", "Жим штанги на скамье", "Flat barbell bench", "Barbell bench press"),
    "rg018" to setOf("Подтягивания на турнике", "Pull up", "Pull-ups"),
    "rg019" to setOf("Тяга вертикального блока", "Lat pull down"),
    "rg021" to setOf("Горизонтальная тяга блока", "Seated cable row"),
    "rg029" to setOf("Приседания со штангой", "Присед со штангой", "Barbell squat", "Back squat"),
    "rg030" to setOf("Жим ногами в тренажёре", "Leg press machine"),
    "rg191" to setOf("Сгибание ног в тренажёре сидя", "Seated hamstring curl"),
    "rg192" to setOf("Сгибание ног в тренажёре лёжа", "Lying hamstring curl"),
    "rg197" to setOf("Жим носками в тренажёре", "Calf press on leg press"),
)

fun Movement.matches(query: String) =
    (listOf(name, en, muscle.ru, muscle.en) + builtinAliases15[id].orEmpty()).any {
        movementText15(it).contains(movementText15(query))
    }

val split = listOf("Push", "Pull", "Legs")
val splitGroups =
    listOf(
        setOf(CHEST, SHOULDERS, TRICEPS),
        setOf(LATS, BACK, BICEPS, LOWER, BRACHIALIS, TRAPS, FOREARMS),
        setOf(QUADS, GLUTES, HAMS, CALVES, SHINS, ADDUCTORS),
    )
