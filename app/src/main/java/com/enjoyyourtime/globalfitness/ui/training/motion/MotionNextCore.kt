package com.enjoyyourtime.globalfitness.ui.training.motion

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

// Core exercises added after 1.11: the ab wheel, plank variations (shoulder taps, up-downs, side
// plank hip dips), floor work on the back (flutter and scissor kicks, heel taps, toe-touch crunches,
// windshield wipers), the decline sit-up, the hanging oblique knee raise and the cable side bend.

private const val TAU = 2 * PI.toFloat()

/** Hip joints to the shoulder line. */
private const val SPINE = BodySize.LOWER_SPINE + BodySize.UPPER_SPINE - BodySize.SHOULDER_DROP

/** Ankle to the hip joints of a straight leg, as the plank patterns use it. */
private const val LEGS = BodySize.THIGH + BodySize.SHIN - 0.01f

/** Height of the shoulders of a forearm plank: the upper arm vertical above the elbow on the floor. */
private const val FOREARM_SHOULDER = BodySize.UPPER_ARM + BodySize.ELBOW_RADIUS + 0.004f

/** Height of the shoulders of a high plank (hands on the floor, arms straight). */
private const val HIGH_SHOULDER = 0.62f

/** Where the toes of a plank rest: the ankle of a foot on its toes behind a body. */
private val PLANK_ANKLE = v(-0.86f, 0.185f)

/** A mat from [x0] to [x1] (context: it may be cropped). */
private fun FrameBuilder.longMat(x0: Float, x1: Float) {
    box(v(x0, 0f, -0.35f), v(x1, 0.012f, 0.35f), Ink.PAD, fit = false, bias = -0.8f)
}

/** Lying on the back with the lower back down: pelvis on the floor, the upper back curled [curl] degrees. */
private fun FrameBuilder.supine(curl: Float = 0f, nod: Float = 8f, twist: Float = 0f, sideways: Float = 0f, pelvis: V3 = v(0f, 0.115f), hips: Basis = Basis.SUPINE) {
    body.torso(pelvis, hips, bend = curl, twist = twist, sideways = sideways, nod = nod)
}

/** Both arms flat on the floor beside the hips, nearly straight (leg raises, kicks). */
private fun FrameBuilder.armsBesideHips() {
    for (side in Side.entries) body.arm(side, v(0.1f, BodySize.FIST_RADIUS, side.sign * 0.22f), v(-0.3f, 0.2f, side.sign * 1f))
}

/** A straight leg of a figure on its back raised [raise] degrees off the floor and [out] degrees to its side, toes pointed. */
private fun FrameBuilder.straightLeg(side: Side, raise: Float, out: Float = 2f, knee: Float = 3f) {
    val r = rad(raise)
    val o = rad(out)
    val dir = v(cos(r) * cos(o), sin(r) * cos(o), side.sign * sin(o))
    val front = orthogonal(V3.Y, dir)
    val shin = dir
    body.legAngles(side, dir, knee, fold = -front, foot = pointedAlong(shin, front, 22f))
}

// ---- Ab wheel ------------------------------------------------------------------------------------------

/** The ab wheel rolling on the floor at [x]: the wheel and its handles across the body. */
private fun FrameBuilder.abWheel(x: Float) {
    val axle = v(x, AB_WHEEL)
    add(Disc(axle, V3.Z, AB_WHEEL, 0.07f, Ink.PLATE, hub = 0.03f, bias = -0.05f))
    add(Rod(axle - V3.Z * 0.17f, axle + V3.Z * 0.17f, 0.016f, Ink.METAL, bias = -0.02f))
    for (s in listOf(-1f, 1f)) add(Rod(axle + V3.Z * (s * 0.09f), axle + V3.Z * (s * 0.16f), 0.024f, Ink.FRAME, bias = 0.02f))
}

/** Radius of the ab wheel (its axle height). */
private const val AB_WHEEL = 0.09f

/**
 * Ab wheel rollout from the knees: the hands on the wheel under the shoulders, the wheel rolls out
 * until the body is long and low with the arms overhead, then the abs pull it back. The arms stay
 * straight and the knees stay planted; the trunk lean is solved so the hands keep their reach.
 */
