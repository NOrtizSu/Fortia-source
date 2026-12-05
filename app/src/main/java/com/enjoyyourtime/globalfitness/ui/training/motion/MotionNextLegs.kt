package com.enjoyyourtime.globalfitness.ui.training.motion

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

// Glute, hip and leg patterns added after 1.11: side-lying and all-fours hip work, banded walks,
// bridges and hip thrusts, a curtsy lunge, the glute-ham raise, slider curls, box squats, stiff-leg
// deadlifts and step-downs. They reuse the shared helpers and leave the other patterns untouched.

/** Hip joints to the shoulder line. */
private const val SPINE = BodySize.LOWER_SPINE + BodySize.UPPER_SPINE - BodySize.SHOULDER_DROP

/** Lying on the far side: chest towards +Z (the viewer of a side view), head towards +X, the near side up. */
private val SIDE_LYING = Basis(V3.Z, V3.X, V3.Y)

/** Height of the pelvis of a figure lying on its side. */
private const val SIDE_PELVIS = 0.2f

/** A mat on the floor from [x0] to [x1] (context: it may be cropped). */
private fun FrameBuilder.floorMat(x0: Float, x1: Float, z0: Float = -0.35f, z1: Float = 0.35f) {
    box(v(x0, 0f, z0), v(x1, 0.012f, z1), Ink.PAD, fit = false, bias = -0.8f)
}

/**
 * Lying on the far side with the pelvis at [x]: the upper spine bends up so the lower shoulder rests
 * on the mat, the head lies on the lower arm stretched overhead and the top hand rests on the top hip
 * ([handOnHip]) or is planted on the mat in front of the chest. The legs are left to the pattern.
 */
private fun FrameBuilder.sideLying(x: Float, handOnHip: Boolean = false) {
    body.torso(v(x, SIDE_PELVIS), SIDE_LYING, sideways = 14f, tilt = -16f)
    val far = body.shoulder(Side.FAR)
    body.arm(Side.FAR, v(far.x + 0.56f, BodySize.FIST_RADIUS + 0.014f, 0.02f), v(0f, 0.4f, 1f))
    val near = body.shoulder(Side.NEAR)
    if (handOnHip) {
        body.arm(Side.NEAR, body.onHips(0.03f, 0.08f, 0.2f), v(-0.2f, 1f, -0.6f))
    } else {
        body.arm(Side.NEAR, v(near.x - 0.12f, BodySize.FIST_RADIUS + 0.012f, 0.32f), v(0f, 0.6f, -0.6f))
    }
    floorMat(x - 0.85f, x + 1.25f)
}

/** A foot flexed at about a right angle to a straight leg along [leg], its toes pointing towards [toes]. */
private fun flexedFoot(leg: V3, toes: V3): Foot {
    val up = -leg.unit()
    return Foot(orthogonal(toes, up), up)
}

/**
 * Banded clamshell, seen from the front of the body: lying on the side with the hips and knees
 * bent and the feet stacked, the top knee opens against a band round the thighs, the feet together.
 */
internal fun clamshell() = Motion.rep(Tempo.liftFirst(), Camera(40f, 26f)) { p ->
    sideLying(0f, handOnHip = true)
    // The feet in line with the trunk behind the hips, the lower one on the mat, the upper one on it.
    val farAnkle = v(-0.6f, 0.07f, 0f)
    body.leg(Side.FAR, farAnkle, v(0f, -0.12f, 1f))
    val open = rad(lerp(0f, 58f, p))
    body.leg(Side.NEAR, farAnkle + V3.Y * 0.082f, v(0f, sin(open) - 0.08f * cos(open), cos(open)))
    val near = body.legOf(Side.NEAR)
    val far = body.legOf(Side.FAR)
    val a = lerp(near.hip, near.knee, 0.82f)
    val b = lerp(far.hip, far.knee, 0.82f)
    band(listOf(a + V3.Y * 0.07f, a + V3.Z * 0.07f, b + V3.Z * 0.07f, b - V3.Y * 0.07f), bias = 0.15f)
}

