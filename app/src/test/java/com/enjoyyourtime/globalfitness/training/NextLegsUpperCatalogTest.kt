package com.enjoyyourtime.globalfitness.training

import androidx.health.connect.client.records.ExerciseSegment
import com.enjoyyourtime.globalfitness.training.catalog.ExerciseAliases
import com.enjoyyourtime.globalfitness.training.catalog.ExerciseCatalog
import com.enjoyyourtime.globalfitness.training.catalog.ExerciseGuides
import com.enjoyyourtime.globalfitness.training.model.Equipment
import com.enjoyyourtime.globalfitness.training.model.ExerciseKind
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
 * The glute, hip and leg exercises and the upper-body variants added after 1.11: complete entries
 * (name, guide, search words, own animation), the way each is logged and exported, and the muscles.
 */
class NextLegsUpperCatalogTest {
    @Test
    fun everyNewEntryIsCompleteAndInTheCatalogOnce() {
        val ids = ExerciseCatalog.all.map { it.id }
        for (id in LEGS.keys + UPPER.keys) {
            assertEquals(id, 1, ids.count { it == id })
            val e = ExerciseCatalog[id]
            assertNotNull(id, e)
            assertNotNull("$id has no guide", ExerciseGuides[id])
            assertNotNull("$id has no search words", ExerciseAliases[id])
            assertTrue("$id has no animation", id in MotionCatalog.mappedIds)
            assertTrue("$id is not in the post-1.11 animations", id in nextMotions.keys)
            assertTrue("$id has no muscles", e!!.primary.isNotEmpty())
            assertFalse("$id is not a stretch", e.mobility)
        }
        assertEquals(13, LEGS.size)
        assertEquals(16, UPPER.size)
    }

    @Test
    fun kindsAndEquipmentAreTheChosenOnes() {
        for ((id, expected) in LEGS + UPPER) {
            val e = ExerciseCatalog[id]!!
            assertEquals(id, expected.first, e.kind)
            assertEquals(id, expected.second, e.equipment)
        }
    }

    @Test
    fun theGlutesHipsAndLegsWorkWhatTheyShould() {
        fun primary(id: String) = ExerciseCatalog[id]!!.primary
        for (id in listOf("clamshell", "fire_hydrant", "side_lying_leg_raise", "monster_walk", "frog_pump")) assertEquals(id, setOf(Muscle.GLUTES), primary(id))
        for (id in listOf("single_leg_hip_thrust", "b_stance_hip_thrust")) assertEquals(id, ExerciseCatalog["barbell_hip_thrust"]!!.primary, primary(id))
        assertEquals(setOf(Muscle.HAMSTRINGS), primary("glute_ham_raise"))
        assertTrue(Muscle.CALVES in ExerciseCatalog["glute_ham_raise"]!!.secondary)
        // Like the Swiss ball and suspension curls the slider curl is shared by hamstrings and glutes.
        assertEquals(ExerciseCatalog["swiss_ball_hamstring_curl"]!!.primary, primary("slider_hamstring_curl"))
        assertEquals(ExerciseCatalog["barbell_back_squat"]!!.primary, primary("box_squat"))
        assertEquals(ExerciseCatalog["barbell_romanian_deadlift"]!!.primary, primary("stiff_leg_deadlift"))
        assertEquals(setOf(Muscle.QUADS), primary("step_down"))
        assertTrue(Muscle.ADDUCTORS in ExerciseCatalog["curtsy_lunge"]!!.secondary)
    }