internal fun abWheelRollout() = Motion.rep(Track.rep(go = 1.5f, hold = 0.3f, back = 1.2f, rest = 0.45f), Camera(22f, 4f)) { p ->
    val knee = v(0f, BodySize.KNEE_RADIUS + 0.004f)
    val thigh = lerp(-2f, 52f, p)
    val pelvis = knee + dirXY(90f - thigh) * BodySize.THIGH
    val wheelX = lerp(0.42f, 1.28f, p)
    val hand = v(wheelX, AB_WHEEL)
    val reach = (BodySize.UPPER_ARM + BodySize.FOREARM) * 0.975f
    val curl = lerp(14f, 2f, p)
    val lean = solve(40f, 100f) { lean ->
        val rig = Rig().apply { torso(pelvis, Basis.UPRIGHT.pitch(lean), bend = curl) }
        rig.shoulders().distanceTo(hand) - reach
    }
    body.torso(pelvis, Basis.UPRIGHT.pitch(lean), bend = curl, nod = lerp(14f, 4f, p))
    // The shins flat behind the knees, toes tucked.
    val shin = v(-0.97f, 0.24f).unit()
    for (side in Side.entries) {
        val thighDir = (knee.withZ(side.sign * BodySize.HIP_HALF) - body.hip(side)).unit()
        val bend = deg(kotlin.math.acos((thighDir dot shin).coerceIn(-1f, 1f)))
        body.legAngles(side, thighDir, bend, fold = shin, foot = Foot(dirXY(250f), dirXY(340f)))
        body.arm(side, hand.withZ(side.sign * 0.12f), v(-1f, -0.1f, side.sign * 0.5f))
    }
    abWheel(wheelX)
    longMat(-0.6f, 1.5f)
}

// ---- Planks --------------------------------------------------------------------------------------------

/**
 * A plank on the toes, feet [feet] apart, with the shoulder line at [shoulderY]; [twist] turns the
 * shoulders about the body (positive lifts the near shoulder). Returns the plank angle.
 */
private fun FrameBuilder.toesPlank(shoulderY: Float, feet: Float = 0.2f, twist: Float = 0f, nod: Float = 8f): Float {
    val legs = sqrt(LEGS * LEGS - (feet / 2 - BodySize.HIP_HALF).let { it * it })
    val line = legs + SPINE
    val angle = deg(asin((shoulderY - PLANK_ANKLE.y) / line))
    // A quarter of the turn in the hips, the rest in the upper back.
    val hips = Basis.UPRIGHT.pitch(90f - angle).turn(twist * 0.25f)
    body.torso(PLANK_ANKLE + dirXY(angle) * legs, hips, twist = twist * 0.75f, nod = nod)
    for (side in Side.entries) body.leg(side, PLANK_ANKLE.withZ(side.sign * feet / 2), v(0f, -1f, 0f), onToes(angle))
    return angle
}

/**
 * Plank shoulder taps: in a high plank with the feet apart, one hand lifts and taps the opposite
 * shoulder, goes back down, then the other; the hips stay level.
 */
internal fun plankShoulderTap() = Motion.cycle(2.6f, camera = Camera(46f, 10f)) { phase ->
    val t = phase * 2.6f
    val taps = Side.entries.associateWith { side ->
        val start = if (side == Side.NEAR) 0.15f else 1.45f
        ramp(t, start to 0f, start + 0.4f to 1f, start + 0.65f to 1f, start + 1.05f to 0f)
    }
    // The shoulders turn a little with the reaching arm.
    val shift = 4f * (taps.getValue(Side.NEAR) - taps.getValue(Side.FAR))
    val angle = toesPlank(HIGH_SHOULDER, feet = 0.4f, twist = shift)
    val handX = PLANK_ANKLE.x + (sqrt(LEGS * LEGS - 0.11f * 0.11f) + SPINE) * cos(rad(angle))
    for (side in Side.entries) {
        val tap = taps.getValue(side)
        val floor = v(handX, BodySize.FIST_RADIUS, side.sign * 0.2f)
        val other = body.shoulder(side.other)
        val onShoulder = other + body.chest.f * 0.1f + body.chest.u * 0.03f + body.chest.l * (side.other.sign * 0.02f)
        // The arm swings between its pose on the floor and its pose on the shoulder (both reached
        // exactly), the upper arm and the elbow bend blended, so the elbow stays under the body.
        body.arm(side, floor, v(-1f, 0.2f, side.sign * 0.8f))
        val down = body.armOf(side)
        if (tap > 0f) {
            body.arm(side, onShoulder, v(-0.3f, -1f, 0f))
            val up = body.armOf(side)
            // The elbow bends first, lifting the hand off the floor, then the upper arm swings across.
            val e = Ease.IN_OUT.apply(tap)
            val b = Ease.IN_OUT.apply((tap / 0.6f).coerceAtMost(1f))
            val dir = lerp((down.elbow - down.shoulder).unit(), (up.elbow - up.shoulder).unit(), e).unit()
            body.armAngles(side, dir, lerp(bendOf(down), bendOf(up), b), fold = lerp(foldOf(down), foldOf(up), b))
        }
    }
    longMat(-1.0f, 0.7f)
}