/**
 * Side-lying leg raise, seen from the front of the body: lying on the side with the legs long and
 * stacked, the top leg rises to about 45° and lowers without resting on the other.
 */
internal fun sideLyingLegRaise() = Motion.rep(Tempo.liftFirst(), Camera(8f, 14f)) { p ->
    sideLying(0f)
    // Both legs a little in front of the trunk, the lower one sloping down to the mat.
    val base = v(-cos(rad(8f)), 0f, sin(rad(8f)))
    val farDir = (base + V3.Y * -0.07f).unit()
    body.legAngles(Side.FAR, farDir, 3f, fold = -V3.Z, foot = flexedFoot(farDir, V3.Z))
    val raise = rad(lerp(-9f, 44f, p))
    val nearDir = (base * cos(raise) + V3.Y * sin(raise)).unit()
    body.legAngles(Side.NEAR, nearDir, 3f, fold = -V3.Z, foot = flexedFoot(nearDir, V3.Z))
}

/**
 * Fire hydrant, seen from behind: on all fours, the near knee (bent about 90°) swings out to the
 * side until the thigh is nearly level with the hips; the shin keeps pointing back.
 */
internal fun fireHydrant() = Motion.rep(Tempo.liftFirst(), Camera(-68f, 16f)) { p ->
    allFours()
    val open = rad(lerp(0f, 74f, p))
    val knee = lerp(105f, 92f, p)
    val thigh = v(0f, -cos(open), sin(open))
    // The kneeling foot (toes tucked) of [allFours], turned with the thigh about the forward axis.
    fun turned(d: V3) = v(d.x, d.y * cos(open), -d.y * sin(open))
    val shin = 270f - knee
    body.legAngles(Side.NEAR, thigh, knee, fold = -V3.X, foot = Foot(turned(dirXY(shin + 85f)), turned(dirXY(shin + 175f))))
}

/**
 * Banded monster walk, seen from the front and the side: a quarter squat with a band round the
 * knees, two diagonal steps forward (each foot forward and out) and two back the same way.
 */
internal fun monsterWalk() = Motion.cycle(3.6f, camera = Camera(38f, 6f)) { phase ->
    val q = phase * 4
    val i = q.toInt().coerceAtMost(3)
    val f = Ease.IN_OUT.apply(q - i)
    val stride = 0.36f
    // How far forward each foot is: near out, far out, far back, near back.
    val nearX = stride * when (i) {
        0 -> f
        1, 2 -> 1f
        else -> 1 - f
    }
    val farX = stride * when (i) {
        0 -> 0f
        1 -> f
        2 -> 1 - f
        else -> 0f
    }
    val swing = sin(PI.toFloat() * f)
    val nearMoving = i == 0 || i == 3
    val nearZ = 0.21f + (if (nearMoving) 0.1f * swing else 0f)
    val farZ = -0.21f - (if (!nearMoving) 0.1f * swing else 0f)
    body.torso(v((nearX + farX) / 2 - 0.08f, 0.77f, (nearZ + farZ) / 2), Basis.UPRIGHT.pitch(18f), nod = -10f)
    body.stand(Side.NEAR, nearX, z = nearZ, floor = if (nearMoving) 0.06f * swing else 0f, out = 12f, pole = v(1f, 0.1f, 0.4f))
    body.stand(Side.FAR, farX, z = farZ, floor = if (!nearMoving) 0.06f * swing else 0f, out = 12f, pole = v(1f, 0.1f, -0.4f))
    for (side in Side.entries) body.arm(side, body.onHips(0.05f, 0.1f, side.sign * 0.2f), v(-0.6f, 0f, side.sign * 1f))
    val kn = body.legOf(Side.NEAR).knee
    val kf = body.legOf(Side.FAR).knee
    band(listOf(kn + v(0.04f, 0.04f, 0.03f), kf + v(0.04f, 0.04f, -0.03f)), bias = 0.1f)
}

