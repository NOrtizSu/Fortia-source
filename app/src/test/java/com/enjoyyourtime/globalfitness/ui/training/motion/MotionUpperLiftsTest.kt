package com.enjoyyourtime.globalfitness.ui.training.motion

import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.atan2
import kotlin.math.sqrt

/**
 * Form checks for the presses, flyes, dips, arm work and the Olympic, kettlebell and strongman lifts
 * (round of fixes after the animation audit): each test pins a number that the audit found wrong, so
 * the animation keeps reading as the exercise done well.
 */
class MotionUpperLiftsTest {
    private fun motion(id: String): Motion = requireNotNull(MotionCatalog.forId(id)) { "no motion for $id" }

    /** The pose at the other end of a repetition (driver 1). */
    private fun end(id: String): Pose {
        val m = motion(id)
        return m.frame(requireNotNull(m.track).keys.first { it.value == 1f }.time).pose
    }

    private fun start(id: String): Pose = motion(id).frame(0f).pose

    private fun poses(id: String, samples: Int = 120): List<Pose> {
        val m = motion(id)
        return List(samples) { m.frame(m.duration * it / samples).pose }
    }

    @Test
    fun dipsGoDownUntilTheUpperArmsAreLevel() {
        for (id in listOf("parallel_bar_dip", "assisted_dip_machine")) {
            val pose = end(id)
            for (side in Side.entries) {
                val a = pose.arm(side)
                val up = a.elbow - a.shoulder
                val level = deg(atan2(up.y, sqrt(up.x * up.x + up.z * up.z)))
                assertTrue("$id: the $side upper arm is $level° from level at the bottom", abs(level) <= 15f)
                // The forearm stays upright over the hand (not lying on the bar).
                assertTrue("$id: the $side elbow sinks to the bar", a.elbow.y > a.hand.y + 0.15f)
            }
        }
    }

    @Test
    fun fliesBringTheHandsTogether() {
        for (id in listOf("pec_deck", "cable_fly", "cable_crossover", "low_cable_crossover")) {
            val pose = end(id)
            val gap = pose.arm(Side.NEAR).hand.distanceTo(pose.arm(Side.FAR).hand)
            assertTrue("$id: the hands stop %.0f cm apart".format(gap * 100), gap <= 0.15f)
        }
    }

    @Test
    fun pressesAndRowsReachStraightArms() {
        val straight = mapOf("seated_dip_machine" to end("seated_dip_machine"), "band_chest_press" to end("band_chest_press"), "band_row" to start("band_row"))
        for ((id, pose) in straight) {
            for (side in Side.entries) {
                val e = elbowFlex(pose.arm(side))
                assertTrue("$id: the $side elbow is still bent $e° where the arm should be straight", e <= 25f)
            }
        }
    }

    @Test
    fun theFrontRackHoldsTheElbowsForwardBelowTheShoulders() {
        // When each lift holds the load in the rack: at the start of the presses, stood up after the cleans.
        val racks = mapOf("push_press" to 0f, "thruster" to 0f, "push_jerk" to 0f, "split_jerk" to 0f, "dumbbell_thruster" to 0f, "power_clean" to 2.4f, "clean_and_jerk" to 2.2f)
        for ((id, time) in racks) {
            val pose = motion(id).frame(time).pose
            for (side in Side.entries) {
                val a = pose.arm(side)
                val forward = (a.elbow - a.shoulder) dot pose.upper.f
                assertTrue("$id: the $side elbow is only ${forward * 100} cm in front of the shoulder in the rack", forward >= 0.15f)
                assertTrue("$id: the $side elbow is above the shoulder in the rack", a.elbow.y < a.shoulder.y)
                assertTrue("$id: the $side hand is not at the shoulder in the rack", abs(a.hand.y - a.shoulder.y) <= 0.12f)
            }
        }
    }

