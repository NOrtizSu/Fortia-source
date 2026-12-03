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
import com.enjoyyourtime.globalfitness.ui.training.motion.typicalMotions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The everyday leg, glute, core and grip exercises added after 1.13: complete entries (name, guide,
 * search words, an animation), the way each is logged, its equipment, its muscles next to the
 * exercise it varies and its Health Connect segment.
 */
class GymLowerCatalogTest {
    @Test
    fun everyNewEntryIsCompleteAndInTheCatalogOnceInOrder() {
        val ids = ExerciseCatalog.all.map { it.id }
        val first = ids.indexOf(LOWER.keys.first())
        assertTrue(first >= 0)
        assertEquals(LOWER.keys.toList(), ids.subList(first, first + LOWER.size))
        for (id in LOWER.keys) {
            val e = ExerciseCatalog[id]
            assertNotNull(id, e)
            assertEquals(id, 1, ids.count { it == id })
            assertNotNull("$id has no guide", ExerciseGuides[id])
            assertNotNull("$id has no search words", ExerciseAliases[id])
            assertTrue("$id is not in the post-1.13 animations", id in typicalMotions.keys && id in MotionCatalog.mappedIds)
            assertNotNull("$id: the animation does not build", MotionCatalog.forId(id))
            assertTrue("$id has no muscles", e!!.primary.isNotEmpty())
            assertFalse("$id is not a stretch", e.mobility)
        }
        assertEquals(15, LOWER.size)
    }

    @Test
    fun kindsAndEquipmentAreTheChosenOnes() {
        for ((id, expected) in LOWER) {
            val e = ExerciseCatalog[id]!!
            assertEquals(id, expected.first, e.kind)
            assertEquals(id, expected.second, e.equipment)
        }
        // Holds are timed like the plank; the gripper's spring, like a band, is not weighed.
        assertEquals(ExerciseCatalog["plank"]!!.kind, ExerciseCatalog["reverse_plank"]!!.kind)
        assertEquals(DURATION, ExerciseCatalog["stomach_vacuum"]!!.kind)
        assertEquals(BODYWEIGHT_REPS, ExerciseCatalog["hand_gripper"]!!.kind)
    }

    @Test
    fun theVariantsWorkLikeTheExercisesTheyVary() {
        fun same(id: String, of: String) {
            val e = ExerciseCatalog[id]!!
            val o = ExerciseCatalog[of]!!
            assertEquals("$id primary like $of", o.primary, e.primary)
            assertEquals("$id secondary like $of", o.secondary, e.secondary)
        }
        same("single_leg_press", "leg_press_machine")
        same("v_squat_machine", "hack_squat_machine")
        same("v_squat_machine", "pendulum_squat_machine")
        same("dumbbell_squat", "dumbbell_goblet_squat")
        same("dumbbell_split_squat", "smith_split_squat")
        same("dumbbell_split_squat", "bulgarian_split_squat")
        same("barbell_reverse_lunge", "dumbbell_reverse_lunge")
        same("barbell_reverse_lunge", "barbell_lunge")
        same("dumbbell_deadlift", "barbell_deadlift")
        same("dumbbell_hip_thrust", "barbell_hip_thrust")
        same("oblique_crunch", "heel_taps")
        same("roman_chair_side_bend", "dumbbell_side_bend")
        // Supported on the forearms, not hanging: the abs like the hanging knee raise, but no grip work.
        assertEquals(ExerciseCatalog["hanging_knee_raise"]!!.primary, ExerciseCatalog["captains_chair_leg_raise"]!!.primary)
        assertEquals(setOf(Muscle.OBLIQUES), ExerciseCatalog["captains_chair_leg_raise"]!!.secondary)
        assertEquals(setOf(Muscle.ABS), ExerciseCatalog["bench_knee_tuck"]!!.primary)
        assertEquals(setOf(Muscle.GLUTES, Muscle.LOWER_BACK), ExerciseCatalog["reverse_plank"]!!.primary)
        assertEquals(setOf(Muscle.ABS), ExerciseCatalog["stomach_vacuum"]!!.primary)
        for (id in listOf("wrist_roller", "hand_gripper")) assertEquals(id, ExerciseCatalog["barbell_wrist_curl"]!!.primary, ExerciseCatalog[id]!!.primary)
    }

