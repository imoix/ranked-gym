package dev.rankedgym

/** Releases keep their per-batch verification separate; the UI uses a single exact-variant lookup. */
internal fun Movement.releaseTechniqueText19(): TechniqueText19? {
    val canonical = byCode[id] ?: return null
    if (equipment != canonical.equipment || muscle != canonical.muscle) return null
    return fullTechniqueText19() ?: upperTechniqueText19[id]?.takeIf { it.equipment == equipment }
}