    @Test
    fun theUpperBodyVariantsWorkLikeTheExercisesTheyVary() {
        fun primary(id: String) = ExerciseCatalog[id]!!.primary
        for (id in listOf("spider_curl", "dumbbell_preacher_curl", "bayesian_cable_curl", "drag_curl")) assertEquals(id, setOf(Muscle.BICEPS), primary(id))
        assertEquals(ExerciseCatalog["hammer_curl"]!!.primary, primary("cross_body_hammer_curl"))
        for (id in listOf("tate_press", "dumbbell_skull_crusher", "single_arm_cable_pushdown")) assertEquals(id, setOf(Muscle.TRICEPS), primary(id))
        for (id in listOf("decline_dumbbell_press", "dumbbell_squeeze_press")) assertEquals(id, setOf(Muscle.CHEST), primary(id))
        for (id in listOf("seal_row", "meadows_row")) assertEquals(id, ExerciseCatalog["barbell_row"]!!.primary, primary(id))
        assertEquals(ExerciseCatalog["lat_pulldown_machine"]!!.primary, primary("single_arm_lat_pulldown"))
        assertEquals(ExerciseCatalog["barbell_overhead_press"]!!.primary, primary("z_press"))
        assertEquals(setOf(Muscle.SHOULDERS, Muscle.TRAPS), primary("prone_y_t_w_raise"))
        assertEquals(setOf(Muscle.TRAPS, Muscle.LATS), primary("scapular_pull_up"))
    }

    @Test
    fun healthConnectSegmentsNameTheMovement() {
        fun segment(id: String) = ExerciseCatalog[id]!!.hcSegment
        for (id in listOf("frog_pump", "single_leg_hip_thrust", "b_stance_hip_thrust")) assertEquals(id, ExerciseSegment.EXERCISE_SEGMENT_TYPE_HIP_THRUST, segment(id))
        for (id in listOf("glute_ham_raise", "slider_hamstring_curl")) assertEquals(id, ExerciseSegment.EXERCISE_SEGMENT_TYPE_LEG_CURL, segment(id))
        assertEquals(ExerciseSegment.EXERCISE_SEGMENT_TYPE_LUNGE, segment("curtsy_lunge"))
        assertEquals(ExerciseSegment.EXERCISE_SEGMENT_TYPE_SQUAT, segment("box_squat"))
        assertEquals(ExerciseSegment.EXERCISE_SEGMENT_TYPE_DEADLIFT, segment("stiff_leg_deadlift"))
        for (id in listOf("spider_curl", "dumbbell_preacher_curl", "bayesian_cable_curl", "drag_curl", "cross_body_hammer_curl")) {
            assertEquals(id, ExerciseSegment.EXERCISE_SEGMENT_TYPE_ARM_CURL, segment(id))
        }
        for (id in listOf("tate_press", "dumbbell_skull_crusher")) assertEquals(id, ExerciseSegment.EXERCISE_SEGMENT_TYPE_DUMBBELL_TRICEPS_EXTENSION_TWO_ARM, segment(id))
        assertEquals(ExerciseSegment.EXERCISE_SEGMENT_TYPE_SINGLE_ARM_TRICEPS_EXTENSION, segment("single_arm_cable_pushdown"))
        for (id in listOf("decline_dumbbell_press", "dumbbell_squeeze_press")) assertEquals(id, ExerciseSegment.EXERCISE_SEGMENT_TYPE_BENCH_PRESS, segment(id))
        assertEquals(ExerciseSegment.EXERCISE_SEGMENT_TYPE_LAT_PULL_DOWN, segment("single_arm_lat_pulldown"))
        assertEquals(ExerciseSegment.EXERCISE_SEGMENT_TYPE_BARBELL_SHOULDER_PRESS, segment("z_press"))
        // No segment names these movements: they export as generic weightlifting.
        val unnamed = listOf(
            "clamshell", "fire_hydrant", "side_lying_leg_raise", "monster_walk", "step_down", "seal_row", "meadows_row",
            "prone_y_t_w_raise", "scapular_pull_up",
        )
        for (id in unnamed) assertNull(id, segment(id))
    }

