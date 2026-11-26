package com.enjoyyourtime.globalfitness.ui.training.motion

import com.enjoyyourtime.globalfitness.training.catalog.ExerciseCatalog
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.acos

/**
 * The form points of the hinges, lunges, pulls, dips and kicks that once read wrong: soft knees in the
 * Romanian deadlifts, the weight on the front of the legs (never through a thigh or a shin), lunges deep
 * enough with the back knee under the hips, the chin over the bar at the top of a pull-up, dips to upper
 * arms level, a close-grip pulldown that keeps the hands out of the head, a dead hang on straight arms
 * and a roundhouse kick that really extends.
 */
class MotionHingePullTest {
    private val motions: Map<String, Motion> = ExerciseCatalog.all.associate { it.id to requireNotNull(MotionCatalog.forId(it.id)) }

    private fun poses(id: String): List<Pose> {
        val m = motions.getValue(id)
        return List(SAMPLES) { m.frame(m.duration * it / SAMPLES).pose }
    }

    /** The pose at the other end of a repetition (driver 1). */
    private fun far(id: String): Pose {
        val m = motions.getValue(id)
        return m.frame(requireNotNull(m.track).keys.first { it.value == 1f }.time).pose
    }

    private fun flexion(a: V3, b: V3, c: V3): Float = 180f - deg(acos(((a - b).unit() dot (c - b).unit()).coerceIn(-1f, 1f)))

    private fun knee(leg: LegPose) = flexion(leg.hip, leg.knee, leg.ankle)

    private fun elbow(arm: ArmPose) = flexion(arm.shoulder, arm.elbow, arm.hand)

    @Test
    fun romanianDeadliftsKeepTheKneesSoft() {
        for (id in listOf("barbell_romanian_deadlift", "dumbbell_romanian_deadlift", "smith_romanian_deadlift")) {
            val worst = poses(id).maxOf { p -> Side.entries.maxOf { knee(p.leg(it)) } }
            assertTrue("$id: the knees bend $worst° (a hinge keeps them soft, ≤ 30°)", worst <= 30f)
            // Deep enough: the weight goes below the knees.
            val bottom = far(id)
            assertTrue("$id: the weight stops above the knees", bottom.arm(Side.NEAR).hand.y < bottom.leg(Side.NEAR).knee.y + 0.02f)
        }
        val standing = poses("single_leg_romanian_deadlift").maxOf { knee(it.leg(Side.NEAR)) }
        assertTrue("single_leg_romanian_deadlift: the standing knee bends $standing°", standing <= 30f)
    }

    @Test
    fun barsStayOnTheFrontOfTheLegs() {
        val bars = mapOf(
            "barbell_deadlift" to Kit.BAR_RADIUS,
            "sumo_deadlift" to Kit.BAR_RADIUS,
            "rack_pull" to Kit.BAR_RADIUS,
            "barbell_romanian_deadlift" to Kit.BAR_RADIUS,
            "smith_romanian_deadlift" to Kit.BAR_RADIUS,
            "dumbbell_romanian_deadlift" to 0.068f,
            "pendlay_row" to Kit.BAR_RADIUS,
            "barbell_shrug" to Kit.BAR_RADIUS,
        )
        for ((id, radius) in bars) {
            for (p in poses(id)) {
                val bar = (p.arm(Side.NEAR).hand + p.arm(Side.FAR).hand) * 0.5f
                for (side in Side.entries) {
                    val gap = legClearance(bar, radius, p.leg(side), flat = true)
                    assertTrue("$id: the bar sinks ${-gap * 1000} mm into the $side leg", gap > -TOUCH)
                }
            }
        }
        for (p in poses("kettlebell_deadlift")) {
            val grip = (p.arm(Side.NEAR).hand + p.arm(Side.FAR).hand) * 0.5f
            for (side in Side.entries) {
                assertTrue("kettlebell_deadlift: a hand sinks into the $side leg", legClearance(p.arm(side).hand, BodySize.FIST_RADIUS, p.leg(side)) > -TOUCH)
                assertTrue("kettlebell_deadlift: the bell sinks into the $side leg", legClearance(grip - V3.Y * 0.17f, 0.1f, p.leg(side)) > -TOUCH)
            }
        }
    }

