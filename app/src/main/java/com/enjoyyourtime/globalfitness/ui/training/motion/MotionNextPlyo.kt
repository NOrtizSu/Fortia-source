package com.enjoyyourtime.globalfitness.ui.training.motion

import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin
import kotlin.math.sqrt

// Plyometrics and conditioning added after 1.11: the broad jump, lateral bounds, the depth jump, the
// squat star jump, the squat thrust, jumping lunges, the inchworm, the burpee pull-up and the lateral
// shuffle. Jumps are laid out as channels in time (pelvis, lean, arms) with the feet planted on the
// floor, or, in the air, carried with the pelvis from where they took off to where they land. The
// travelling drills come back to where they started, so the loop closes.

/** Hip joints to the shoulder line. */
private const val SPINE = BodySize.LOWER_SPINE + BodySize.UPPER_SPINE - BodySize.SHOULDER_DROP

/** Ankle to the hip joints of a straight leg, as the plank patterns use it. */
private const val LEGS = BodySize.THIGH + BodySize.SHIN - 0.01f

/** A foot pointing [angle] degrees from +X in the X-Y plane (negative: toes down), the sole below it. */
private fun footAngle(angle: Float): Foot = Foot(dirXY(angle), dirXY(angle + 90f))

/** The [side] foot on a surface at [floor] with the ankle above [x] when flat, the heel raised [lift] degrees. */
private fun Rig.footDown(side: Side, x: Float, z: Float, lift: Float = 0f, floor: Float = 0f, pole: V3 = v(1f, 0.15f, side.sign * 0.15f)) {
    leg(side, liftedAnkle(x, floor, lift).withZ(z), pole, footAngle(-lift))
}

/**
 * An ankle in the air at fraction [s] of a flight: it leaves [from] (where it was when the pelvis was
 * at [pelvisFrom]) and lands on [to] (pelvis at [pelvisTo]), carried with the [pelvis] on the way and
 * drawn up [tuck] metres in the middle. Blending the two offsets from the pelvis keeps it within reach.
 */
private fun airAnkle(from: V3, pelvisFrom: V3, to: V3, pelvisTo: V3, pelvis: V3, s: Float, tuck: Float): V3 =
    pelvis + lerp(from - pelvisFrom, to - pelvisTo, Ease.IN_OUT.apply(s)) + V3.Y * (tuck * sin(PI.toFloat() * s))

/** Fraction of the way from [a] to [b] that [t] is, clamped to 0..1. */
private fun between(t: Float, a: Float, b: Float): Float = ((t - a) / (b - a)).coerceIn(0f, 1f)

// ---- Broad jump ------------------------------------------------------------------------------------------

/** The channels of [broadJump]: the jump forward (take-off at [OFF], touchdown at [LAND]) and the walk back. */
private object Broad {
    const val LOOP = 4.75f
    const val X1 = 1.5f
    const val OFF = 1.0f
    const val LAND = 1.55f
    const val WALK = 2.48f

    fun lean(t: Float) = ramp(t, 0.3f to 4f, 0.75f to 42f, 1.0f to 14f, 1.27f to 18f, LAND to 30f, 1.78f to 42f, 2.08f to 40f, WALK to 4f)
    fun pelvisY(t: Float) = if (t < WALK) {
        ramp(t, 0.3f to 0.915f, 0.75f to 0.66f, 1.0f to 0.93f, 1.27f to 1.12f, LAND to 0.84f, 1.78f to 0.6f, 2.08f to 0.62f, WALK to 0.915f)
    } else {
        ramp(t, WALK to 0.915f, 2.63f to 0.885f, 4.28f to 0.885f, 4.48f to 0.915f)
    }

    /** The middle of the feet, which the pelvis stays over (hips back as the trunk leans). */
    fun base(t: Float) = if (t < WALK) ramp(t, 0.75f to 0.05f, LAND to X1 + 0.05f) else (foot(Side.NEAR, t).x + foot(Side.FAR, t).x) / 2 + 0.05f
    fun pelvis(t: Float) = v(base(t) - 0.36f * sin(rad(lean(t))), pelvisY(t))
    fun arms(t: Float) = ramp(t, 0.25f to 8f, 0.72f to -30f, 1.3f to 92f, 1.73f to 55f, WALK to 8f)

    /** Walking back: each foot's steps (from, to, start time) of 0.45 s, the feet passing each other. */
    private val steps = mapOf(
        Side.FAR to listOf(Triple(X1, X1 - 0.5f, 2.53f), Triple(X1 - 0.5f, 0f, 3.43f)),
        Side.NEAR to listOf(Triple(X1, X1 - 1.0f, 2.98f), Triple(X1 - 1.0f, 0f, 3.88f)),
    )