/** How far the elbow of [arm] is bent, in degrees. */
private fun bendOf(arm: ArmPose): Float =
    deg(kotlin.math.acos(((arm.elbow - arm.shoulder).unit() dot (arm.hand - arm.elbow).unit()).coerceIn(-1f, 1f)))

/** The way the forearm of [arm] folds from its upper arm. */
private fun foldOf(arm: ArmPose): V3 = orthogonal(arm.hand - arm.elbow, (arm.elbow - arm.shoulder).unit())

/** One arm of an up-down plank: on the forearm ([hand] 0), its hand under the shoulder ([hand] 1), or between. */
private fun FrameBuilder.upDownArm(side: Side, hand: Float, elbowX: Float, handX: Float) {
    val forearm = v(elbowX + sqrt(BodySize.FOREARM * BodySize.FOREARM - 0.06f * 0.06f), BodySize.FIST_RADIUS, side.sign * (BodySize.SHOULDER_HALF - 0.06f))
    val planted = v(handX, BodySize.FIST_RADIUS, side.sign * 0.2f)
    val target = lerp(forearm, planted, hand) + V3.Y * (0.07f * sin(PI.toFloat() * hand))
    body.arm(side, target, lerp(v(-0.3f, -1f, side.sign * 0.1f), v(-1f, -0.2f, side.sign * 0.4f), hand))
}

/**
 * Plank up-down: from a forearm plank one hand, then the other, is planted under its shoulder and
 * the arms push up to a high plank; then down onto one forearm, then the other. The next repetition
 * leads with the other arm. The shoulders tilt a little while the arms are on different levels.
 */
internal fun plankUpDown(): Motion {
    val loop = 4.8f
    return Motion.cycle(loop, camera = Camera(34f, 10f)) { phase ->
        val t = phase * loop % (loop / 2)
        val lead = if (phase < 0.5f) Side.NEAR else Side.FAR
        // How far each arm is from its forearm (0) to its hand (1), and the shoulder heights.
        val first = ramp(t, 0.2f to 0f, 0.55f to 1f, 1.35f to 1f, 1.7f to 0f)
        val second = ramp(t, 0.5f to 0f, 0.85f to 1f, 1.55f to 1f, 1.95f to 0f)
        val up = ramp(t, 0.8f to 0f, 1.1f to 1f, 1.3f to 1f, 1.7f to 0f)
        val h = Side.entries.associateWith { side ->
            val arm = if (side == lead) first else second
            lerp(FOREARM_SHOULDER, lerp(0.44f, HIGH_SHOULDER, up), arm)
        }
        val near = h.getValue(Side.NEAR)
        val far = h.getValue(Side.FAR)
        val twist = deg(asin(((near - far) / (2 * BodySize.SHOULDER_HALF)).coerceIn(-1f, 1f)))
        toesPlank((near + far) / 2, feet = 0.3f, twist = twist)
        val elbowX = PLANK_ANKLE.x + (sqrt(LEGS * LEGS - 0.06f * 0.06f) + SPINE) * cos(asin((FOREARM_SHOULDER - PLANK_ANKLE.y) / (sqrt(LEGS * LEGS - 0.06f * 0.06f) + SPINE)))
        val handX = PLANK_ANKLE.x + (sqrt(LEGS * LEGS - 0.06f * 0.06f) + SPINE) * cos(asin((HIGH_SHOULDER - PLANK_ANKLE.y) / (sqrt(LEGS * LEGS - 0.06f * 0.06f) + SPINE)))
        for (side in Side.entries) upDownArm(side, if (side == lead) first else second, elbowX, handX)
        longMat(-1.0f, 0.9f)
    }
}