/**
 * The trunk of a figure lying on its back with the shoulder blades on the floor at [shoulders],
 * the hips raised [angle] degrees, the arms long on the floor by the sides.
 */
private fun FrameBuilder.floorBridge(shoulders: V3, angle: Float) {
    val pelvis = shoulders + dirXY(angle) * SPINE
    body.torso(pelvis, Basis.UPRIGHT.pitch(-90f - angle), nod = 10f + angle)
    for (side in Side.entries) body.arm(side, v(shoulders.x + 0.52f, BodySize.FIST_RADIUS + 0.01f, side.sign * 0.3f), v(0f, 0f, side.sign * 1f))
}

/**
 * Frog pump, seen three-quarter from beside the head, so both the hip lift and the knees fallen out
 * show: lying on the back with the soles of the feet together close to the glutes, the hips push up
 * until they are in line with the thighs.
 */
internal fun frogPump() = Motion.rep(Track.rep(go = 0.6f, hold = 0.3f, back = 0.7f, rest = 0.3f), Camera(-38f, 18f)) { p ->
    floorBridge(v(-0.47f, 0.145f), lerp(3f, 24f, p))
    for (side in Side.entries) {
        // On the outer edges of the feet, the soles together.
        val ankle = v(0.24f, 0.058f, side.sign * 0.076f)
        body.leg(side, ankle, v(0.1f, 0.55f, side.sign * 1f), Foot(v(1f, 0.12f, 0f).unit(), V3.Z * side.sign))
    }
    floorMat(-1.05f, 0.65f)
}

/** A bench across the picture for hip thrusts, its top at [top] in front of the shoulder blades. */
private fun FrameBuilder.thrustBench(top: Float = 0.43f) {
    box(v(-0.84f, 0f, -0.62f), v(-0.55f, top, 0.62f), Ink.PAD, bias = -0.3f)
}

/** Shoulder line of a hip thrust: on the edge of the bench. */
private val THRUST_SHOULDERS = v(-0.52f, 0.47f)

/** Places the trunk of a hip thrust for the driver [p]: from sitting low (0, the hips 40° below the shoulders) to the bridge (1); returns the pelvis. */
private fun FrameBuilder.thrustTrunk(p: Float): V3 {
    val angle = lerp(-40f, 2f, p)
    val pelvis = THRUST_SHOULDERS + dirXY(angle) * SPINE
    val basis = Basis.UPRIGHT.pitch(-90f - angle)
    body.torso(pelvis, basis, nod = 26f)
    return pelvis
}

/**
 * Single-leg hip thrust: the upper back on a bench, one foot planted and the other knee pulled up
 * towards the chest, the hips rise until the body is straight from shoulders to knee.
 */
internal fun singleLegHipThrust() = Motion.rep(Tempo.liftFirst(), Camera(-24f)) { p ->
    thrustTrunk(p)
    body.stand(Side.NEAR, 0.34f, z = 0.13f, out = 8f, pole = v(0.3f, 1f, 0.2f))
    // The free leg tucked: the hip flexed past a right angle, the knee bent, moving with the pelvis.
    val hips = body.hips
    val thigh = hips.dir(sin(rad(112f)), -cos(rad(112f)), -0.06f)
    // Placed once to find the shin, then again with the foot flexed along the front of the shin.
    body.legAngles(Side.FAR, thigh, 100f, fold = -hips.u)
    val leg = body.legOf(Side.FAR)
    val shin = (leg.ankle - leg.knee).unit()
    body.legAngles(Side.FAR, thigh, 100f, fold = -hips.u, foot = Foot(orthogonal(leg.apex, shin), -shin))
    // The arms along the top of the bench, elbows out.
    for (side in Side.entries) body.arm(side, v(-0.68f, 0.43f + BodySize.FIST_RADIUS, side.sign * 0.5f), v(-0.3f, -0.2f, side.sign * 1f))
    thrustBench()
}