    /** A foot on the floor when walking or standing: ankle x, heel lift and how high it is in a step. */
    fun foot(side: Side, t: Float): V3 {
        var x = if (t < 2f) 0f else X1
        var air = 0f
        if (t >= WALK) {
            x = X1
            for ((from, to, start) in steps.getValue(side)) {
                val s = between(t, start, start + 0.45f)
                if (t >= start) x = lerp(from, to, Ease.IN_OUT.apply(s))
                if (s > 0f && s < 1f) air = sin(PI.toFloat() * s)
            }
        }
        return v(x, 0.06f * air, 12f * air)
    }
}

/**
 * Broad jump: a dip with the arms swung back, an explosive jump forward driving the arms up, the
 * knees coming through to land in a deep squat a long way ahead; stand, then walk back to the line.
 */
internal fun broadJump() = Motion.cycle(Broad.LOOP, camera = Camera(20f, 4f)) { phase ->
    val t = phase * Broad.LOOP
    val lean = Broad.lean(t)
    val pelvis = Broad.pelvis(t)
    body.torso(pelvis, Basis.UPRIGHT.pitch(lean), nod = -lean * 0.4f)
    for (side in Side.entries) {
        val z = side.sign * 0.13f
        val lift = ramp(t, 0.8f to 0f, Broad.OFF to 45f)
        when {
            t < Broad.OFF -> body.footDown(side, 0f, z, lift)
            t < Broad.LAND -> {
                val s = between(t, Broad.OFF, Broad.LAND)
                val from = liftedAnkle(0f, 0f, 45f).withZ(z)
                val to = v(Broad.X1, BodySize.ANKLE, z)
                val ankle = airAnkle(from, Broad.pelvis(Broad.OFF), to, Broad.pelvis(Broad.LAND), pelvis, s, 0.14f)
                val foot = footAngle(lerp(-45f, -4f, Ease.IN_OUT.apply(s)))
                body.leg(side, footAbove(ankle, foot), v(1f, 0.3f, side.sign * 0.15f), foot)
            }
            t < Broad.WALK -> body.footDown(side, Broad.X1, z, ramp(t, Broad.LAND to 4f, Broad.LAND + 0.13f to 0f))
            else -> {
                val f = Broad.foot(side, t)
                body.leg(side, (v(f.x, BodySize.ANKLE) + V3.Y * f.y).withZ(z), v(1f, 0.15f, side.sign * 0.15f), footAngle(-f.z))
            }
        }
    }
    for (side in Side.entries) {
        val swing = if (t < Broad.WALK) 0f else 30f * ((Broad.foot(side.other, t).x - Broad.foot(side, t).x) / 0.45f).coerceIn(-1f, 1f)
        body.swingArm(side, Broad.arms(t) + swing, out = 8f, elbow = 16f)
    }
    // The take-off line.
    add(Rod(v(BodySize.TOE + 0.06f, 0.004f, -0.3f), v(BodySize.TOE + 0.06f, 0.004f, 0.3f), 0.01f, Ink.BAND, fit = false, bias = BEHIND))
}

// ---- Lateral bounds ---------------------------------------------------------------------------------------

/** How far each landing spot is to the side of the middle, and the length of one bound. */
private const val BOUND_Z = 0.46f
private const val BOUND = 1.4f

/** The pelvis of a bound from the [from] foot to the other at its time [u] (0..[BOUND]). */
private fun boundPelvis(from: Side, u: Float): V3 {
    val zA = from.sign * BOUND_Z
    val zB = -zA
    val z = ramp(u, 0.3f to zA * 0.78f, 0.6f to zA * 0.6f, 0.95f to zB * 0.86f, 1.25f to zB * 0.78f)
    val y = ramp(u, 0.3f to 0.83f, 0.5f to 0.74f, 0.62f to 0.86f, 0.78f to 0.98f, 0.95f to 0.86f, 1.1f to 0.72f, BOUND to 0.83f)
    return v(-0.07f, y, z)
}

/** Where the free foot is held, from the pelvis: under its hip, off the floor beside the standing ankle, the knee bent. */
private fun freeFoot(side: Side): V3 = v(-0.16f, -0.55f, side.sign * (BodySize.HIP_HALF - 0.05f))

/**
 * Lateral bounds, seen from the front: standing on one leg, a dip and a long push sideways onto the
 * other foot only, sinking into the landing and holding it, then bounding back. The free foot is held
 * off the floor beside the standing one, and the arms swing towards the bound.
 */
