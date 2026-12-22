package dev.rankedgym

/** The complete allowlist for support exports. No opaque maps, exception/query strings or diary inputs. */
enum class AndroidSupportBand26 { ANDROID_14, ANDROID_15, ANDROID_16_OR_LATER }
enum class DiagnosticTheme26 { SOLID_SURFACES, GLASS_SURFACES }
data class DiagnosticFacts26(
    val appVersionCode:Int,
    val androidBand:AndroidSupportBand26,
    val surface:DiagnosticTheme26,
    val reducedMotion:Boolean,
    val buttonHaptics:Boolean,
){
    init { require(appVersionCode in 1..100000) }
}
fun androidBand26(api:Int)=when {
    api>=36 -> AndroidSupportBand26.ANDROID_16_OR_LATER
    api>=35 -> AndroidSupportBand26.ANDROID_15
    else -> AndroidSupportBand26.ANDROID_14
}

/** Language-independent stable support payload; hash, clock, filesystem and user data are unnecessary. */
fun diagnosticText26(v:DiagnosticFacts26):String = buildString {
    appendLine("ranked-gym-diagnostics=1")
    appendLine("appVersionCode="+v.appVersionCode)
    appendLine("androidBand="+v.androidBand.name)
    appendLine("surfaces="+v.surface.name)
    appendLine("reducedMotion="+v.reducedMotion)
    appendLine("buttonHaptics="+v.buttonHaptics)
}