/**
 * Side plank hip dips, seen from the front: on the far forearm with the feet stacked, the hips lower
 * towards the floor and rise again a little past the straight line. The elbow stays planted: the
 * waist bends sideways so the shoulder stays an upper arm above it.
 */
internal fun sidePlankHipDip() = Motion.rep(Track.rep(go = 1.0f, hold = 0.15f, back = 0.9f, rest = 0.35f), Camera(84f, 6f)) { p ->
    val feet = v(0f, 0.07f, 0.62f)
    val legLine = BodySize.THIGH + BodySize.SHIN - 0.01f
    /**
     * The straight bottom leg at [angle] from its foot; the pelvis turns 0.6 × [bend] further at the
     * hips and the waist bends [bend] degrees sideways (towards the ceiling when positive).
     */
    fun pose(angle: Float, bend: Float): Rig = Rig().apply {
        val legs = Basis.UPRIGHT.roll(angle - 90f)
        val hips = legs.roll(0.6f * bend)
        val farHip = feet - legs.l * 0.03f + legs.u * legLine
        torso(farHip + hips.l * BodySize.HIP_HALF, hips, sideways = bend, nod = -6f)
    }
    // The straight body: the far shoulder an upper arm above the floor; the elbow stays under it.
    val straight = solve(-30f, 40f) { a -> pose(a, 4f).shoulder(Side.FAR).y - FOREARM_SHOULDER }
    val s0 = pose(straight, 4f).shoulder(Side.FAR)
    val elbow = v(s0.x, BodySize.ELBOW_RADIUS, s0.z)
    val angle = lerp(straight + 3f, straight - 10f, p)
    val bend = solve(-8f, 50f) { b -> pose(angle, b).shoulder(Side.FAR).distanceTo(elbow) - (FOREARM_SHOULDER - BodySize.ELBOW_RADIUS) }
    val legs = Basis.UPRIGHT.roll(angle - 90f)
    val hips = legs.roll(0.6f * bend)
    val pelvis = feet - legs.l * 0.03f + legs.u * legLine + hips.l * BodySize.HIP_HALF
    body.torso(pelvis, hips, sideways = bend, nod = -6f)
    body.leg(Side.FAR, feet - legs.l * 0.03f, legs.f, Foot(legs.f, legs.u))
    // The top leg stays straight: its foot rests on the bottom one, sliding a little along it.
    val nearHip = body.hip(Side.NEAR)
    body.leg(Side.NEAR, nearHip + (feet + legs.l * 0.09f - nearHip).unit() * legLine, legs.f, Foot(legs.f, legs.u))
    val hand = elbow + v(BodySize.FOREARM, BodySize.FIST_RADIUS - BodySize.ELBOW_RADIUS, 0f)
    val shoulder = body.shoulder(Side.FAR)
    body.arm(Side.FAR, hand, elbow - (shoulder + hand) * 0.5f)
    body.arm(Side.NEAR, pelvis + hips.l * 0.19f + hips.u * 0.05f, hips.l + hips.u * 0.6f - hips.f * 0.3f)
}

// ---- On the back -----------------------------------------------------------------------------------------

/** Flutter kicks: on the back with the head and shoulders up, the straight legs kick up and down in turn, low over the floor. */
internal fun flutterKicks() = Motion.cycle(1.6f, cycles = 2, camera = Camera(-26f, 8f)) { phase ->
    val s = sin(phase * TAU)
    supine(curl = 14f, nod = 14f)
    armsBesideHips()
    for (side in Side.entries) straightLeg(side, 16f + 9f * s * side.sign)
    longMat(-0.95f, 1.0f)
}

/**
 * Scissor kicks, seen from above the feet: on the back with the straight legs held low, they open
 * and cross, the near leg over the far one, open again, then the far leg over.
 */
internal fun scissorKicks() = Motion.cycle(2.0f, camera = Camera(-18f, 54f)) { phase ->
    val open = cos(phase * 2 * TAU)
    val over = sin(phase * TAU)
    supine(curl = 12f, nod = 12f)
    armsBesideHips()
    for (side in Side.entries) straightLeg(side, 18f + 7f * over * side.sign, out = 11f * open)
    longMat(-0.95f, 1.0f)
}

/**
 * Heel taps, seen from above: on the back with the knees bent and the shoulders curled up, the
 * trunk bends sideways so one hand, then the other, reaches the heel on its side.
 */