internal fun lateralBound() = Motion.cycle(2 * BOUND, camera = Camera(80f, 6f)) { phase ->
    val t = phase * 2 * BOUND
    val from = if (t < BOUND) Side.FAR else Side.NEAR
    val to = from.other
    val u = t % BOUND
    val pelvis = boundPelvis(from, u)
    val dip = ((0.83f - pelvis.y) / 0.11f).coerceIn(0f, 1f)
    val s = pelvis.z / (BOUND_Z * 0.86f)
    body.torso(pelvis, Basis.UPRIGHT.pitch(20f + 10f * dip).roll(-7f * s), nod = -10f)
    val off = 0.62f
    val land = 0.95f
    for (side in Side.entries) {
        val z = side.sign * BOUND_Z
        val pole = v(1f, 0.1f, side.sign * 0.25f)
        if (side == from) {
            val lift = ramp(u, 0.48f to 0f, off to 32f)
            if (u < off) {
                body.footDown(side, 0f, z, lift, pole = pole)
            } else {
                // Off the floor, the foot is drawn in beside the new standing leg.
                val takeOff = liftedAnkle(0f, 0f, 32f).withZ(z)
                val held = boundPelvis(from, land) + freeFoot(side)
                val ankle = airAnkle(takeOff, boundPelvis(from, off), held, boundPelvis(from, land), pelvis, between(u, off, land), 0.05f)
                val free = pelvis + freeFoot(side)
                val a = if (u < land) ankle else free
                val foot = footAngle(lerp(-32f, -30f, between(u, off, land)))
                body.leg(side, a, pole, foot)
            }
        } else {
            if (u < off) {
                body.leg(side, pelvis + freeFoot(side), pole, footAngle(-30f))
            } else if (u < land) {
                val held = boundPelvis(from, off) + freeFoot(side)
                val landing = v(0f, BodySize.ANKLE, z)
                val ankle = airAnkle(held, boundPelvis(from, off), landing, boundPelvis(from, land), pelvis, between(u, off, land), 0.04f)
                body.leg(side, ankle, pole, footAngle(lerp(-30f, -6f, between(u, off, land))))
            } else {
                body.footDown(side, 0f, z, ramp(u, land to 6f, 1.05f to 0f), pole = pole)
            }
        }
    }
    body.swingArm(Side.NEAR, 30f - 45f * s, out = -10f * (1 - s), elbow = 30f)
    body.swingArm(Side.FAR, 30f + 45f * s, out = -10f * (1 + s), elbow = 30f)
}

// ---- Depth jump --------------------------------------------------------------------------------------------

/** The depth jump's box: its front edge, back and top. */
private const val DEPTH_EDGE = -0.2f
private const val DEPTH_BACK = -0.74f
private const val DEPTH_TOP = 0.4f

/** Ankle x of a foot standing at the front of the box, and of the feet landing in front of it. */
private const val ON_BOX = -0.36f
private const val LANDED = 0.12f

/** The channels of [depthJump]: pelvis, lean and arm swing over its loop. */
private object Depth {
    const val LOOP = 4.6f

    fun pelvis(t: Float) = v(
        ramp(t, 0.3f to -0.38f, 0.6f to -0.25f, 0.9f to 0.03f, 1.05f to -0.06f, 1.22f to 0.04f, 1.62f to 0.04f, 1.85f to -0.05f, 2.3f to 0.07f, 2.9f to -0.02f, 3.15f to -0.12f, 3.5f to -0.3f, 3.8f to -0.38f),
        ramp(t, 0.3f to DEPTH_TOP + 0.915f, 0.6f to DEPTH_TOP + 0.87f, 0.9f to 0.92f, 1.05f to 0.74f, 1.22f to 1.0f, 1.42f to 1.24f, 1.62f to 0.95f, 1.85f to 0.72f, 2.3f to 0.915f, 2.9f to 0.88f, 3.15f to 0.95f, 3.5f to DEPTH_TOP + 0.8f, 3.8f to DEPTH_TOP + 0.915f),
    )

    fun lean(t: Float) = ramp(t, 0.3f to 4f, 0.6f to 10f, 0.9f to 10f, 1.05f to 32f, 1.22f to 6f, 1.62f to 8f, 1.85f to 28f, 2.3f to 4f, 2.9f to 8f, 3.15f to 16f, 3.5f to 14f, 3.8f to 4f)
    fun arms(t: Float) = ramp(t, 0.3f to 8f, 0.6f to 18f, 0.9f to -28f, 1.52f to 128f, 1.85f to 34f, 2.3f to 8f, 2.9f to 20f, 3.5f to 24f, 3.9f to 8f)
}

/**
 * Depth jump: standing on a box, a step off the front, both feet landing together, and at once an
 * explosive jump straight up with the arms driving overhead; land softly, then step back up onto the
 * box (back foot first) for the next one.
 */
