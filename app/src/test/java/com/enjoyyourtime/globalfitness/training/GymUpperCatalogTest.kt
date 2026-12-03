package com.enjoyyourtime.globalfitness.training

import androidx.health.connect.client.records.ExerciseSegment
import com.enjoyyourtime.globalfitness.training.catalog.ExerciseAliases
import com.enjoyyourtime.globalfitness.training.catalog.ExerciseCatalog
import com.enjoyyourtime.globalfitness.training.catalog.ExerciseGuides
import com.enjoyyourtime.globalfitness.training.model.Equipment
import com.enjoyyourtime.globalfitness.training.model.ExerciseKind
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
 * The everyday chest, back, shoulder and arm exercises added after 1.13: complete entries (name,
 * guide, search words, own animation), the way each is logged and exported, and muscles that match
 * the exercise each one varies.
 */
class GymUpperCatalogTest {
    @Test
    fun everyNewEntryIsCompleteAndInTheCatalogOnce() {
        val ids = ExerciseCatalog.all.map { it.id }
        for (id in UPPER.keys) {
            assertEquals(id, 1, ids.count { it == id })
            val e = ExerciseCatalog[id]
            assertNotNull(id, e)
            assertNotNull("$id has no guide", ExerciseGuides[id])
            assertNotNull("$id has no search words", ExerciseAliases[id])
            assertTrue("$id has no animation", id in MotionCatalog.mappedIds)
            assertTrue("$id is not in the post-1.13 animations", id in typicalMotions.keys)
            assertTrue("$id has no muscles", e!!.primary.isNotEmpty())
            assertFalse("$id is not a stretch", e.mobility)
        }
        assertEquals(20, UPPER.size)
    }

    @Test
    fun kindsAndEquipmentAreTheChosenOnes() {
        for ((id, expected) in UPPER) {
            val e = ExerciseCatalog[id]!!
            assertEquals(id, expected.first, e.kind)
            assertEquals(id, expected.second, e.equipment)
        }
    }

    @Test
    fun theVariantsWorkLikeTheExercisesTheyVary() {
        fun same(id: String, base: String) {
            val e = ExerciseCatalog[id]!!
            val b = ExerciseCatalog[base]!!
            assertEquals("$id primary like $base", b.primary, e.primary)
            assertEquals("$id secondary like $base", b.secondary, e.secondary)
        }
        same("machine_decline_chest_press", "machine_chest_press")
        same("wide_push_up", "push_up")
        same("behind_neck_lat_pulldown", "lat_pulldown_machine")
        same("wide_grip_seated_cable_row", "seated_cable_row")
        same("dumbbell_bent_over_row", "barbell_row")
        same("reverse_grip_barbell_row", "barbell_row")
        same("wide_grip_pull_up", "pull_up")
        same("iso_lateral_row", "machine_row")
        same("iso_lateral_lat_pulldown", "lat_pulldown_machine")
        same("behind_neck_press", "barbell_overhead_press")
        same("dumbbell_upright_row", "barbell_upright_row")
        same("cable_triceps_kickback", "dumbbell_triceps_kickback")
        same("reverse_grip_triceps_pushdown", "cable_triceps_pushdown")
        same("high_cable_curl", "cable_curl")
        for (id in listOf("barbell_front_raise", "plate_front_raise", "cable_front_raise")) same(id, "dumbbell_front_raise")
        // The rotator cuff counts as the shoulders, like the band external rotation.
        for (id in listOf("cable_external_rotation", "side_lying_external_rotation")) same(id, "band_external_rotation")
        assertEquals(setOf(Muscle.TRICEPS), ExerciseCatalog["ez_bar_overhead_triceps_extension"]!!.primary)
        assertEquals(emptySet<Muscle>(), ExerciseCatalog["ez_bar_overhead_triceps_extension"]!!.secondary)
    }