internal fun heelTaps() = Motion.cycle(2.2f, camera = Camera(-14f, 58f)) { phase ->
    val s = sin(phase * TAU)
    // A deep side bend brings the shoulder down towards the hip, so the hand reaches the heel.
    supine(curl = 28f, nod = 14f, sideways = 36f * s)
    val ankleX = 0.38f
    body.standOn(ankleX, width = 0.34f, out = 6f, pole = v(0.3f, 1f, 0.1f))
    for (side in Side.entries) {
        val reach = max(0f, s * side.sign)
        // The fingertips beside the heel, outside the thigh.
        val heel = body.legOf(side).heel + v(-0.08f, 0f, side.sign * 0.1f)
        val shoulder = body.shoulder(side)
        val along = v(0.95f, 0.1f, side.sign * 0.3f)
        val dir = lerp(along.unit(), (heel - shoulder).unit(), Ease.IN_OUT.apply(reach)).unit()
        body.armAngles(side, dir, 6f, fold = V3.Y)
    }
    longMat(-0.95f, 0.75f)
}

/** Toe-touch crunch: on the back with the straight legs vertical, the shoulders curl up as the hands reach for the toes. */
internal fun toeTouchCrunch() = Motion.rep(Tempo.liftFirst(), Camera(-24f)) { p ->
    supine(curl = lerp(2f, 40f, p), nod = lerp(8f, 22f, p))
    for (side in Side.entries) straightLeg(side, 86f, out = 3f, knee = 6f)
    for (side in Side.entries) {
        val toes = body.legOf(side).toe
        val shoulder = body.shoulder(side)
        val start = v(0.25f, 1f, side.sign * 0.05f).unit()
        val dir = lerp(start, (toes - shoulder).unit() + V3.Z * (side.sign * 0.05f), p).unit()
        body.armAngles(side, dir, 5f, fold = body.chest.u)
    }
    longMat(-0.95f, 0.7f)
}

/**
 * Lying windshield wipers, seen from the feet: on the back with the arms out in a T and the straight
 * legs vertical, the pelvis turns so the legs lower to one side, come up and lower to the other; the
 * shoulders stay down.
 */
internal fun lyingWindshieldWiper() = Motion.cycle(4.4f, camera = Camera(72f, 22f)) { phase ->
    val turn = 68f * sin(phase * TAU)
    val roll = abs(sin(phase * TAU))
    val hips = Basis.SUPINE.turn(turn)
    supine(nod = 6f, twist = -turn, pelvis = v(0f, 0.115f + 0.035f * roll), hips = hips)
    for (side in Side.entries) {
        body.legAngles(side, limbDir(body.hips, side, 92f, 2f), 4f, fold = -body.hips.u, foot = pointedAlong(body.hips.f, -body.hips.u, 24f))
        // The arms out in a T, flat on the floor and nearly straight.
        val shoulder = body.shoulder(side)
        val dy = shoulder.y - BodySize.FIST_RADIUS
        val out = sqrt((0.582f * 0.582f - dy * dy - 0.03f * 0.03f).coerceAtLeast(0.1f))
        body.arm(side, v(shoulder.x + 0.03f, BodySize.FIST_RADIUS, shoulder.z + side.sign * out), v(-1f, 0.4f, 0f))
    }
    longMat(-0.95f, 0.6f)
}

// ---- Decline bench, bar, cable ---------------------------------------------------------------------------

/** Slope of the decline bench (the head end lower). */
private const val DECLINE = 24f

/**
 * Decline sit-up: on a decline bench with the knees over its top end and the feet hooked under the
 * ankle rollers, the trunk curls up from lying back along the bench until the chest nears the thighs.
 */