    @Test
    fun olympicBarsPassInFrontOfTheLegs() {
        val lifts = listOf("power_clean", "hang_clean", "power_snatch", "squat_clean", "hang_power_snatch", "squat_snatch", "clean_pull", "snatch_pull", "clean_and_jerk")
        for (id in lifts) {
            val m = motion(id)
            var worst = 0f
            var at = 0f
            for (i in 0 until 120) {
                val t = m.duration * i / 120
                val pose = m.frame(t).pose
                val a = pose.arm(Side.NEAR).hand
                val b = pose.arm(Side.FAR).hand
                for (side in Side.entries) {
                    val leg = pose.leg(side)
                    val sink = maxOf(
                        BodySize.THIGH_RADIUS + Kit.BAR_RADIUS - segmentDistance(a, b, leg.hip, leg.knee),
                        SHIN_RADIUS + Kit.BAR_RADIUS - segmentDistance(a, b, leg.knee, leg.ankle),
                    )
                    if (sink > worst) {
                        worst = sink
                        at = t
                    }
                }
            }
            // Contact (the bar brushing the shins and thighs) is right; a bar through a leg is not.
            assertTrue("$id %.2f s: the bar sinks %.0f mm into a leg".format(at, worst * 1000), worst <= 0.035f)
        }
    }

    @Test
    fun splitJerksCatchHighWithTheBackKneeBent() {
        for (id in listOf("split_jerk", "clean_and_jerk")) {
            val pose = poses(id).maxBy { it.leg(Side.NEAR).ankle.x - it.leg(Side.FAR).ankle.x }
            val front = pose.leg(Side.NEAR)
            val back = pose.leg(Side.FAR)
            assertTrue("$id: the feet do not split", front.ankle.x - back.ankle.x > 0.7f)
            assertTrue("$id: the front knee bends ${kneeFlex(front)}° (a lunge, not a split catch)", kneeFlex(front) <= 75f)
            assertTrue("$id: the back knee is straight", kneeFlex(back) >= 20f)
            assertTrue("$id: the back knee is nearly on the floor", back.knee.y >= 0.25f)
            assertTrue("$id: the back knee is in front of the hip", back.knee.x < back.hip.x)
        }
    }

    @Test
    fun theHaloGoesRoundTheHeadNotThroughIt() {
        for (pose in poses("kettlebell_halo")) {
            for (side in Side.entries) {
                val a = pose.arm(side)
                val d = minOf(segmentDistance(a.shoulder, a.elbow, pose.head, pose.head), segmentDistance(a.elbow, a.hand, pose.head, pose.head))
                assertTrue("kettlebell_halo: the $side arm passes %.0f cm from the centre of the head".format(d * 100), d >= BodySize.HEAD_RADIUS + 0.04f)
            }
        }
    }

    @Test
    fun wristCurlsRestTheForearmsOnTheThighs() {
        for (id in listOf("barbell_wrist_curl", "barbell_reverse_wrist_curl", "dumbbell_wrist_curl", "dumbbell_reverse_wrist_curl")) {
            for (pose in poses(id, 24)) {
                for (side in Side.entries) {
                    val a = pose.arm(side)
                    val leg = pose.leg(side)
                    for ((name, joint) in listOf("elbow" to a.elbow, "wrist" to a.wrist)) {
                        val d = segmentDistance(joint, joint, leg.hip, leg.knee + (leg.knee - leg.hip).unit() * 0.1f)
                        assertTrue("$id: the $side $name floats %.0f cm off the thigh".format(d * 100), d <= BodySize.THIGH_RADIUS + BodySize.WRIST_RADIUS + 0.02f)
                    }
                }
            }
        }
    }

    @Test
    fun pikePushUpBringsTheHeadDownToTheFloor() {
        val top = start("pike_push_up")
        val bottom = end("pike_push_up")
        assertTrue("pike_push_up: the arms are not straight at the top", Side.entries.all { elbowFlex(top.arm(it)) <= 15f })
        assertTrue("pike_push_up: the head only drops ${(top.head.y - bottom.head.y) * 100} cm", top.head.y - bottom.head.y >= 0.2f)
        assertTrue("pike_push_up: the head stays ${(bottom.head.y - BodySize.HEAD_RADIUS) * 100} cm off the floor", bottom.head.y - BodySize.HEAD_RADIUS <= 0.1f)
    }

