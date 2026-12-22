package dev.rankedgym

import java.util.Collections

data class XpSessionFact23(val id:String,val startedAtMs:Long,val endedAtMs:Long?,val trashed:Boolean=false)
data class XpSetFact23(val id:String,val sessionId:String,val recordedAtMs:Long,val warmup:Boolean)
enum class XpRule23 { COMPLETED_WORKOUT, WORKING_SET }

/** The structural key cannot collide even if imported IDs themselves contain punctuation. */
data class XpAwardKey23(
    val ruleVersion:Int,
    val rule:XpRule23,
    val sessionId:String,
    val sourceId:String,
)
data class XpAward23(val key:XpAwardKey23,val xp:Int,val observedAtMs:Long)

class XpLedger23 internal constructor(
    awards:List<XpAward23>,
    val workoutCount:Int,
    /** All valid workout sets, not just the first 20 per workout that receive XP. */
    val workSetCount:Int,
) {
    val awards:List<XpAward23> = Collections.unmodifiableList(ArrayList(awards))
    val totalXp:Long = awards.sumOf {it.xp.toLong()}
    val ruleVersion:Int get()=Xp23.RULE_VERSION
}

/** Legacy counters have no manufactured individual timestamps; later decisions are explicit events. */
data class XpPrestigeClaim23(val ordinal:Long,val thresholdXp:Long,val confirmedAtMs:Long,val ruleVersion:Int=Xp23.RULE_VERSION)
class XpCareer23(val legacyPrestige:Int=0, claims:List<XpPrestigeClaim23> = emptyList()) {
    val claims:List<XpPrestigeClaim23> = Collections.unmodifiableList(ArrayList(claims))
    val prestige:Long get()=legacyPrestige.toLong()+claims.size

    init {
        require(legacyPrestige>=0)
        require(this.claims.withIndex().all { (i,c)->
            c.ordinal==legacyPrestige.toLong()+i+1 &&
                c.thresholdXp==c.ordinal*Xp23.XP_PER_PRESTIGE &&
                c.ruleVersion==Xp23.RULE_VERSION && c.confirmedAtMs in 0..Xp23.MAX_TIME
        }) { "Invalid prestige sequence" }
    }

    override fun equals(other:Any?)=other is XpCareer23 &&
        legacyPrestige==other.legacyPrestige && claims==other.claims
    override fun hashCode()=31*legacyPrestige+claims.hashCode()
}

/** Ten known cosmetic IDs; further prestige always remains numeric and valid. */
data class PrestigeDesign23(val id:String,val ordinal:Int,val ru:String,val en:String,val colorRgb:Int,val motif:String)
data class XpProgress23(
    val totalXp:Long,
    val level:Int,
    val prestige:Long,
    val nextOrdinal:Long,
    val nextThresholdXp:Long,
    val xpThisCycle:Long,
    val canClaim:Boolean,
    val theme:PrestigeDesign23?,
)
enum class XpClaimStatus23 { AWARDED, ALREADY_CONFIRMED, NOT_READY, STALE_ORDINAL }
data class XpClaimResult23(
    val status:XpClaimStatus23,
    val career:XpCareer23,
    val claim:XpPrestigeClaim23?=null,
)

/** Deterministic XP v1 freezes the existing game recipe, not physiological measures or RP. */
object Xp23 {
    const val RULE_VERSION=1
    const val WORKOUT_XP=50
    const val SET_XP=5
    const val SET_CAP_PER_WORKOUT=20
    const val XP_PER_LEVEL=250L
    const val LEVELS_PER_PRESTIGE=100
    const val XP_PER_PRESTIGE=XP_PER_LEVEL*LEVELS_PER_PRESTIGE
    const val MAX_TIME=253402300799999L

    val designs:List<PrestigeDesign23> = Collections.unmodifiableList(listOf(
        PrestigeDesign23("prestige-01",1,"Медь","Copper",0xDE9A78,"circle"),
        PrestigeDesign23("prestige-02",2,"Кварц","Quartz",0xF0D8FF,"diamond"),
        PrestigeDesign23("prestige-03",3,"Аквамарин","Aquamarine",0x8EDFDA,"wave"),
        PrestigeDesign23("prestige-04",4,"Лазурит","Lapis",0xA2B3FF,"star"),
        PrestigeDesign23("prestige-05",5,"Рубин","Ruby",0xFF929F,"flame"),
        PrestigeDesign23("prestige-06",6,"Нефрит","Jade",0xA0E4AA,"leaf"),
        PrestigeDesign23("prestige-07",7,"Янтарь","Amber",0xFFCC80,"sun"),
        PrestigeDesign23("prestige-08",8,"Иней","Frost",0xCBF2FF,"snow"),
        PrestigeDesign23("prestige-09",9,"Сумерки","Twilight",0xD0A3F9,"crescent"),
        PrestigeDesign23("prestige-10",10,"Полярное сияние","Aurora",0xDDF5A7,"rays"),
    ))

