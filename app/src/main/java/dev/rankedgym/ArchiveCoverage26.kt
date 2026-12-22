package dev.rankedgym

/** Counts from a validated incoming archive; never include private values in the summary. */
data class ArchiveCoverage26(val hasProfile:Boolean,val settingCount:Int,val plans:Int,val recipeVersions:Int,
    val measurements:Int,val series:Int,val achievements:Int)

fun Archive.coverage26():ArchiveCoverage26 {
    val typedPlans=settings[PROGRAM_WORKSPACE_KEY17]?.let { decodeProgramWorkspace17(it).ledgers.size } ?: 0
    val oldPlans=if(typedPlans==0) {
        val book=decodeBook(settings["library"])
        val shelf=settings["programShelf"]?.let { readShelf(it,book).programs.size } ?: 0
        shelf+if("plan" in settings) 1 else 0
    } else 0
    return ArchiveCoverage26(profile14!=null,portableSettings26(settings).size,typedPlans+oldPlans,
        recipes21?.versions?.size ?: 0,bodyMeasurements.size,series23?.rows?.size ?: 0,
        achievements23?.unlocked?.size ?: 0)
}