internal fun declineSitUp() = Motion.rep(Tempo.liftFirst(), Camera(-24f, 4f)) { p ->
    val along = dirXY(DECLINE)
    val normal = dirXY(DECLINE + 90f)
    val pelvis = v(0f, 0.9f)
    val surface = pelvis - normal * 0.115f
    val lean = lerp(-90f - DECLINE, 2f, p)
    body.torso(pelvis, Basis.UPRIGHT.pitch(lean), bend = 26f * sin(PI.toFloat() * p) + lerp(4f, 18f, p), nod = lerp(14f, 10f, p))
    val knee = pelvis + dirXY(DECLINE + 12f) * BodySize.THIGH
    val ankle = knee + dirXY(-78f) * BodySize.SHIN
    for (side in Side.entries) body.leg(side, ankle.withZ(side.sign * 0.1f), v(0.6f, 1f, 0f), Foot(dirXY(12f), dirXY(102f)))
    for (side in Side.entries) body.arm(side, body.onChest(0.14f, -0.12f, side.sign * 0.07f), body.chest.dir(0f, -1f, side.sign * 1f))
    // The bench: the pad along the slope, the knee pad at its top end, the ankle rollers, the frame.
    val low = surface - along * 1.05f
    val high = surface + along * 0.28f
    pad(low - normal * 0.04f, high - normal * 0.04f, width = 0.3f, bias = -0.2f)
    for (s in listOf(-1f, 1f)) add(Rod(ankle + dirXY(12f) * 0.08f + V3.Z * (s * 0.04f), ankle + dirXY(12f) * 0.08f + V3.Z * (s * 0.2f), 0.045f, Ink.PAD, bias = 0.1f))
    val roller = ankle + dirXY(12f) * 0.08f
    add(Rod(roller, v(roller.x - 0.05f, 0.03f), 0.03f, Ink.FRAME, bias = -0.3f))
    add(Rod(low - normal * 0.1f, v(low.x + 0.05f, 0.03f), 0.03f, Ink.FRAME, bias = -0.3f))
    add(Rod(v(low.x - 0.1f, 0.03f), v(roller.x + 0.15f, 0.03f), 0.03f, Ink.FRAME, bias = -0.35f))
    add(Rod(high - normal * 0.1f, roller - V3.Y * 0.05f, 0.03f, Ink.FRAME, bias = -0.3f))
}

/**
 * Hanging oblique knee raise, seen from the front: from a dead hang the knees come up and across to
 * one side, the pelvis turning and tilting, then down and up to the other side.
 */
internal fun hangingObliqueKneeRaise() = Motion.cycle(4.4f, camera = Camera(70f, 4f)) { phase ->
    val t = phase * 4.4f
    val near = ramp(t, 0.3f to 0f, 1.2f to 1f, 1.4f to 1f, 2.2f to 0f)
    val far = ramp(t, 2.5f to 0f, 3.4f to 1f, 3.6f to 1f, 4.4f to 0f)
    val raise = max(near, far)
    val side = near - far
    val barY = 2.3f
    val half = 0.3f
    val shoulder = v(-0.02f, barY - armReach(half - BodySize.SHOULDER_HALF, 0.02f, 0.985f))
    val turn = 40f * side
    val hips = Basis.UPRIGHT.pitch(-8f * raise).turn(turn).roll(16f * side)
    // Place the pelvis so the shoulder line hangs where the arms reach.
    val probe = Rig().apply { torso(V3.ZERO, hips, twist = -turn, sideways = -16f * side) }
    body.torso(shoulder - probe.shoulders(), hips, twist = -turn, sideways = -16f * side, nod = 6f * raise)
    for (s in Side.entries) body.arm(s, v(0f, barY, s.sign * half), v(-0.1f, -1f, s.sign * 1f))
    for (s in Side.entries) bentLeg(s, lerp(4f, 100f, raise), lerp(8f, 112f, raise), out = 3f)
    pullUpBar(0f, barY)
}

/**
 * Cable side bend, seen from the front: side-on to a low pulley with the handle in the near hand,
 * bending sideways towards the machine and back up past upright; the far hand behind the head.
 */
internal fun cableSideBend() = Motion.rep(Tempo.lowerFirst(), Camera(84f)) { p ->
    body.torso(v(0f, BodySize.STAND), sideways = lerp(-8f, 24f, p))
    body.standOn(0f, width = 0.32f)
    body.armAngles(Side.NEAR, v(0.03f, -1f, 0.16f), 6f, fold = V3.X)
    val hand = body.handOf(Side.NEAR)
    add(Rod(hand - V3.X * 0.06f, hand + V3.X * 0.06f, 0.02f, Ink.METAL))
    body.arm(Side.FAR, body.head(-0.13f, 0.03f, -0.05f), body.chest.dir(0f, 0.4f, -1f))
    cableStack(0f, v(0f, 0.12f, 0.7f), hand, lift = (1 - p) * 0.12f, z = 0.84f)
}