/**
 * B-stance hip thrust: a barbell across the hips, the near foot planted and working, the far foot a
 * little further forward resting on its heel with the toes up.
 */
internal fun bStanceHipThrust() = Motion.rep(Tempo.liftFirst(), Camera(-24f)) { p ->
    val pelvis = thrustTrunk(p)
    body.stand(Side.NEAR, 0.34f, z = 0.13f, out = 8f, pole = v(0.3f, 1f, 0.2f))
    val dir = dirXY(48f)
    val up = dirXY(138f)
    val heel = v(0.6f, BodySize.FOOT_RADIUS, -0.13f)
    body.leg(Side.FAR, heel + dir * BodySize.HEEL + up * BodySize.SOLE, v(0.3f, 1f, -0.2f), Foot(dir, up))
    val bar = pelvis + body.hips.f * 0.15f + body.hips.u * 0.02f
    barbell(bar, plateRadius = 0.2f)
    for (side in Side.entries) body.arm(side, bar.withZ(side.sign * 0.4f), v(0f, -1f, side.sign * 0.6f))
    thrustBench()
}

/**
 * Dumbbell curtsy lunge: the far foot steps back and across behind the near one, the back knee
 * drops towards the floor with the hips square; then back to standing.
 */
internal fun curtsyLunge() = Motion.rep(Track.rep(go = 1.3f, hold = 0.2f, back = 1.1f, rest = 0.4f), Camera(62f, 6f)) { p ->
    val step = Ease.IN_OUT.apply((p / 0.42f).coerceIn(0f, 1f))
    val sink = Ease.IN_OUT.apply(((p - 0.3f) / 0.7f).coerceIn(0f, 1f))
    val pelvis = v(lerp(0f, -0.19f, step), lerp(lerp(BodySize.STAND, 0.85f, step), 0.5f, sink), lerp(0f, 0.05f, step))
    body.torso(pelvis, Basis.UPRIGHT.pitch(lerp(2f, 8f, sink)).turn(-6f * step))
    body.stand(Side.NEAR, 0f, z = 0.12f, out = 6f)
    body.stand(
        Side.FAR,
        lerp(-0.02f, -0.46f, step),
        z = lerp(-0.12f, 0.26f, step),
        floor = 0.07f * sin(PI.toFloat() * step) * (1 - sink),
        lift = lerp(0f, 50f, Ease.IN_OUT.apply(((p - 0.15f) / 0.85f).coerceIn(0f, 1f))),
        out = lerp(6f, -8f, step),
        pole = v(0.4f, -1f, 0.25f),
    )
    for (side in Side.entries) {
        body.hang(side, forward = 0f, out = 8f)
        dumbbell(body.handOf(side), axis = V3.X)
    }
}

/**
 * Glute-ham raise on a GHD: the knees just behind the pad and the feet against the plate, the body
 * straight from the knees to the head rises from horizontal to upright, the knees bending to 90°.
 */