internal fun depthJump() = Motion.cycle(Depth.LOOP, camera = Camera(24f, 4f)) { phase ->
    val t = phase * Depth.LOOP
    val lean = Depth.lean(t)
    val pelvis = Depth.pelvis(t)
    body.torso(pelvis, Basis.UPRIGHT.pitch(lean), nod = -lean * 0.4f)
    val box = { side: Side -> liftedAnkle(ON_BOX, DEPTH_TOP, 0f).withZ(side.sign * 0.13f) }
    val floor = { side: Side, lift: Float -> liftedAnkle(LANDED, 0f, lift).withZ(side.sign * 0.13f) }
    for (side in Side.entries) {
        val z = side.sign * 0.13f
        val pole = v(1f, 0.15f, side.sign * 0.15f)
        val near = side == Side.NEAR
        when {
            // On the box; the near foot steps off first, the far one lifts its heel.
            t < 0.3f || !near && t >= 3.6f -> body.footDown(side, ON_BOX, z, floor = DEPTH_TOP, pole = pole)
            near && t >= 2.9f -> body.footDown(side, ON_BOX, z, ramp(t, 2.9f to 60f, 3.3f to 42f, 3.7f to 0f), floor = DEPTH_TOP, pole = pole)
            t < 0.6f -> if (near) {
                val s = between(t, 0.3f, 0.6f)
                val ankle = lerp(box(side), v(0.0f, DEPTH_TOP + 0.12f, z), Ease.IN_OUT.apply(s)) + V3.Y * (0.06f * sin(PI.toFloat() * s))
                body.leg(side, ankle, pole, footAngle(lerp(0f, -20f, s)))
            } else {
                body.footDown(side, ON_BOX, z, ramp(t, 0.3f to 0f, 0.6f to 30f), floor = DEPTH_TOP, pole = pole)
            }
            t < 0.9f -> {
                val s = between(t, 0.6f, 0.9f)
                val start = if (near) v(0.0f, DEPTH_TOP + 0.12f, z) else liftedAnkle(ON_BOX, DEPTH_TOP, 30f).withZ(z)
                val ankle = airAnkle(start, Depth.pelvis(0.6f), floor(side, 10f), Depth.pelvis(0.9f), pelvis, s, 0f)
                val foot = footAngle(lerp(if (near) -20f else -30f, -10f, s))
                body.leg(side, footAbove(ankle, foot), pole, foot)
            }
            t < 1.22f -> body.footDown(side, LANDED, z, ramp(t, 0.9f to 10f, 0.98f to 0f, 1.1f to 0f, 1.22f to 40f), pole = pole)
            t < 1.62f -> {
                val s = between(t, 1.22f, 1.62f)
                val ankle = airAnkle(floor(side, 40f), Depth.pelvis(1.22f), floor(side, 20f), Depth.pelvis(1.62f), pelvis, s, 0.06f)
                val foot = footAngle(lerp(-40f, -20f, s) - 25f * sin(PI.toFloat() * s))
                body.leg(side, footAbove(ankle, foot), pole, foot)
            }
            near && t < 2.4f || !near && t < 2.95f -> body.footDown(side, LANDED, z, ramp(t, 1.62f to 20f, 1.75f to 0f), pole = pole)
            near -> {
                // Up and back over the edge onto the box, landing on the toes.
                val s = between(t, 2.4f, 2.9f)
                val onBox = liftedAnkle(ON_BOX, DEPTH_TOP, 60f)
                val ankle = v(ramp(s, 0f to LANDED, 0.5f to -0.1f, 1f to onBox.x), ramp(s, 0f to BodySize.ANKLE, 0.5f to DEPTH_TOP + 0.24f, 1f to onBox.y), z)
                body.leg(side, ankle, pole, footAngle(ramp(s, 0f to 0f, 0.5f to -55f, 1f to -60f)))
            }
            t < 3.15f -> body.footDown(side, LANDED, z, ramp(t, 2.95f to 0f, 3.15f to 40f), pole = pole)
            else -> {
                val s = between(t, 3.15f, 3.6f)
                val ankle = airAnkle(floor(side, 40f), Depth.pelvis(3.15f), box(side), Depth.pelvis(3.6f), pelvis, s, 0.26f)
                val foot = footAngle(lerp(-40f, 0f, s))
                body.leg(side, footAbove(ankle, foot), pole, foot)
            }
        }
        body.swingArm(side, Depth.arms(t), out = 8f, elbow = 16f)
    }
    box(v(DEPTH_BACK, 0f, -0.3f), v(DEPTH_EDGE, DEPTH_TOP, 0.3f), Ink.PAD, bias = -0.3f)
}

// ---- Squat star jump -----------------------------------------------------------------------------------------

/** The channels of [starJump]. */
private object Star {
    const val LOOP = 2.0f
    const val OFF = 0.78f
    const val LAND = 1.12f

