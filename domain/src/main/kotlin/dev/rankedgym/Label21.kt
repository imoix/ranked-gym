package dev.rankedgym

import kotlin.math.abs
import java.util.Locale

enum class LabelBasis21 { UNKNOWN, PER_100_G, PER_100_ML, PER_SERVING }
enum class LabelNutrient21 { ENERGY, PROTEIN, FAT, CARBOHYDRATE }
enum class LabelValueStatus21 { UNKNOWN, READ, REVIEW }
data class LabelValue21(val amount: Double?, val status: LabelValueStatus21, val evidence: String = "")
data class LabelColumn21(val basis: LabelBasis21, val values: Map<LabelNutrient21,LabelValue21>)
data class LabelRead21(val original: String, val columns: List<LabelColumn21>)

data class LabelWord21(val text: String, val x: Int, val y: Int, val width: Int, val height: Int, val confidence: Double) {
    val midX: Double get() = x + width*.5
    val midY: Double get() = y + height*.5
}

object Label21 {
    // Deliberately small alpha21 vocabulary: only the four core values, not subrows like sugars or saturated fat.
    private val quantity = Regex(
        "(?<![\\p{L}\\d.,])([<≤>~+−-]\\s*)?([0-9]+(?:[.,][0-9]+)?)(?:\\s*(kcal|kj|ккал|кдж|mg|мг|g|г|%)(?![\\p{L}]))?(?![\\d.,])",
        RegexOption.IGNORE_CASE,
    )

    fun number(input: String): Double? =
        input.trim().takeIf { it.matches(Regex("[0-9]{1,7}([.,][0-9]{1,6})?")) }
            ?.replace(',','.')?.toDoubleOrNull()?.takeIf { it.isFinite() }

    /** Word-level TSV, keeping the original candidate words and positions; no text/photo leaves memory. */
    fun wordsFromTsv(tsv: String): List<LabelWord21> {
        if(tsv.length>200_000) return emptyList()
        return tsv.lineSequence().mapNotNull { line ->
            val f=line.split('\t', limit=12)
            if(f.size!=12 || f[0]!="5" || f.last().isBlank()) return@mapNotNull null
            val x=f[6].toIntOrNull() ?: return@mapNotNull null
            val y=f[7].toIntOrNull() ?: return@mapNotNull null
            val w=f[8].toIntOrNull() ?: return@mapNotNull null
            val h=f[9].toIntOrNull() ?: return@mapNotNull null
            val c=f[10].toDoubleOrNull()?.takeIf { it.isFinite() } ?: return@mapNotNull null
            if(x !in 0..16000 || y !in 0..16000 || w !in 1..16000 || h !in 1..16000) return@mapNotNull null
            LabelWord21(f.last().take(180),x,y,w,h,c.coerceIn(0.0,100.0))
        }.take(1500).toList()
    }

    fun parse(words: List<LabelWord21>): LabelRead21 {
        val lines=mutableListOf<MutableList<LabelWord21>>()
        for(w in words.filter { it.text.isNotBlank() && it.width>0 && it.height>0 }.sortedBy { it.midY }.take(1500)) {
            val row=lines.lastOrNull()
            val base=row?.firstOrNull()
            if(base!=null && abs(base.midY - w.midY) <= minOf(base.height,w.height)*.65) row.add(w)
            else lines.add(mutableListOf(w))
        }
        val rows=lines.map { it.sortedBy(LabelWord21::x) }
        val heads=rows.map(::headings).maxByOrNull { it.size }.orEmpty().distinctBy { it.second }.sortedBy { it.first }
        val bases=heads.map { it.second }.ifEmpty { listOf(LabelBasis21.UNKNOWN) }
        val columns=bases.map { linkedMapOf<LabelNutrient21,MutableList<Pair<MatchResult,Double>>>() }
        for (line in rows) {
            val wordText=line.joinToString(" ") { it.text }
            val nutrient=nutrient(wordText) ?: continue
            if(headings(line).isNotEmpty()) continue
            val rowConfidence=line.filter { it.text.any(Char::isDigit) }.minOfOrNull { it.confidence } ?: 100.0
            for ((i,column) in columns.withIndex()) {
                val cell=if(columns.size==1) wordText else line.filter { w ->
                    val edgeLeft=if(i==0)Double.NEGATIVE_INFINITY else (heads[i-1].first+heads[i].first)*.5
                    val edgeRight=if(i==heads.lastIndex)Double.POSITIVE_INFINITY else (heads[i].first+heads[i+1].first)*.5
                    w.midX >= edgeLeft && w.midX < edgeRight
                }.joinToString(" ") { it.text }
                val numberMatches=quantity.findAll(cell).toList()
                // In a positional column an unlabelled mass is possible, but never reuse a count on a
                // single ambiguous/unanchored row. Units are explicitly respected when present.
                if(numberMatches.isNotEmpty()) column.getOrPut(nutrient) { mutableListOf() }
                    .addAll(numberMatches.map { it to rowConfidence })
            }
        }
        val original=rows.joinToString("\n") { row->row.joinToString(" ") { it.text } }.take(24000)
        return LabelRead21(original,columns.mapIndexed { i, entries ->
            LabelColumn21(bases[i],LabelNutrient21.entries.associateWith { recognize(it,bases[i],entries[it].orEmpty()) })
        })
    }

