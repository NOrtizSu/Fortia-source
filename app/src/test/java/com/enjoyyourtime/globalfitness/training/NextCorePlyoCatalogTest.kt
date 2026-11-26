package com.enjoyyourtime.globalfitness.training

import androidx.health.connect.client.records.ExerciseSegment
import com.enjoyyourtime.globalfitness.training.catalog.ExerciseAliases
import com.enjoyyourtime.globalfitness.training.catalog.ExerciseCatalog
import com.enjoyyourtime.globalfitness.training.catalog.ExerciseGuides
import com.enjoyyourtime.globalfitness.training.model.Equipment
import com.enjoyyourtime.globalfitness.training.model.ExerciseKind
import com.enjoyyourtime.globalfitness.training.model.ExerciseKind.BODYWEIGHT_REPS
import com.enjoyyourtime.globalfitness.training.model.ExerciseKind.DURATION
import com.enjoyyourtime.globalfitness.training.model.ExerciseKind.WEIGHT_REPS
import com.enjoyyourtime.globalfitness.training.model.Muscle
import com.enjoyyourtime.globalfitness.ui.training.motion.MotionCatalog
import com.enjoyyourtime.globalfitness.ui.training.motion.nextMotions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The core and plyometric exercises added after 1.11: complete entries (name, guide, search words,
 * their own animation), the way each is logged, its equipment and its Health Connect segment.
 */
class NextCorePlyoCatalogTest {
    @Test
    fun everyNewEntryIsCompleteAndInItsGroupInOrder() {
        val ids = ExerciseCatalog.all.map { it.id }
        for (group in listOf(CORE, PLYO)) {
            val at = group.keys.map { ids.indexOf(it) }
            assertTrue("${group.keys} not all in the catalog", at.none { it < 0 })
            // Each group is one block, in the order of the list.
            assertEquals(group.keys.toList(), ids.subList(at.first(), at.first() + group.size))
        }
        for (id in CORE.keys + PLYO.keys) {
            val e = ExerciseCatalog[id]!!
            assertEquals(id, 1, ids.count { it == id })
            assertNotNull("$id has no guide", ExerciseGuides[id])
            assertNotNull("$id has no search words", ExerciseAliases[id])
            assertTrue("$id has no animation of its own", id in nextMotions.keys && id in MotionCatalog.mappedIds)
            assertNotNull("$id: the animation does not build", MotionCatalog.forId(id))
            assertTrue("$id has no muscles", e.primary.isNotEmpty())
            // Training, not stretches; body weight alone does not define the load of core work or jumps.
            assertFalse(id, e.mobility)
            assertNull(id, e.bodyweightFactor)
        }
    }

    @Test
    fun kindsAndEquipmentAreTheOnesChosen() {
        for ((id, expected) in CORE + PLYO) {
            val e = ExerciseCatalog[id]!!
            assertEquals(id, expected.first, e.kind)
            assertEquals(id, expected.second, e.equipment)
        }
        // Steady drills are timed; the ab wheel is "other" gear, the side bend a cable.
        for (id in listOf("flutter_kicks", "scissor_kicks", "lateral_shuffle")) assertEquals(id, DURATION, ExerciseCatalog[id]!!.kind)
        assertEquals(Equipment.OTHER, ExerciseCatalog["ab_wheel_rollout"]!!.equipment)
    }

    @Test
    fun musclesNameThePrimeMovers() {
        fun primary(id: String) = ExerciseCatalog[id]!!.primary
        for (id in listOf("heel_taps", "side_plank_hip_dip", "hanging_oblique_knee_raise", "lying_windshield_wiper", "cable_side_bend")) {
            assertEquals(id, setOf(Muscle.OBLIQUES), primary(id))
        }
        for (id in listOf("ab_wheel_rollout", "plank_shoulder_tap", "plank_up_down", "flutter_kicks", "scissor_kicks", "toe_touch_crunch", "decline_sit_up")) {
            assertEquals(id, setOf(Muscle.ABS), primary(id))
        }
        for (id in listOf("broad_jump", "depth_jump", "star_jump", "squat_thrust", "jumping_lunge", "burpee_pull_up")) assertTrue(id, Muscle.QUADS in primary(id))
        assertTrue(Muscle.LATS in primary("burpee_pull_up"))
    }