    fun pelvisY(t: Float) = ramp(t, 0.1f to 0.915f, 0.55f to 0.56f, OFF to 0.95f, 0.95f to 1.2f, LAND to 0.95f, 1.35f to 0.72f, 1.75f to 0.915f)
    fun lean(t: Float) = ramp(t, 0.1f to 4f, 0.55f to 34f, OFF to 6f, 0.95f to 2f, LAND to 6f, 1.35f to 22f, 1.75f to 4f)
    fun pelvis(t: Float) = v(0.04f - 0.36f * sin(rad(lean(t))), pelvisY(t))
}

/**
 * Squat star jump, seen from the front: down into a squat reaching the hands towards the floor, an
 * explosive jump spreading the arms and legs into an X at the top, the legs together again to land
 * softly in a squat.
 */
internal fun starJump() = Motion.cycle(Star.LOOP, camera = Camera(80f, 4f)) { phase ->
    val t = phase * Star.LOOP
    val lean = Star.lean(t)
    val pelvis = Star.pelvis(t)
    body.torso(pelvis, Basis.UPRIGHT.pitch(lean), nod = -lean * 0.4f)
    val spread = ramp(t, Star.OFF to 0f, 0.92f to 1f, 0.96f to 1f, 1.12f to 0f)
    for (side in Side.entries) {
        val z = side.sign * 0.14f
        val pole = v(1f, 0.1f, side.sign * 0.3f)
        if (t < Star.OFF || t >= Star.LAND) {
            val lift = if (t < Star.OFF) ramp(t, 0.62f to 0f, Star.OFF to 35f) else ramp(t, Star.LAND to 25f, 1.25f to 0f)
            body.footDown(side, 0f, z, lift, pole = pole)
        } else {
            val s = between(t, Star.OFF, Star.LAND)
            val hip = body.hip(side)
            val base = airAnkle(liftedAnkle(0f, 0f, 35f).withZ(z), Star.pelvis(Star.OFF), liftedAnkle(0f, 0f, 25f).withZ(z), Star.pelvis(Star.LAND), pelvis, s, 0f)
            // The legs open sideways about the hips into the X.
            val spun = rotate(base - hip, V3.X, rad(-side.sign * 26f * spread))
            val foot = Foot(rotate(dirXY(-35f - 20f * spread), V3.X, rad(-side.sign * 26f * spread)), rotate(dirXY(55f - 20f * spread), V3.X, rad(-side.sign * 26f * spread)))
            body.leg(side, hip + spun, pole, foot)
        }
        val forward = ramp(t, 0.1f to 4f, 0.55f to 62f, 1.0f to 8f, 1.4f to 10f, 1.75f to 4f)
        val out = ramp(t, 0.1f to 8f, 0.5f to 12f, 1.0f to 135f, 1.12f to 125f, 1.45f to 20f, 1.75f to 8f)
        body.armAngles(side, limbDir(body.chest, side, forward, out), 12f, fold = body.chest.f)
    }
}

// ---- Squat thrust ---------------------------------------------------------------------------------------------

/**
 * Squat thrust: down to the hands, the feet jump back to a high plank, jump in again, stand up. A
 * burpee without the push-up and the jump.
 */
internal fun squatThrust(): Motion {
    val plankAnkle = v(-0.86f, 0.185f)
    val plank = plankAnkle + dirXY(17f) * LEGS
    val flat = v(0f, BodySize.ANKLE)
    val standing = v(0f, BodySize.STAND)
    val squat = v(-0.2f, 0.48f)
    // The hands land outside the knees.
    val floor = keyHands(v(0.36f, BodySize.FIST_RADIUS, 0.33f), planted = true)
    val down = keyHands(v(0.06f, -0.5f, 0.3f))
    val keys = listOf(
        BodyKey(0f, standing, 3f, flat, down),
        BodyKey(0.45f, squat, 78f, flat, floor, hop = 0.1f),
        BodyKey(0.8f, plank, 73f, plankAnkle, floor, 17f - 85f),
        BodyKey(1.0f, plank, 73f, plankAnkle, floor, 17f - 85f, hop = 0.1f),
        BodyKey(1.35f, squat, 78f, flat, floor),
        BodyKey(1.9f, standing, 3f, flat, down),
        BodyKey(2.2f, standing, 3f, flat, down),
    )
    return Motion.cycle(2.2f, camera = Camera(24f, 4f)) { phase ->
        // Knees out round the arms in the squat, so the arms come down outside them.
        keyedBody(blendKeys(keys, phase * 2.2f), feet = 0.3f, kneesOut = 0.6f)
    }
}

// ---- Jumping lunges --------------------------------------------------------------------------------------------