    private fun normalized(value:String) = value.lowercase(Locale.ROOT).replace('ё','е')
    private fun headings(row: List<LabelWord21>): List<Pair<Double,LabelBasis21>> {
        val heads=mutableListOf<Pair<Double,LabelBasis21>>()
        val normalized=row.map { normalized(it.text).trim(',',':','(',')') }
        for ((i,t) in normalized.withIndex()) {
            val prior=normalized.getOrNull(i-1)
            val n=normalized.getOrNull(i+1)?.trimEnd('.')
            if (t=="100" && n in listOf("g","г","ml","мл") || t in setOf("100g","100г","100ml","100мл")) {
                if (prior in listOf("per","на","/") || row.none { nutrient(it.text)!=null }) {
                    val basis=if(t.endsWith("ml") || t.endsWith("мл") || n in listOf("ml","мл"))
                        LabelBasis21.PER_100_ML else LabelBasis21.PER_100_G
                    heads.add(row[i].midX to basis)
                }
            }
            if(t.startsWith("serving") || t.startsWith("порци") ||
               t.startsWith("portion")) {
                if(prior in listOf("per","на","1","/") || row.none { nutrient(it.text)!=null }) {
                    val x=if(prior in listOf("per","на")) (row[i-1].midX+row[i].midX)*.5 else row[i].midX
                    heads.add(x to LabelBasis21.PER_SERVING)
                }
            }
        }
        return heads
    }

    private fun nutrient(row: String): LabelNutrient21? {
        val s=normalized(row).trimStart(' ', '-', '—', '•')
        if (listOf("из них","of which","saturat","насыщ","сахар","sugar","trans","транс",
                "dietary","fiber","fibre","клетчат","salt","соль","sodium","натрий").any { s.startsWith(it) }) return null
        return when {
            s.startsWith("protein") || s.startsWith("белк") || s.startsWith("белок") -> LabelNutrient21.PROTEIN
            s.startsWith("fat") || s.startsWith("total fat") || s.startsWith("жир") -> LabelNutrient21.FAT
            s.startsWith("carb") || s.startsWith("total carb") || s.startsWith("углевод") -> LabelNutrient21.CARBOHYDRATE
            s.startsWith("energy") || s.startsWith("calories") || s.startsWith("энерг") || s.startsWith("калорий") ||
                Regex("[0-9]\\s*(kcal|kj|ккал|кдж)(?![\\p{L}])").containsMatchIn(s) -> LabelNutrient21.ENERGY
            else -> null
        }
    }

    private fun recognize(n:LabelNutrient21,basis:LabelBasis21,found:List<Pair<MatchResult,Double>>):LabelValue21 {
        if(found.isEmpty()) return LabelValue21(null,LabelValueStatus21.UNKNOWN)
        val raw=found.joinToString(" / ") { it.first.value.trim() }.take(180)
        fun doubtful()=LabelValue21(null,LabelValueStatus21.REVIEW,raw)
        if(found.any { (m,c)->m.groupValues[1].isNotBlank() || c<45 ||
              m.groupValues[2].matches(Regex("[1-9][0-9]*[.,][0-9]{3}")) }) return doubtful()
        val quantities=found.mapNotNull { (m,_) -> number(m.groupValues[2])?.let { it to normalized(m.groupValues[3]) } }
        if(quantities.size!=found.size) return doubtful()
        val energy=n==LabelNutrient21.ENERGY
        val amounts=quantities.mapNotNull { (v,u)->when {
            energy && u in listOf("kj","кдж") -> v/4.184
            energy && u in listOf("kcal","ккал") -> v
            energy && u.isBlank() -> null
            !energy && u in listOf("mg","мг") -> v/1000
            !energy && (u in listOf("g","г") || u.isBlank()) -> v
            else -> null
        }}
        if(amounts.size!=found.size || amounts.size>2 || (!energy && amounts.size!=1)) return doubtful()
        val explicit=quantities.filter { it.second in listOf("kcal","ккал") }
        val value=if(energy && explicit.size==1)explicit[0].first else amounts.first()
        if (amounts.size==2 && (explicit.size!=1 || abs(amounts[0]-amounts[1]) > maxOf(5.0,value*.15))) return doubtful()
        val upper=when {
            basis==LabelBasis21.UNKNOWN || basis==LabelBasis21.PER_SERVING -> if(energy) 3500.0 else 1000.0
            energy -> 1000.0
            else -> 100.0
        }
        return if(value>upper) doubtful() else LabelValue21(value,LabelValueStatus21.READ,raw)
    }
}
