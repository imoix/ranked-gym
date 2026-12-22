package dev.rankedgym

import androidx.compose.runtime.Composable
import kotlin.math.PI

/** Only assets explicitly authored for this exact catalogue movement may enter the player. */
fun Movement.authoredClip19(): TechniqueClip19? =
    clip19(id)?.takeIf { it.equipment == equipment && it.muscle == muscle }

fun TechniqueClip19.playerSpec19(): TechniqueClipSpec19 =
    TechniqueClipSpec19(
        movementId, equipment, durationMillis.toLong(),
        phases.map { TechniqueClipPhase19(TechniqueWords19(it.ru, it.en), it.start) },
        assetRevision,
    )

/** Both paths are modal: do not replace the active Training form to open this sheet. */
@Composable
fun TechniqueAtlasWithPilot19(movement: Movement, close: () -> Unit) {
    val authored = movement.authoredClip19()
    if (authored == null) {
        TechniqueAtlas19(movement, close)
    } else {
        TechniqueAtlas19(movement, close, authored.playerSpec19()) { frame, broken ->
            RigTechnique19(
                authored,
                frame.fraction,
                (frame.rotationDegrees * PI / 180.0).toFloat(),
                frame.highlight,
                broken,
            )
        }
    }
}