/** Half a loop of [jumpingLunge]: one jump from a lunge to the other. */
private const val SWITCH = 1.2f
private const val LUNGE_FRONT = 0.36f
private const val LUNGE_BACK = -0.42f
private const val LUNGE_TOES = 55f

/** The pelvis of a jumping lunge at time [u] of its jump (0..[SWITCH]). */
private fun lungePelvis(u: Float): V3 =
    v(-0.02f, ramp(u, 0.12f to 0.52f, 0.36f to 0.82f, 0.52f to 1.0f, 0.7f to 0.8f, 0.95f to 0.52f))

/**
 * Jumping lunges: from a lunge, an explosive jump, the legs switching in the air, landing softly in
 * a lunge with the other foot in front, and straight into the next jump; the arms swing against the legs.
 */
internal fun jumpingLunge() = Motion.cycle(2 * SWITCH, camera = Camera(24f, 4f)) { phase ->
    val t = phase * 2 * SWITCH
    val lead = if (t < SWITCH) Side.NEAR else Side.FAR
    val u = t % SWITCH
    val pelvis = lungePelvis(u)
    body.torso(pelvis, Basis.UPRIGHT.pitch(5f), nod = -4f)
    val off = 0.36f
    val land = 0.7f
    val front = { lift: Float -> liftedAnkle(LUNGE_FRONT, 0f, lift) }
    val back = { lift: Float -> liftedAnkle(LUNGE_BACK, 0f, lift) }
    val frontness = HashMap<Side, Float>()
    for (side in Side.entries) {
        val z = side.sign * 0.11f
        val leading = side == lead
        val pole = v(1f, 0.2f, side.sign * 0.1f)
        when {
            u < off -> {
                val lift = if (leading) ramp(u, 0.24f to 0f, off to 28f) else ramp(u, 0.2f to LUNGE_TOES, off to 70f)
                body.leg(side, (if (leading) front(lift) else back(lift)).withZ(z), if (leading) pole else v(0.6f, -1f, 0f), footAngle(-lift))
                frontness[side] = if (leading) 1f else -1f
            }
            u < land -> {
                val s = between(u, off, land)
                val from = (if (leading) front(28f) else back(70f)).withZ(z)
                val to = (if (leading) back(LUNGE_TOES) else front(12f)).withZ(z)
                val ankle = airAnkle(from, lungePelvis(off), to, lungePelvis(land), pelvis, s, 0.18f)
                val angle = if (leading) lerp(-28f, -LUNGE_TOES, s) else lerp(-70f, -12f, s)
                val foot = footAngle(angle)
                body.leg(side, footAbove(ankle, foot), lerp(if (leading) pole else v(0.6f, -1f, 0f), if (leading) v(0.6f, -1f, 0f) else pole, s), foot)
                val e = Ease.IN_OUT.apply(s)
                frontness[side] = if (leading) 1f - 2f * e else -1f + 2f * e
            }
            else -> {
                val lift = if (leading) LUNGE_TOES else ramp(u, land to 12f, 0.8f to 0f)
                body.leg(side, (if (leading) back(lift) else front(lift)).withZ(z), if (leading) v(0.6f, -1f, 0f) else pole, footAngle(-lift))
                frontness[side] = if (leading) -1f else 1f
            }
        }
    }
    for (side in Side.entries) body.swingArm(side, 34f * frontness.getValue(side.other), out = 7f, elbow = 80f)
}

// ---- Inchworm ----------------------------------------------------------------------------------------------------

/** Where the hands touch down in front of the feet, and where they are in the plank. */
private const val WORM_X0 = 0.42f
private const val WORM_X1 = 1.36f

/** The shoulders' height above planted hands (arms nearly straight, with room for the hands' stagger). */
private const val WORM_REACH = 0.54f

/**
 * The pelvis of a body standing on its feet at [ankle] with straight legs and the shoulder line at
 * [shoulders]: the upper of the two places a leg's length from the ankle and a trunk's from the
 * shoulders; the straight line when they are too far apart.
 */
private fun wormPelvis(ankle: V3, shoulders: V3): V3 {
    val d = shoulders - ankle
    val dist = d.length
    val along = d * (1f / dist)
    if (dist >= LEGS + SPINE - 1e-3f) return ankle + along * LEGS
    val a = (LEGS * LEGS - SPINE * SPINE + dist * dist) / (2 * dist)
    val h = sqrt((LEGS * LEGS - a * a).coerceAtLeast(0f))
    return ankle + along * a + v(-along.y, along.x) * h
}