    @Test
    fun onlyTheScapularPullUpCountsTheBodyWeight() {
        // It lifts the whole hanging body, like a pull-up; the floor, band and bench work counts only extra load.
        assertEquals(ExerciseCatalog["pull_up"]!!.bodyweightFactor, ExerciseCatalog["scapular_pull_up"]!!.bodyweightFactor)
        for (id in LEGS.keys + UPPER.keys - "scapular_pull_up") assertNull(id, ExerciseCatalog[id]!!.bodyweightFactor)
    }

    private companion object {
        val LEGS: Map<String, Pair<ExerciseKind, Equipment>> = linkedMapOf(
            "clamshell" to (ExerciseKind.BODYWEIGHT_REPS to Equipment.BAND),
            "fire_hydrant" to (ExerciseKind.BODYWEIGHT_REPS to Equipment.BODYWEIGHT),
            "side_lying_leg_raise" to (ExerciseKind.BODYWEIGHT_REPS to Equipment.BODYWEIGHT),
            "monster_walk" to (ExerciseKind.BODYWEIGHT_REPS to Equipment.BAND),
            "frog_pump" to (ExerciseKind.BODYWEIGHT_REPS to Equipment.BODYWEIGHT),
            "single_leg_hip_thrust" to (ExerciseKind.BODYWEIGHT_REPS to Equipment.BODYWEIGHT),
            "b_stance_hip_thrust" to (ExerciseKind.WEIGHT_REPS to Equipment.BARBELL),
            "curtsy_lunge" to (ExerciseKind.WEIGHT_REPS to Equipment.DUMBBELL),
            "glute_ham_raise" to (ExerciseKind.BODYWEIGHT_REPS to Equipment.BODYWEIGHT),
            "slider_hamstring_curl" to (ExerciseKind.BODYWEIGHT_REPS to Equipment.OTHER),
            "box_squat" to (ExerciseKind.WEIGHT_REPS to Equipment.BARBELL),
            "stiff_leg_deadlift" to (ExerciseKind.WEIGHT_REPS to Equipment.BARBELL),
            "step_down" to (ExerciseKind.BODYWEIGHT_REPS to Equipment.BODYWEIGHT),
        )
        val UPPER: Map<String, Pair<ExerciseKind, Equipment>> = linkedMapOf(
            "spider_curl" to (ExerciseKind.WEIGHT_REPS to Equipment.DUMBBELL),
            "dumbbell_preacher_curl" to (ExerciseKind.WEIGHT_REPS to Equipment.DUMBBELL),
            "bayesian_cable_curl" to (ExerciseKind.WEIGHT_REPS to Equipment.CABLE),
            "drag_curl" to (ExerciseKind.WEIGHT_REPS to Equipment.BARBELL),
            "cross_body_hammer_curl" to (ExerciseKind.WEIGHT_REPS to Equipment.DUMBBELL),
            "tate_press" to (ExerciseKind.WEIGHT_REPS to Equipment.DUMBBELL),
            "dumbbell_skull_crusher" to (ExerciseKind.WEIGHT_REPS to Equipment.DUMBBELL),
            "single_arm_cable_pushdown" to (ExerciseKind.WEIGHT_REPS to Equipment.CABLE),
            "decline_dumbbell_press" to (ExerciseKind.WEIGHT_REPS to Equipment.DUMBBELL),
            "dumbbell_squeeze_press" to (ExerciseKind.WEIGHT_REPS to Equipment.DUMBBELL),
            "seal_row" to (ExerciseKind.WEIGHT_REPS to Equipment.BARBELL),
            "meadows_row" to (ExerciseKind.WEIGHT_REPS to Equipment.BARBELL),
            "single_arm_lat_pulldown" to (ExerciseKind.WEIGHT_REPS to Equipment.CABLE),
            "z_press" to (ExerciseKind.WEIGHT_REPS to Equipment.BARBELL),
            "prone_y_t_w_raise" to (ExerciseKind.WEIGHT_REPS to Equipment.DUMBBELL),
            "scapular_pull_up" to (ExerciseKind.BODYWEIGHT_REPS to Equipment.BODYWEIGHT),
        )
    }
}
