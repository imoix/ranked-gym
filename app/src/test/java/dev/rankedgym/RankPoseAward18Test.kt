package dev.rankedgym

import org.junit.Assert.*
import org.junit.Test

class RankPoseAward18Test {
    @Test fun latestCompletedWorkoutPicksBestChangedFullRankAndSelectedGroup() {
        val before = mapOf(Muscle.CHEST to 299, Muscle.HAMS to 299, Muscle.NECK to 400)
        val after = mapOf(Muscle.CHEST to 300, Muscle.HAMS to 650, Muscle.NECK to 490)
        assertEquals(RankPoseAward18("new", Muscle.HAMS, RigPose18.LEG_CHECK),
            rankPoseAward18(before, after, "old", "new"))
    }

    @Test fun noReplayOrPromotionFromInitialRatingsOrEditingSameWorkout() {
        val before = mapOf(Muscle.CHEST to 299)
        val after = mapOf(Muscle.CHEST to 310, Muscle.BICEPS to 902)
        assertNull(rankPoseAward18(before, after, "same", "same"))
        assertNull(rankPoseAward18(before, after, null, "first"))
        assertNull(rankPoseAward18(before, after, "old", null))
        assertNull(rankPoseAward18(emptyMap(), after, "old", "new"))
    }
}