    @Test
    fun healthConnectSegmentsNameTheMovement() {
        fun segment(id: String) = ExerciseCatalog[id]!!.hcSegment
        assertEquals(ExerciseSegment.EXERCISE_SEGMENT_TYPE_LEG_PRESS, segment("single_leg_press"))
        for (id in listOf("v_squat_machine", "dumbbell_squat")) assertEquals(id, ExerciseSegment.EXERCISE_SEGMENT_TYPE_SQUAT, segment(id))
        for (id in listOf("dumbbell_split_squat", "barbell_reverse_lunge")) assertEquals(id, ExerciseSegment.EXERCISE_SEGMENT_TYPE_LUNGE, segment(id))
        assertEquals(ExerciseSegment.EXERCISE_SEGMENT_TYPE_DEADLIFT, segment("dumbbell_deadlift"))
        assertEquals(ExerciseSegment.EXERCISE_SEGMENT_TYPE_HIP_THRUST, segment("dumbbell_hip_thrust"))
        assertEquals(ExerciseSegment.EXERCISE_SEGMENT_TYPE_LEG_RAISE, segment("captains_chair_leg_raise"))
        for (id in listOf("bench_knee_tuck", "oblique_crunch")) assertEquals(id, ExerciseSegment.EXERCISE_SEGMENT_TYPE_CRUNCH, segment(id))
        assertEquals(ExerciseSegment.EXERCISE_SEGMENT_TYPE_PLANK, segment("reverse_plank"))
        // No segment names these movements: they export as generic weightlifting.
        for (id in listOf("roman_chair_side_bend", "stomach_vacuum", "wrist_roller", "hand_gripper")) assertNull(id, segment(id))
    }

    @Test
    fun noneCountsTheBodyWeight() {
        // The loaded lifts count the weight held; the core and grip work only its extra load.
        for (id in LOWER.keys) assertNull(id, ExerciseCatalog[id]!!.bodyweightFactor)
    }

    private companion object {
        val LOWER: Map<String, Pair<ExerciseKind, Equipment>> = linkedMapOf(
            "single_leg_press" to (WEIGHT_REPS to Equipment.MACHINE),
            "v_squat_machine" to (WEIGHT_REPS to Equipment.MACHINE),
            "dumbbell_squat" to (WEIGHT_REPS to Equipment.DUMBBELL),
            "dumbbell_split_squat" to (WEIGHT_REPS to Equipment.DUMBBELL),
            "barbell_reverse_lunge" to (WEIGHT_REPS to Equipment.BARBELL),
            "dumbbell_deadlift" to (WEIGHT_REPS to Equipment.DUMBBELL),
            "dumbbell_hip_thrust" to (WEIGHT_REPS to Equipment.DUMBBELL),
            "captains_chair_leg_raise" to (BODYWEIGHT_REPS to Equipment.BODYWEIGHT),
            "bench_knee_tuck" to (BODYWEIGHT_REPS to Equipment.BODYWEIGHT),
            "oblique_crunch" to (BODYWEIGHT_REPS to Equipment.BODYWEIGHT),
            "roman_chair_side_bend" to (BODYWEIGHT_REPS to Equipment.BODYWEIGHT),
            "reverse_plank" to (DURATION to Equipment.BODYWEIGHT),
            "stomach_vacuum" to (DURATION to Equipment.BODYWEIGHT),
            "wrist_roller" to (WEIGHT_REPS to Equipment.OTHER),
            "hand_gripper" to (BODYWEIGHT_REPS to Equipment.OTHER),
        )
    }
}