internal fun gluteHamRaise() = Motion.rep(Track.rep(go = 1.3f, hold = 0.2f, back = 1.6f, rest = 0.5f), Camera(24f)) { p ->
    val knee = v(-0.08f, 1.02f)
    // The knees just short of straight at the bottom, so they always bend the right way.
    val rise = lerp(3f, 86f, p)
    val up = dirXY(rise)
    body.torso(knee + up * BodySize.THIGH, Basis.UPRIGHT.pitch(90f - rise), nod = lerp(-8f, 6f, p))
    for (side in Side.entries) {
        val k = knee.withZ(side.sign * BodySize.HIP_HALF)
        // Shins level behind the knees, the soles pressed against the plate with the toes down.
        body.leg(side, k - V3.X * BodySize.SHIN, v(0.3f, -1f, 0f), Foot(dirXY(262f), dirXY(352f)))
    }
    for (side in Side.entries) body.arm(side, body.onChest(0.14f, -0.12f, side.sign * 0.05f), body.chest.dir(0f, -1f, side.sign * 1f))
    // The knee pad in front of and below the knees, touching the thighs at every angle of the rise.
    val padRadius = 0.11f
    val pad = knee + dirXY(-45f) * ((BodySize.THIGH_RADIUS + padRadius + 0.005f) / sin(rad(45f)))
    add(Rod(pad.withZ(-0.22f), pad.withZ(0.22f), padRadius, Ink.PAD, bias = -0.1f))
    // Ankle rollers over the backs of the ankles and the foot plate behind the soles.
    val ankle = knee - V3.X * BodySize.SHIN
    roller(ankle + v(0.03f, 0.095f), length = 0.36f, radius = 0.045f)
    add(Block(v(ankle.x - 0.1f, ankle.y - 0.06f), Basis.UPRIGHT, v(0.015f, 0.14f, 0.2f), Ink.FRAME, bias = -0.2f))
    // The frame: a post under the pad, a rail to the foot plate, the base.
    add(Rod(v(pad.x, 0.03f), pad - V3.Y * padRadius, 0.035f, Ink.FRAME, bias = -0.3f))
    add(Rod(v(ankle.x - 0.1f, ankle.y - 0.2f), pad - V3.Y * 0.08f, 0.03f, Ink.FRAME, bias = -0.3f))
    add(Rod(v(ankle.x - 0.1f, 0.03f), v(ankle.x - 0.1f, ankle.y - 0.2f), 0.035f, Ink.FRAME, bias = -0.3f))
    add(Rod(v(ankle.x - 0.2f, 0.03f), v(pad.x + 0.3f, 0.03f), 0.03f, Ink.FRAME, bias = -0.3f))
}

/**
 * Slider hamstring curl: lying on the back with the heels on sliders, the hips lifted; the heels
 * pull in towards the glutes as the hips rise higher, then slide back out to straight legs.
 */
internal fun sliderHamstringCurl() = Motion.rep(Tempo.liftFirst(), Camera(-24f)) { p ->
    val shoulders = v(-0.5f, 0.12f)
    floorBridge(shoulders, lerp(8f, 30f, p))
    val heelX = lerp(0.82f, 0.36f, p)
    // The feet tip further onto the heels as the knees bend.
    val dir = dirXY(lerp(78f, 52f, p))
    val up = dirXY(lerp(168f, 142f, p))
    val slider = 0.012f
    for (side in Side.entries) {
        val heel = v(heelX, slider + BodySize.FOOT_RADIUS, side.sign * 0.1f)
        body.leg(side, heel + dir * BodySize.HEEL + up * BodySize.SOLE, v(0.3f, 1f, 0f), Foot(dir, up))
        add(Disc(v(heelX + 0.02f, slider / 2, side.sign * 0.1f), V3.Y, 0.075f, slider, Ink.FRAME, bias = -0.05f))
    }
    floorMat(-1.05f, 0.4f)
}

/**
 * Box squat with the bar on the upper back: a wide stance, the hips go back and down to sit on a
 * box at knee height with the shins steep, a short pause, then up.
 */
internal fun boxSquat() = Motion.rep(Track.rep(go = 1.2f, hold = 0.45f, back = 0.9f, rest = 0.4f), Camera(22f)) { p ->
    // More lean than a free squat: the hips sit back far enough for the shins to stay steep.
    val lean = lerp(4f, 52f, p)
    val basis = Basis.UPRIGHT.pitch(lean)
    val spine = BodySize.LOWER_SPINE + BodySize.UPPER_SPINE
    val loadAt = basis.u * spine + basis.dir(-0.13f, -0.06f, 0f)
    val boxTop = 0.44f
    // The bar stays over the middle of the feet.
    val pelvis = v(0.05f - loadAt.x, lerp(0.915f, 0.51f, p))
    body.torso(pelvis, basis, nod = -lean * 0.45f)
    body.standOn(0.02f, width = 0.42f, out = 20f, pole = v(1f, 0.1f, 0.35f))
    val bar = pelvis + loadAt
    barbell(bar)
    for (side in Side.entries) body.arm(side, bar.withZ(side.sign * 0.46f), basis.dir(-0.7f, -1f, side.sign * 0.4f))
    box(v(-0.62f, 0f, -0.24f), v(-0.24f, boxTop, 0.24f), Ink.PAD, bias = -0.3f)
}