/** A hand of the inchworm walking out and back: its x and how high it is lifted in a step. */
private fun wormHand(side: Side, t: Float): Pair<Float, Float> {
    val step = (WORM_X1 - WORM_X0) / 3
    var x = WORM_X0
    var lift = 0f
    for (k in 0 until 6) {
        val mover = if (k % 2 == 0) Side.NEAR else Side.FAR
        if (mover != side) continue
        for ((start, sign) in listOf(1.1f + 0.25f * k to 1f, 2.9f + 0.25f * k to -1f)) {
            val s = between(t, start, start + 0.25f)
            if (t > start) x += sign * step * Ease.IN_OUT.apply(s)
            if (s > 0f && s < 1f) lift = 0.05f * sin(PI.toFloat() * s)
        }
    }
    return x to lift
}

/**
 * Inchworm: from standing, a fold forward with straight legs until the hands are on the floor, the
 * hands walk out one after the other to a high plank, hold, walk back to the feet and the body rolls
 * up to standing. The pelvis is wherever straight legs and the trunk put it with the shoulders over
 * the hands; the heels rise as the body lengthens.
 */
internal fun inchworm() = Motion.cycle(5.4f, camera = Camera(24f, 4f)) { phase ->
    val t = phase * 5.4f
    val hands = Side.entries.associateWith { wormHand(it, t) }
    val mean = (hands.getValue(Side.NEAR).first + hands.getValue(Side.FAR).first) / 2
    val out = between(mean, WORM_X0, WORM_X1)
    val heel = 74f * Ease.IN_OUT.apply(out)
    val ankle = liftedAnkle(0f, 0f, heel)
    // Folding down (or rolling up): the trunk hinges over straight legs until the hands touch.
    val fold = Ease.IN_OUT.apply(if (t < 2.75f) between(t, 0.3f, 1.1f) else 1f - between(t, 4.4f, 5.2f))
    val pike = v(WORM_X0, BodySize.FIST_RADIUS + WORM_REACH)
    val pikePelvis = wormPelvis(liftedAnkle(0f, 0f, 0f), pike)
    val pikeAngle = angleXY(pike - pikePelvis)
    val shoulders = if (fold < 1f) {
        val pelvis = lerp(v(0f, BodySize.ANKLE + LEGS), pikePelvis, fold)
        pelvis + dirXY(lerp(90f, pikeAngle, fold)) * SPINE
    } else {
        v(mean, BodySize.FIST_RADIUS + WORM_REACH)
    }
    val pelvis = wormPelvis(ankle, shoulders)
    val trunk = angleXY(shoulders - pelvis)
    body.torso(pelvis, Basis.UPRIGHT.pitch(90f - trunk), nod = lerp(0f, 18f, fold))
    for (side in Side.entries) {
        body.leg(side, ankle.withZ(side.sign * 0.1f), v(1f, 0.1f, 0f), footAngle(-heel))
        val (x, lift) = hands.getValue(side)
        val shoulder = body.shoulder(side)
        val hand = if (fold < 1f) v(shoulder.x, shoulder.y - WORM_REACH, side.sign * 0.2f) else v(x, BodySize.FIST_RADIUS + lift, side.sign * 0.2f)
        body.arm(side, hand, v(-1f, 0.1f, side.sign * 0.5f))
    }
}

// ---- Burpee pull-up ----------------------------------------------------------------------------------------------

/** The pull-up bar of the burpee pull-up: reachable with a small jump. */
private const val BURPEE_BAR = 2.2f
private const val BURPEE_BAR_X = 0.1f

/**
 * Burpee pull-up: a burpee with the chest to the floor under a pull-up bar, the feet jump in, a jump
 * up to grab the bar, a pull-up with the chin over it, back down to a hang and a drop to the floor.
 */
