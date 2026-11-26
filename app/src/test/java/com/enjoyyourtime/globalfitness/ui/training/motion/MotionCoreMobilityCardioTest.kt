package com.enjoyyourtime.globalfitness.ui.training.motion

import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.acos

/**
 * Invariants of the core, mobility, cardio and sports animations that once read wrong: walks and
 * runs that crouched, the mountain climber that knelt, the Turkish get-up that never stood up, the
 * tuck planche with bent arms, the deep squat with the forearms through the thighs, the downward dog
 * with bent knees and elbows.
 */
class MotionCoreMobilityCardioTest {
    private fun motion(id: String): Motion = requireNotNull(MotionCatalog.forId(id)) { "no motion for $id" }

    private fun frames(id: String, samples: Int = 96): List<Frame> {
        val m = motion(id)
        return List(samples) { i -> m.frame(m.duration * i / samples) }
    }

    private fun bend(a: V3, b: V3, c: V3): Float =
        180f - deg(acos(((a - b).unit() dot (c - b).unit()).coerceIn(-1f, 1f)))

    private fun knee(f: Frame, side: Side): Float = f.pose.leg(side).let { bend(it.hip, it.knee, it.ankle) }

    private fun elbow(f: Frame, side: Side): Float = f.pose.arm(side).let { bend(it.shoulder, it.elbow, it.wrist) }

    /**
     * Stance knee bend whenever a foot is flat on its surface (sloping [slope] degrees) under the
     * hips: the ankle within [near] m ahead or behind the pelvis.
     */
    private fun stanceKnees(id: String, slope: Float = 0f, near: Float = 0.06f): List<Float> {
        val all = frames(id, 240)
        val low = all.minOf { f -> Side.entries.minOf { f.pose.leg(it).ankle.y } }
        return all.flatMap { f ->
            Side.entries.filter { side ->
                val leg = f.pose.leg(side)
                val tilt = deg(kotlin.math.atan2(leg.toe.y - leg.heel.y, leg.toe.x - leg.heel.x))
                abs(tilt - slope) < 2f && leg.ankle.y < low + 0.04f && abs(leg.ankle.x - f.pose.pelvis.x) < near
            }.map { knee(f, it) }
        }
    }

    @Test
    fun walksStayTallOverTheStanceFoot() {
        for (id in listOf("outdoor_walk", "hiking", "nordic_walking", "treadmill_walk", "incline_treadmill_walk", "farmers_carry", "suitcase_carry")) {
            val knees = stanceKnees(id, slope = if (id == "incline_treadmill_walk") 10f else 0f)
            assertTrue("$id: no frame with a foot under the hips", knees.isNotEmpty())
            assertTrue("$id: stance knee bent ${knees.max()}° at mid-stance (crouched walk)", knees.max() <= 22f)
        }
    }

    @Test
    fun runsBendTheStanceKneeModerately() {
        for (id in listOf("treadmill", "outdoor_run", "curved_treadmill")) {
            val knees = stanceKnees(id)
            assertTrue("$id: no frame with a foot under the hips", knees.isNotEmpty())
            assertTrue("$id: stance knee bent ${knees.max()}° at mid-stance (crouched run)", knees.max() <= 38f)
        }
    }

    @Test
    fun ropeJumpsLandOnSoftKnees() {
        for (id in listOf("jump_rope", "double_unders")) {
            val worst = frames(id).maxOf { f -> Side.entries.maxOf { knee(f, it) } }
            assertTrue("$id: knees bent $worst°", worst <= 36f)
        }
    }

    @Test
    fun mountainClimberNeverKneels() {
        for ((i, f) in frames("mountain_climber", 240).withIndex()) {
            val low = Side.entries.count { f.pose.leg(it).knee.y - BodySize.KNEE_RADIUS < 0.1f }
            assertTrue("mountain_climber frame $i: both knees by the floor", low < 2)
        }
    }

    @Test
    fun turkishGetUpLiesDownStandsUpAndKeepsTheBellOverhead() {
        val all = frames("turkish_get_up", 240)
        assertTrue("never lies down", all.any { it.pose.pelvis.y < 0.13f })
        assertTrue("never kneels on the far knee", all.any { it.pose.leg(Side.FAR).knee.y < BodySize.KNEE_RADIUS + 0.02f && it.pose.pelvis.y > 0.4f })
        assertTrue("never stands up", all.any { f -> f.pose.pelvis.y > 0.9f && Side.entries.all { knee(f, it) < 25f } })
        for (f in all) {
            val arm = f.pose.arm(Side.NEAR)
            assertTrue("the bell arm leaves the vertical", abs(arm.hand.x - arm.shoulder.x) < 0.02f && abs(arm.hand.z - arm.shoulder.z) < 0.02f && arm.hand.y > arm.shoulder.y + 0.5f)
        }
    }

    @Test
    fun tuckPlancheHoldsOnStraightArmsWithTheFeetUp() {
        for (f in frames("tuck_planche")) {
            for (side in Side.entries) {
                assertTrue("tuck_planche elbow bent ${elbow(f, side)}°", elbow(f, side) < 15f)
                assertTrue("tuck_planche feet down", f.pose.leg(side).ankle.y > 0.2f)
            }
            assertTrue("tuck_planche shoulders behind the hands", f.pose.arm(Side.NEAR).shoulder.x > f.pose.arm(Side.NEAR).hand.x + 0.15f)
        }
    }

    @Test
    fun deepSquatElbowsStayOutOfTheThighs() {
        for (f in frames("deep_squat_hold")) {
            for (side in Side.entries) {
                val arm = f.pose.arm(side)
                val leg = f.pose.leg(side)
                val gap = segmentDistance(arm.elbow, arm.wrist, leg.hip, leg.knee)
                assertTrue("deep_squat_hold $side forearm inside the thigh (${gap} m)", gap > 0.09f)
                // Hands up at the chest, not down in front of the knees.
                assertTrue("deep_squat_hold hands low", arm.hand.y > leg.knee.y + 0.1f)
            }
        }
    }

    @Test
    fun downwardDogKeepsArmsAndLegsLong() {
        for (f in frames("downward_dog")) {
            for (side in Side.entries) {
                assertTrue("downward_dog elbow ${elbow(f, side)}°", elbow(f, side) < 18f)
            }
            // The heels pedal one at a time: the other leg stays long.
            assertTrue("downward_dog both knees bent", Side.entries.minOf { knee(f, it) } < 16f)
        }
    }

    /** Closest distance between segments [p1]-[q1] and [p2]-[q2]. */
    private fun segmentDistance(p1: V3, q1: V3, p2: V3, q2: V3): Float {
        var best = Float.MAX_VALUE
        for (i in 0..40) {
            val a = lerp(p1, q1, i / 40f)
            for (j in 0..40) best = minOf(best, a.distanceTo(lerp(p2, q2, j / 40f)))
        }
        return best
    }
}