    fun replay(sessions:Iterable<XpSessionFact23>,sets:Iterable<XpSetFact23>):XpLedger23 {
        val canonicalSessions=canonical(sessions,XpSessionFact23::id)
        val canonicalSets=canonical(sets,XpSetFact23::id)
        val done=canonicalSessions.values.filter { it.endedAtMs!=null && !it.trashed }
            .sortedWith(compareBy<XpSessionFact23>({it.startedAtMs},{it.id}))
        val eligible=done.mapTo(hashSetOf()) {it.id}
        val work=canonicalSets.values.filter{!it.warmup && it.sessionId in eligible}.groupBy {it.sessionId}
        val out=ArrayList<XpAward23>()
        var workoutCount=0
        for (session in done) {
            val rows=work[session.id].orEmpty().sortedWith(compareBy<XpSetFact23>({it.recordedAtMs},{it.id}))
            if(rows.isEmpty())continue
            workoutCount++
            out.add(XpAward23(XpAwardKey23(RULE_VERSION,XpRule23.COMPLETED_WORKOUT,session.id,session.id),
                WORKOUT_XP,requireNotNull(session.endedAtMs)))
            rows.take(SET_CAP_PER_WORKOUT).mapTo(out) {
                XpAward23(XpAwardKey23(RULE_VERSION,XpRule23.WORKING_SET,session.id,it.id),SET_XP,it.recordedAtMs)
            }
        }
        return XpLedger23(out,workoutCount,work.values.sumOf {it.size})
    }

    /** Identical transport retries collapse; contradictory rows alone cannot choose a winner. */
    private fun <T> canonical(all:Iterable<T>,id:(T)->String):Map<String,T> {
        val out=LinkedHashMap<String,T>()
        for (row in all) {
            val key=id(row)
            require(key.isNotBlank()) { "Invalid XP source identity" }
            val before=out.putIfAbsent(key,row)
            require(before==null || before==row) { "Conflicting XP source facts" }
        }
        return out
    }

    fun progress(ledger:XpLedger23,career:XpCareer23=XpCareer23()):XpProgress23 {
        val prestige=career.prestige
        val next=prestige+1
        val used=prestige*XP_PER_PRESTIGE
        val target=next*XP_PER_PRESTIGE
        val available=(ledger.totalXp-used).coerceAtLeast(0)
        val level=(1+available/XP_PER_LEVEL).coerceIn(1,LEVELS_PER_PRESTIGE.toLong()).toInt()
        return XpProgress23(ledger.totalXp,level,prestige,next,target,available.coerceAtMost(XP_PER_PRESTIGE),
            ledger.totalXp>=target,designs.firstOrNull{it.ordinal.toLong()==prestige})
    }

    /** Inputs are current authoritative facts. Actual write belongs in one DB transaction. */
    fun claim(ledger:XpLedger23,career:XpCareer23,expectedOrdinal:Long,atMs:Long):XpClaimResult23 {
        require(expectedOrdinal>0 && atMs in 0..MAX_TIME)
        val progress=progress(ledger,career)
        val old=career.claims.firstOrNull { it.ordinal==expectedOrdinal }
        if(expectedOrdinal<=career.prestige)return XpClaimResult23(XpClaimStatus23.ALREADY_CONFIRMED,career,old)
        if(expectedOrdinal!=progress.nextOrdinal)return XpClaimResult23(XpClaimStatus23.STALE_ORDINAL,career)
        if(!progress.canClaim)return XpClaimResult23(XpClaimStatus23.NOT_READY,career)
        val fact=XpPrestigeClaim23(expectedOrdinal,progress.nextThresholdXp,atMs)
        return XpClaimResult23(XpClaimStatus23.AWARDED,
            XpCareer23(career.legacyPrestige,career.claims+fact),fact)
    }
}