/**
 * Stiff-leg deadlift: knees nearly locked, the hips push back and the trunk hinges to level with a
 * flat back, the bar lowered close to the legs to mid-shin; then up to standing.
 */
internal fun stiffLegDeadlift() = Motion.rep(Tempo.lowerFirst(), Camera(22f)) { p ->
    val handZ = 0.25f
    val ankleX = -0.03f
    val lean = lerp(-2f, 88f, p)
    // The legs stay long (the knees bend 8° to 16°): the pelvis slides back on their arc as the trunk hinges,
    // so the shoulders stay over the bar, which stays over the middle of the feet.
    val legs = 2 * BodySize.THIGH * cos(rad(lerp(8f, 16f, p) / 2))
    val back = 0.33f * sin(rad(lean.coerceAtLeast(0f)))
    val pelvis = v(ankleX + 0.03f - back, BodySize.ANKLE + sqrt(legs * legs - (0.03f - back) * (0.03f - back)))
    body.torso(pelvis, Basis.UPRIGHT.pitch(lean), nod = -lean * 0.5f)
    body.standOn(ankleX, width = 0.24f, out = 4f, pole = v(1f, 0.1f, 0.1f))
    val shoulders = body.shoulders()
    val barX = lerp(0.12f, 0.13f, p)
    val bar = v(barX, shoulders.y - armReach(handZ - BodySize.SHOULDER_HALF, barX - shoulders.x, straightness = 0.985f))
    barbell(bar)
    for (side in Side.entries) body.arm(side, bar.withZ(side.sign * handZ), v(-0.3f, 0.2f, side.sign * 1f))
}

/**
 * Step-down: standing on one leg on a box, the standing knee bends to lower the free heel in front
 * of the box to a light touch on the floor, then straightens.
 */
internal fun stepDown() = Motion.rep(Track.rep(go = 1.4f, hold = 0.2f, back = 1.0f, rest = 0.4f), Camera(28f)) { p ->
    val boxTop = 0.22f
    box(v(-0.42f, 0f, -0.3f), v(0.1f, boxTop, 0.3f), Ink.PAD, bias = -0.2f)
    val lean = lerp(3f, 22f, p)
    // The near leg works (in view); the pelvis sits over it.
    body.torso(v(lerp(-0.06f, -0.12f, p), lerp(boxTop + BodySize.STAND - 0.01f, boxTop + 0.59f, p), 0.04f), Basis.UPRIGHT.pitch(lean), nod = -lean * 0.4f)
    body.stand(Side.NEAR, -0.1f, z = 0.11f, floor = boxTop, out = 6f, pole = v(1f, 0.1f, 0.1f))
    // The free leg hangs in front of the box edge and reaches down, heel first, to the floor.
    val dir = dirXY(lerp(-25f, 12f, p))
    val up = dirXY(lerp(65f, 102f, p))
    val heel = v(lerp(0.24f, 0.29f, p), lerp(boxTop + 0.15f, BodySize.FOOT_RADIUS + 0.002f, p), -0.1f)
    body.leg(Side.FAR, heel + dir * BodySize.HEEL + up * BodySize.SOLE, v(1f, 0.1f, 0f), Foot(dir, up))
    for (side in Side.entries) body.armAngles(side, limbDir(Basis.UPRIGHT, side, lerp(10f, 70f, p), 6f), elbow = lerp(12f, 20f, p), fold = V3.Y)
}