    @Test
    fun landmineRotationSweepsHipToHipWithLongArms() {
        val all = poses("landmine_rotation", 60)
        val ends = all.map { (it.arm(Side.NEAR).hand + it.arm(Side.FAR).hand) * 0.5f }
        assertTrue("landmine_rotation: the bar end rises and falls only ${(ends.maxOf { it.y } - ends.minOf { it.y }) * 100} cm", ends.maxOf { it.y } - ends.minOf { it.y } >= 0.35f)
        assertTrue("landmine_rotation: the bar end sweeps only ${(ends.maxOf { it.z } - ends.minOf { it.z }) * 100} cm across", ends.maxOf { it.z } - ends.minOf { it.z } >= 0.5f)
        for (pose in all) for (side in Side.entries) assertTrue("landmine_rotation: the $side elbow bends ${elbowFlex(pose.arm(side))}°", elbowFlex(pose.arm(side)) <= 55f)
    }

    @Test
    fun overheadCarryWalksTallWithTheArmLocked() {
        val all = poses("kettlebell_overhead_carry", 88)
        val straightest = all.minOf { p -> Side.entries.minOf { kneeFlex(p.leg(it)) } }
        assertTrue("kettlebell_overhead_carry: the stance knee never straightens past $straightest°", straightest <= 22f)
        for (pose in all) assertTrue("kettlebell_overhead_carry: the overhead elbow bends ${elbowFlex(pose.arm(Side.NEAR))}°", elbowFlex(pose.arm(Side.NEAR)) <= 20f)
    }

    @Test
    fun kettlebellCleanStartsFromTheHike() {
        val pose = start("kettlebell_clean")
        val hand = pose.arm(Side.NEAR).hand
        assertTrue("kettlebell_clean: the bell does not start back between the legs", hand.x < pose.leg(Side.NEAR).knee.x - 0.05f)
        assertTrue("kettlebell_clean: the start is not hinged", pose.upper.u.x > 0.5f)
    }

    private fun elbowFlex(a: ArmPose): Float = 180f - angle(a.shoulder - a.elbow, a.wrist - a.elbow)

    private fun kneeFlex(l: LegPose): Float = 180f - angle(l.hip - l.knee, l.ankle - l.knee)

    private fun angle(a: V3, b: V3): Float = deg(acos(((a dot b) / (a.length * b.length)).coerceIn(-1f, 1f)))

    /** Shortest distance between the segments [p1]-[q1] and [p2]-[q2]. */
    private fun segmentDistance(p1: V3, q1: V3, p2: V3, q2: V3): Float {
        val d1 = q1 - p1
        val d2 = q2 - p2
        val r = p1 - p2
        val a = d1 dot d1
        val e = d2 dot d2
        val f = d2 dot r
        var s: Float
        var t: Float
        if (a < 1e-9f && e < 1e-9f) return p1.distanceTo(p2)
        if (a < 1e-9f) {
            s = 0f
            t = (f / e).coerceIn(0f, 1f)
        } else {
            val c = d1 dot r
            if (e < 1e-9f) {
                t = 0f
                s = (-c / a).coerceIn(0f, 1f)
            } else {
                val b = d1 dot d2
                val den = a * e - b * b
                s = if (den > 1e-9f) ((b * f - c * e) / den).coerceIn(0f, 1f) else 0f
                t = (b * s + f) / e
                if (t < 0f) {
                    t = 0f
                    s = (-c / a).coerceIn(0f, 1f)
                } else if (t > 1f) {
                    t = 1f
                    s = ((b - c) / a).coerceIn(0f, 1f)
                }
            }
        }
        return (p1 + d1 * s).distanceTo(p2 + d2 * t)
    }

    private companion object {
        /** The shin's drawn radius, about halfway between the knee and the ankle. */
        const val SHIN_RADIUS = 0.05f
    }
}