    @Test
    fun healthConnectSegmentsNameTheMovement() {
        fun segment(id: String) = ExerciseCatalog[id]!!.hcSegment
        assertEquals(ExerciseSegment.EXERCISE_SEGMENT_TYPE_BENCH_PRESS, segment("machine_decline_chest_press"))
        for (id in listOf("behind_neck_lat_pulldown", "iso_lateral_lat_pulldown")) assertEquals(id, ExerciseSegment.EXERCISE_SEGMENT_TYPE_LAT_PULL_DOWN, segment(id))
        assertEquals(ExerciseSegment.EXERCISE_SEGMENT_TYPE_DUMBBELL_ROW, segment("dumbbell_bent_over_row"))
        assertEquals(ExerciseSegment.EXERCISE_SEGMENT_TYPE_PULL_UP, segment("wide_grip_pull_up"))
        assertEquals(ExerciseSegment.EXERCISE_SEGMENT_TYPE_BARBELL_SHOULDER_PRESS, segment("behind_neck_press"))
        for (id in listOf("barbell_front_raise", "plate_front_raise", "cable_front_raise")) assertEquals(id, ExerciseSegment.EXERCISE_SEGMENT_TYPE_FRONT_RAISE, segment(id))
        assertEquals(ExerciseSegment.EXERCISE_SEGMENT_TYPE_ARM_CURL, segment("high_cable_curl"))
        for (id in listOf("reverse_grip_triceps_pushdown", "ez_bar_overhead_triceps_extension")) {
            assertEquals(id, ExerciseSegment.EXERCISE_SEGMENT_TYPE_DOUBLE_ARM_TRICEPS_EXTENSION, segment(id))
        }
        assertEquals(ExerciseSegment.EXERCISE_SEGMENT_TYPE_SINGLE_ARM_TRICEPS_EXTENSION, segment("cable_triceps_kickback"))
        // No segment names these movements (like the push-up and the barbell, cable and machine rows): weightlifting.
        val unnamed = listOf(
            "wide_push_up", "wide_grip_seated_cable_row", "reverse_grip_barbell_row", "iso_lateral_row", "dumbbell_upright_row",
            "cable_external_rotation", "side_lying_external_rotation",
        )
        for (id in unnamed) assertNull(id, segment(id))
    }

    @Test
    fun onlyThePushUpAndPullUpVariantsCountTheBodyWeight() {
        assertEquals(ExerciseCatalog["push_up"]!!.bodyweightFactor, ExerciseCatalog["wide_push_up"]!!.bodyweightFactor)
        assertEquals(ExerciseCatalog["pull_up"]!!.bodyweightFactor, ExerciseCatalog["wide_grip_pull_up"]!!.bodyweightFactor)
        for (id in UPPER.keys - setOf("wide_push_up", "wide_grip_pull_up")) assertNull(id, ExerciseCatalog[id]!!.bodyweightFactor)
    }

    private companion object {
        val UPPER: Map<String, Pair<ExerciseKind, Equipment>> = linkedMapOf(
            "machine_decline_chest_press" to (ExerciseKind.WEIGHT_REPS to Equipment.MACHINE),
            "wide_push_up" to (ExerciseKind.BODYWEIGHT_REPS to Equipment.BODYWEIGHT),
            "behind_neck_lat_pulldown" to (ExerciseKind.WEIGHT_REPS to Equipment.CABLE),
            "wide_grip_seated_cable_row" to (ExerciseKind.WEIGHT_REPS to Equipment.CABLE),
            "dumbbell_bent_over_row" to (ExerciseKind.WEIGHT_REPS to Equipment.DUMBBELL),
            "reverse_grip_barbell_row" to (ExerciseKind.WEIGHT_REPS to Equipment.BARBELL),
            "wide_grip_pull_up" to (ExerciseKind.BODYWEIGHT_REPS to Equipment.BODYWEIGHT),
            "iso_lateral_row" to (ExerciseKind.WEIGHT_REPS to Equipment.MACHINE),
            "iso_lateral_lat_pulldown" to (ExerciseKind.WEIGHT_REPS to Equipment.MACHINE),
            "behind_neck_press" to (ExerciseKind.WEIGHT_REPS to Equipment.BARBELL),
            "barbell_front_raise" to (ExerciseKind.WEIGHT_REPS to Equipment.BARBELL),
            "plate_front_raise" to (ExerciseKind.WEIGHT_REPS to Equipment.OTHER),
            "cable_front_raise" to (ExerciseKind.WEIGHT_REPS to Equipment.CABLE),
            "dumbbell_upright_row" to (ExerciseKind.WEIGHT_REPS to Equipment.DUMBBELL),
            "cable_external_rotation" to (ExerciseKind.WEIGHT_REPS to Equipment.CABLE),
            "side_lying_external_rotation" to (ExerciseKind.WEIGHT_REPS to Equipment.DUMBBELL),
            "high_cable_curl" to (ExerciseKind.WEIGHT_REPS to Equipment.CABLE),
            "reverse_grip_triceps_pushdown" to (ExerciseKind.WEIGHT_REPS to Equipment.CABLE),
            "ez_bar_overhead_triceps_extension" to (ExerciseKind.WEIGHT_REPS to Equipment.BARBELL),
            "cable_triceps_kickback" to (ExerciseKind.WEIGHT_REPS to Equipment.CABLE),
        )
    }
}