    @Test
    fun healthConnectSegmentsOnlyWhereOneNamesTheMovement() {
        val expected = mapOf(
            "plank_shoulder_tap" to ExerciseSegment.EXERCISE_SEGMENT_TYPE_PLANK,
            "plank_up_down" to ExerciseSegment.EXERCISE_SEGMENT_TYPE_PLANK,
            "side_plank_hip_dip" to ExerciseSegment.EXERCISE_SEGMENT_TYPE_PLANK,
            "toe_touch_crunch" to ExerciseSegment.EXERCISE_SEGMENT_TYPE_CRUNCH,
            "decline_sit_up" to ExerciseSegment.EXERCISE_SEGMENT_TYPE_BENCH_SIT_UP,
            "hanging_oblique_knee_raise" to ExerciseSegment.EXERCISE_SEGMENT_TYPE_LEG_RAISE,
            "jumping_lunge" to ExerciseSegment.EXERCISE_SEGMENT_TYPE_LUNGE,
            "burpee_pull_up" to ExerciseSegment.EXERCISE_SEGMENT_TYPE_BURPEE,
        )
        for (id in CORE.keys + PLYO.keys) assertEquals(id, expected[id], ExerciseCatalog[id]!!.hcSegment)
    }

    private companion object {
        /** id -> kind and equipment, in catalog order. */
        val CORE: Map<String, Pair<ExerciseKind, Equipment>> = linkedMapOf(
            "ab_wheel_rollout" to (BODYWEIGHT_REPS to Equipment.OTHER),
            "plank_shoulder_tap" to (BODYWEIGHT_REPS to Equipment.BODYWEIGHT),
            "plank_up_down" to (BODYWEIGHT_REPS to Equipment.BODYWEIGHT),
            "flutter_kicks" to (DURATION to Equipment.BODYWEIGHT),
            "scissor_kicks" to (DURATION to Equipment.BODYWEIGHT),
            "heel_taps" to (BODYWEIGHT_REPS to Equipment.BODYWEIGHT),
            "toe_touch_crunch" to (BODYWEIGHT_REPS to Equipment.BODYWEIGHT),
            "decline_sit_up" to (BODYWEIGHT_REPS to Equipment.BODYWEIGHT),
            "side_plank_hip_dip" to (BODYWEIGHT_REPS to Equipment.BODYWEIGHT),
            "hanging_oblique_knee_raise" to (BODYWEIGHT_REPS to Equipment.BODYWEIGHT),
            "lying_windshield_wiper" to (BODYWEIGHT_REPS to Equipment.BODYWEIGHT),
            "cable_side_bend" to (WEIGHT_REPS to Equipment.CABLE),
        )
        val PLYO: Map<String, Pair<ExerciseKind, Equipment>> = linkedMapOf(
            "broad_jump" to (BODYWEIGHT_REPS to Equipment.BODYWEIGHT),
            "lateral_bound" to (BODYWEIGHT_REPS to Equipment.BODYWEIGHT),
            "depth_jump" to (BODYWEIGHT_REPS to Equipment.BODYWEIGHT),
            "star_jump" to (BODYWEIGHT_REPS to Equipment.BODYWEIGHT),
            "squat_thrust" to (BODYWEIGHT_REPS to Equipment.BODYWEIGHT),
            "jumping_lunge" to (BODYWEIGHT_REPS to Equipment.BODYWEIGHT),
            "inchworm" to (BODYWEIGHT_REPS to Equipment.BODYWEIGHT),
            "burpee_pull_up" to (BODYWEIGHT_REPS to Equipment.BODYWEIGHT),
            "lateral_shuffle" to (DURATION to Equipment.BODYWEIGHT),
        )
    }
}