    @Test
    fun lungesReachBothKneesBentWithTheBackKneeUnderTheHips() {
        val bottoms = listOf("barbell_lunge", "dumbbell_lunge", "bodyweight_lunge").associateWith { far(it) } +
            ("walking_lunge" to poses("walking_lunge").minBy { it.pelvis.y })
        for ((id, p) in bottoms) {
            val front = p.leg(Side.entries.maxBy { p.leg(it).ankle.x })
            val back = p.leg(Side.entries.minBy { p.leg(it).ankle.x })
            assertTrue("$id: front knee ${knee(front)}°", knee(front) in 70f..110f)
            assertTrue("$id: back knee ${knee(back)}°", knee(back) in 70f..115f)
            assertTrue("$id: the back knee is ${(back.knee.x - p.pelvis.x) * 100} cm in front of the hips", back.knee.x < p.pelvis.x + 0.06f)
            val clearance = back.knee.y - BodySize.KNEE_RADIUS
            assertTrue("$id: the back knee is ${clearance * 100} cm off the floor", clearance in 0.01f..0.08f)
        }
    }

    @Test
    fun pullUpsBringTheChinOverTheBar() {
        for (id in listOf("pull_up", "chin_up", "neutral_grip_pull_up", "assisted_pull_up_machine", "assisted_chin_up_machine")) {
            val p = far(id)
            val bar = p.arm(Side.NEAR).hand.y
            val chin = p.head - p.headBasis.u * (BodySize.HEAD_RADIUS * 0.8f) + p.headBasis.f * (BodySize.HEAD_RADIUS * 0.5f)
            assertTrue("$id: the chin stops ${(bar - chin.y) * 100} cm under the bar", chin.y > bar + 0.01f)
        }
        val hang = poses("dead_hang").maxOf { p -> Side.entries.maxOf { elbow(p.arm(it)) } }
        assertTrue("dead_hang: the elbows bend $hang°", hang <= 20f)
    }

    @Test
    fun ringDipsGoToUpperArmsLevel() {
        val p = far("ring_dip")
        for (side in Side.entries) {
            val a = p.arm(side)
            assertTrue("ring_dip: the $side elbow is ${(a.elbow.y - a.shoulder.y) * 100} cm from shoulder height", abs(a.elbow.y - a.shoulder.y) < 0.07f)
        }
    }

    @Test
    fun closeGripPulldownKeepsTheHandsOutOfTheHead() {
        for (p in poses("close_grip_lat_pulldown")) {
            for (side in Side.entries) {
                val a = p.arm(side)
                val d = minOf(segmentDistance(p.head, a.elbow, a.hand), segmentDistance(p.head, a.shoulder, a.elbow))
                assertTrue("close_grip_lat_pulldown: the $side arm passes ${d * 100} cm from the head's centre", d > BodySize.HEAD_RADIUS + BodySize.ELBOW_RADIUS - 0.01f)
                assertTrue("close_grip_lat_pulldown: the $side elbow crosses the midline", a.elbow.z * side.sign > 0.05f)
            }
        }
    }

    @Test
    fun roundhouseKickExtendsTheLeg() {
        val straightest = poses("bag_kicks").minOf { knee(it.leg(Side.NEAR)) }
        assertTrue("bag_kicks: the kicking knee never opens past $straightest°", straightest <= 35f)
    }

    private fun segmentDistance(p: V3, a: V3, b: V3): Float {
        val ab = b - a
        val t = (((p - a) dot ab) / (ab dot ab).coerceAtLeast(1e-6f)).coerceIn(0f, 1f)
        return p.distanceTo(a + ab * t)
    }

    private companion object {
        const val SAMPLES = 120

        /** How far a weight may press into a leg and still read as touching it. */
        const val TOUCH = 0.01f
    }
}