internal fun burpeePullUp(): Motion {
    val loop = 5.75f
    val plankAnkle = v(-0.86f, 0.185f)
    val plank = plankAnkle + dirXY(17f) * LEGS
    val chestDown = plankAnkle + dirXY(7f) * LEGS
    val flat = v(0f, BodySize.ANKLE)
    val standing = v(0f, BodySize.STAND)
    val squat = v(-0.2f, 0.48f)
    val floor = keyHands(v(0.3f, BodySize.FIST_RADIUS, 0.26f), planted = true)
    val bar = keyHands(v(BURPEE_BAR_X, BURPEE_BAR, 0.3f), planted = true)
    val down = keyHands(v(0.06f, -0.5f, 0.26f))
    // Hanging: the shoulder line an arm's reach below the bar; at the top, the chin over it.
    val hang = v(BURPEE_BAR_X - 0.02f, BURPEE_BAR - armReach(0.3f - BodySize.SHOULDER_HALF, 0.02f, 0.985f))
    val top = v(BURPEE_BAR_X - 0.15f, BURPEE_BAR - 0.12f)
    val hangPelvis = hang - Basis.UPRIGHT.u * SPINE
    val topPelvis = top - Basis.UPRIGHT.pitch(-10f).u * SPINE
    val keys = listOf(
        BodyKey(0f, standing, 3f, flat, down),
        BodyKey(0.4f, squat, 78f, flat, floor, hop = 0.1f),
        BodyKey(0.75f, plank, 73f, plankAnkle, floor, 17f - 85f),
        BodyKey(1.1f, chestDown, 83f, plankAnkle, floor, 7f - 85f),
        BodyKey(1.45f, plank, 73f, plankAnkle, floor, 17f - 85f, hop = 0.1f),
        BodyKey(1.8f, squat, 78f, flat, floor),
        BodyKey(2.2f, v(-0.08f, 0.72f), 24f, flat, keyHands(v(-0.05f, -0.5f, 0.26f))),
        BodyKey(2.45f, v(0f, 0.95f), 8f, v(0.01f, 0.17f), keyHands(v(0.42f, 0.02f, 0.27f)), -30f),
        BodyKey(2.7f, hangPelvis, 0f, hangPelvis + v(-0.04f, -0.79f), bar, -38f),
        BodyKey(3.4f, topPelvis, -10f, topPelvis + v(-0.1f, -0.78f), bar, -38f),
        BodyKey(3.6f, topPelvis, -10f, topPelvis + v(-0.1f, -0.78f), bar, -38f),
        BodyKey(4.3f, hangPelvis, 0f, hangPelvis + v(-0.04f, -0.79f), bar, -38f),
        BodyKey(4.5f, hangPelvis - v(0f, 0.18f), 2f, hangPelvis + v(-0.02f, -0.95f), keyHands(v(0.08f, 0.5f, 0.3f)), -30f),
        BodyKey(4.75f, v(0f, 0.8f), 14f, flat, keyHands(v(0.3f, 0.1f, 0.27f))),
        BodyKey(5.1f, v(-0.08f, 0.7f), 24f, flat, keyHands(v(0.18f, -0.4f, 0.26f))),
        BodyKey(loop, standing, 3f, flat, down),
    )
    return Motion.cycle(loop, camera = Camera(24f, 4f)) { phase ->
        keyedBody(blendKeys(keys, phase * loop), feet = 0.26f)
        pullUpBar(BURPEE_BAR_X, BURPEE_BAR)
    }
}

// ---- Lateral shuffle ---------------------------------------------------------------------------------------------

/** One step of the shuffle: 0.5 s for the leading foot and the trailing one. */
private const val SHUFFLE_STEP = 0.5f
private const val SHUFFLE_STRIDE = 0.26f
private const val SHUFFLE_WIDTH = 0.28f

/** The [side] foot's distance along the shuffle (z from its start) and its lift, at time [t] of the loop. */
private fun shuffleFoot(side: Side, t: Float): Pair<Float, Float> {
    val out = t < 3 * SHUFFLE_STEP
    val i = floor((if (out) t else t - 3 * SHUFFLE_STEP) / SHUFFLE_STEP).coerceIn(0f, 2f)
    val s = (if (out) t else t - 3 * SHUFFLE_STEP) / SHUFFLE_STEP - i
    // Going towards +z the near foot leads, coming back the far one.
    val leads = (side == Side.NEAR) == out
    val move = if (leads) between(s, 0f, 0.5f) else between(s, 0.4f, 0.9f)
    val done = i + Ease.IN_OUT.apply(move)
    val along = if (out) done else 3f - done
    val lift = (if (leads) 0.05f else 0.025f) * sin(PI.toFloat() * move)
    return along * SHUFFLE_STRIDE to lift
}

/**
 * Lateral shuffle, seen from the front: low in an athletic stance on the balls of the feet, three
 * quick side steps one way and three back, the feet never meeting; the hips stay at one height.
 */
internal fun lateralShuffle() = Motion.cycle(6 * SHUFFLE_STEP, camera = Camera(80f, 6f)) { phase ->
    val t = phase * 6 * SHUFFLE_STEP
    val feet = Side.entries.associateWith { shuffleFoot(it, t) }
    val z = Side.entries.associateWith { it.sign * SHUFFLE_WIDTH + feet.getValue(it).first }
    val mid = (z.getValue(Side.NEAR) + z.getValue(Side.FAR)) / 2
    val bounce = 0.01f * cos(phase * 12 * PI.toFloat())
    body.torso(v(-0.09f, 0.76f + bounce, mid), Basis.UPRIGHT.pitch(26f), nod = -14f)
    for (side in Side.entries) {
        body.stand(side, 0f, z = z.getValue(side), floor = feet.getValue(side).second, lift = 14f, out = 12f, pole = v(1f, 0.1f, side.sign * 0.35f))
        body.swingArm(side, 34f + 6f * sin(phase * 12 * PI.toFloat()), out = 14f, elbow = 84f)
    }
}
