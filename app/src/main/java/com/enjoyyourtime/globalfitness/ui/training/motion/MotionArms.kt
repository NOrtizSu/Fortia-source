package com.enjoyyourtime.globalfitness.ui.training.motion

import kotlin.math.cos
import kotlin.math.sin

// Arm patterns: curls, triceps extensions and wrist curls.

/**
 * A standing curl: upper arms by the sides, elbows flexing from nearly straight to fully bent
 * (drifting slightly forward at the top). [hammer] holds the dumbbells with a neutral grip; the EZ
 * bar is drawn with its camber. [overhand] (the reverse curl) holds the bar palms down: it sits on
 * the back of the fists instead of in the palms, and the elbows bend a little less at the top.
 */
internal fun standingCurl(grip: Grip, hammer: Boolean = false, overhand: Boolean = false) = Motion.rep(Tempo.liftFirst(), Camera(34f)) { p ->
    body.torso(v(0f, BodySize.STAND), nod = 4f)
    body.standOn(0f, width = 0.26f)
    val elbow = lerp(12f, if (overhand) 128f else 138f, p)
    for (side in Side.entries) {
        body.armAngles(side, limbDir(body.chest, side, lerp(2f, 12f, p), 7f), elbow, fold = body.chest.f)
    }
    val near = body.handOf(Side.NEAR)
    val far = body.handOf(Side.FAR)
    when (grip) {
        Grip.EZ_BAR -> ezBar((near + far) * 0.5f, camber = foreArms(body), plateRadius = 0.15f)
        Grip.BARBELL -> barbell((near + far) * 0.5f + palmSide(body) * (if (overhand) -PALM else PALM), length = 1.5f, plateRadius = 0.15f, plates = 1)
        Grip.CABLE -> {
            val handle = (near + far) * 0.5f
            handleBar(handle, 0.5f)
            cable(v(0.42f, 0.12f), handle)
            add(Block(v(0.5f, 1.0f), Basis.UPRIGHT, v(0.1f, 1.0f, 0.18f), Ink.FRAME, fit = false, bias = -0.6f))
        }
        else -> for (side in Side.entries) dumbbell(body.handOf(side), axis = if (hammer) curlHandle(body.armOf(side)) else V3.Z)
    }
}

/** The axis of a dumbbell held in a neutral grip: across the fist, in the plane the forearm bends in. */
private fun curlHandle(arm: ArmPose): V3 = orthogonal(arm.apex, (arm.hand - arm.elbow).unit())

/** How far a bar or handle sits from the centre of the fist, towards the palm (it lies in the fingers). */
private const val PALM = 0.026f

/** The palm side of a fist held with the palm turned the way the elbow bends (an underhand curl grip). */
private fun palmOf(arm: ArmPose): V3 = orthogonal(-arm.apex, (arm.hand - arm.elbow).unit())

/** [palmOf] averaged over both arms: where a two-handed bar sits relative to the fists' centres. */
private fun palmSide(rig: Rig): V3 = (palmOf(rig.armOf(Side.NEAR)) + palmOf(rig.armOf(Side.FAR))).unit()

/** From the hands towards the elbows, averaged over both arms: the plane an EZ bar's camber is drawn in. */
private fun foreArms(rig: Rig): V3 =
    orthogonal((rig.armOf(Side.NEAR).elbow - rig.handOf(Side.NEAR)) + (rig.armOf(Side.FAR).elbow - rig.handOf(Side.FAR)), V3.Z)

/**
 * Zottman curl: curled up palms up, the dumbbells turned over at the top (the forearms rotate, so
 * the handles swing through a neutral grip), lowered palms down, and turned back at the bottom.
 * The dumbbell sits on the palm side of each fist, in front of it on the way up and behind it on
 * the way down.
 */
internal fun zottmanCurl(): Motion {
    val loop = 3.0f
    return Motion.cycle(loop, camera = Camera(34f)) { phase ->
        val t = phase * loop
        val p = ramp(t, 0.45f to 0f, 1.35f to 1f, 1.8f to 1f, 2.9f to 0f)
        // 0 palms up, 180 palms down: turned over during the pause at the top, back during the one at the bottom.
        val turn = if (t < 1.0f) ramp(t, 0.08f to 180f, 0.42f to 360f) else ramp(t, 1.38f to 0f, 1.77f to 180f)
        body.torso(v(0f, BodySize.STAND), nod = 4f)
        body.standOn(0f, width = 0.26f)
        val elbow = lerp(12f, 134f, p)
        for (side in Side.entries) {
            body.armAngles(side, limbDir(body.chest, side, lerp(2f, 12f, p), 7f), elbow, fold = body.chest.f)
            val arm = body.armOf(side)
            val fore = (arm.hand - arm.elbow).unit()
            val front = palmOf(arm)
            val across = orthogonal(V3.Z, fore)
            val a = rad(turn) * side.sign
            val axis = across * cos(a) + front * sin(a)
            val palm = front * cos(a) - across * sin(a)
            dumbbell(arm.hand + palm * PALM, axis = axis)
        }
    }
}

/**
 * A preacher curl: seated with the upper arms resting on the sloped pad in front, elbows flexing
 * from almost straight to fully bent. MACHINE draws the machine's handle instead of an EZ bar.
 */
internal fun preacherCurl(grip: Grip) = Motion.rep(Tempo.liftFirst(), Camera(30f)) { p ->
    val seatTop = 0.55f
    seated(seatTop = seatTop, recline = -14f, footX = 0.38f, width = 0.32f, drawSeat = false, nod = 8f)
    machineSeat(-0.02f, seatTop)
    val elbow = lerp(16f, 132f, p)
    for (side in Side.entries) body.armAngles(side, limbDir(Basis.UPRIGHT, side, 44f, -2f), elbow, fold = V3.Y)
    // The pad under the upper arms, sloping down and away from the chest.
    val armDir = limbDir(Basis.UPRIGHT, Side.NEAR, 44f)
    val top = body.shoulders() + armDir * 0.06f - dirXY(44f) * 0.08f
    pad(top, top + armDir * 0.3f, width = 0.42f, thick = 0.06f, up = dirXY(44f), bias = -0.08f)
    add(Rod(v(top.x + 0.12f, 0.03f), top + armDir * 0.18f - dirXY(44f) * 0.05f, 0.03f, Ink.FRAME, bias = -0.3f))
    val hands = (body.handOf(Side.NEAR) + body.handOf(Side.FAR)) * 0.5f
    if (grip == Grip.MACHINE) {
        handleBar(hands, 0.42f)
        add(Rod(hands + V3.Z * 0.21f, top + V3.Z * 0.22f + armDir * 0.28f, 0.025f, Ink.FRAME, bias = -0.25f))
    } else {
        ezBar(hands, camber = foreArms(body), plateRadius = 0.14f)
    }
}

/** Incline dumbbell curl: lying back on an incline bench, arms hanging straight down behind the trunk, curling up. */
internal fun inclineCurl() = Motion.rep(Tempo.liftFirst(), Camera(-26f)) { p ->
    val incline = 55f
    val basis = Basis.UPRIGHT.pitch(incline - 90f)
    val junction = v(0.05f, Kit.BENCH_TOP)
    body.torso(junction + basis.f * 0.115f - basis.u * 0.03f, basis, nod = 18f)
    bench(junction, incline)
    body.standOn(0.55f, width = 0.36f, out = 8f)
    val elbow = lerp(8f, 132f, p)
    for (side in Side.entries) {
        body.armAngles(side, limbDir(Basis.UPRIGHT, side, -4f, 8f), elbow, fold = V3.X)
        dumbbell(body.handOf(side))
    }
}

/**
 * Concentration curl: seated, leaning forward with the near elbow braced on the inside of the
 * thigh, curling one dumbbell towards the shoulder; the other hand rests on the far knee.
 */
internal fun concentrationCurl() = Motion.rep(Tempo.liftFirst(), Camera(40f)) { p ->
    val seatTop = Kit.BENCH_TOP
    body.torso(v(-0.1f, seatTop + SEAT_HIP), Basis.UPRIGHT.pitch(32f), nod = 10f)
    for (side in Side.entries) body.stand(side, 0.42f, z = side.sign * 0.3f, out = 18f, pole = v(1f, 0.3f, side.sign * 0.6f))
    flatBench(-0.8f, 0.1f, seatTop)
    val knee = body.legOf(Side.NEAR).knee
    val brace = lerp(body.hip(Side.NEAR), knee, 0.72f) + V3.Z * (-0.07f) + V3.Y * 0.06f
    val upperDir = (brace - body.shoulder(Side.NEAR)).unit()
    // The forearm folds forward and in, so the dumbbell rises in front of the chest (never back into the trunk).
    body.armAngles(Side.NEAR, upperDir, lerp(8f, 135f, p), fold = v(1f, 0f, -0.6f))
    body.arm(Side.FAR, body.legOf(Side.FAR).knee + V3.Y * 0.07f, v(-0.2f, -0.3f, -1f))
    dumbbell(body.handOf(Side.NEAR))
}

/** Lying triceps extension: upper arms angled slightly back over the head, the EZ bar lowered towards the forehead. */
internal fun skullCrusher() = Motion.rep(Tempo.lowerFirst(), Camera(-24f)) { p ->
    val basis = Basis.SUPINE
    body.torso(v(-0.05f, Kit.BENCH_TOP + 0.115f), basis)
    flatBench(-0.62f, 0.55f)
    body.standOn(0.5f, width = 0.5f, out = 10f, pole = v(0.35f, 1f, 0.35f))
    for (side in Side.entries) body.armAngles(side, v(-0.2f, 0.98f, side.sign * 0.01f), lerp(6f, 112f, p), fold = -V3.X)
    barbell((body.handOf(Side.NEAR) + body.handOf(Side.FAR)) * 0.5f, length = 1.25f, plateRadius = 0.14f, plates = 1)
}

/**
 * Overhead triceps extension: upper arms up by the ears, the weight lowered behind the head and
 * pressed back up — seated with one dumbbell in both hands, or facing away from a pulley with a rope.
 */
internal fun overheadExtension(grip: Grip) = Motion.rep(Tempo.lowerFirst(), Camera(26f)) { p ->
    val cable = grip == Grip.CABLE
    if (cable) {
        body.torso(v(0.05f, BodySize.STAND - 0.04f), Basis.UPRIGHT.pitch(26f), nod = -14f)
        body.stand(Side.NEAR, 0.32f, z = 0.13f)
        body.stand(Side.FAR, -0.15f, z = -0.13f)
    } else {
        seated(seatTop = Kit.BENCH_TOP, footX = 0.42f, width = 0.32f, drawSeat = false)
        flatBench(-0.6f, 0.3f)
    }
    val upper = if (cable) 150f else 168f
    for (side in Side.entries) {
        body.armAngles(side, limbDir(Basis.UPRIGHT, side, upper, -7f), lerp(10f, 128f, p), fold = -V3.X)
    }
    val hands = (body.handOf(Side.NEAR) + body.handOf(Side.FAR)) * 0.5f
    if (cable) {
        val knot = hands - V3.X * 0.14f
        add(Cord(listOf(knot, body.handOf(Side.NEAR)), 0.026f, Ink.CABLE))
        add(Cord(listOf(knot, body.handOf(Side.FAR)), 0.026f, Ink.CABLE))
        // A middle pulley behind, about chest height: the cable rises from it to the rope behind the head.
        cable(v(-0.85f, 1.2f), knot, fit = false)
        add(Block(v(-1.0f, 1.05f), Basis.UPRIGHT, v(0.1f, 1.05f, 0.2f), Ink.FRAME, fit = false, bias = -0.6f))
    } else {
        val fore = (hands - (body.armOf(Side.NEAR).elbow + body.armOf(Side.FAR).elbow) * 0.5f).unit()
        dumbbell(hands + fore * 0.09f, axis = fore, headRadius = 0.075f)
    }
}

/**
 * One-arm dumbbell kickback: far knee and hand on a bench, trunk flat (the one-arm row's stance); the
 * near upper arm stays along the trunk, parallel to the floor, while the forearm swings from hanging
 * to straight back.
 */
internal fun kickback() = Motion.rep(Tempo.liftFirst(), Camera(26f)) { p ->
    body.torso(v(-0.12f, 0.9f), Basis.UPRIGHT.pitch(80f), nod = -30f)
    val benchZ = -0.16f
    body.leg(Side.FAR, v(-0.7f, 0.53f, -0.14f), v(0f, -1f, 0f), Foot(dirXY(205f), dirXY(295f)))
    body.stand(Side.NEAR, -0.06f, z = 0.24f, out = 4f)
    body.arm(Side.FAR, v(0.45f, 0.5f, -0.2f), v(-1f, 0f, -0.3f))
    body.armAngles(Side.NEAR, v(-1f, -0.06f, 0.1f), lerp(92f, 6f, p), fold = -V3.Y)
    val arm = body.armOf(Side.NEAR)
    dumbbell(arm.hand, axis = orthogonal(V3.Y, (arm.hand - arm.elbow).unit()).let { orthogonal(it, V3.Z) })
    add(Block(v(0.05f, Kit.BENCH_TOP - 0.04f, benchZ), Basis.UPRIGHT, v(0.62f, 0.04f, 0.15f), Ink.PAD, bias = -0.4f))
    for (x in listOf(-0.42f, 0.52f)) add(Rod(v(x, 0.03f, benchZ), v(x, Kit.BENCH_TOP - 0.08f, benchZ), 0.028f, Ink.FRAME, bias = -0.45f))
}

/** Seated triceps machine: upper arms on the sloped pad, forearms pushing the handles from bent to straight. */
internal fun machineTricepsExtension() = Motion.rep(Tempo.liftFirst(), Camera(30f)) { p ->
    val seatTop = 0.55f
    seated(seatTop = seatTop, recline = -6f, footX = 0.38f, width = 0.32f, drawSeat = false)
    machineSeat(-0.02f, seatTop)
    for (side in Side.entries) body.armAngles(side, limbDir(Basis.UPRIGHT, side, 62f, 2f), lerp(118f, 10f, p), fold = V3.Y)
    val armDir = limbDir(Basis.UPRIGHT, Side.NEAR, 62f)
    val top = body.shoulders() + armDir * 0.05f - dirXY(62f) * 0.08f
    pad(top, top + armDir * 0.28f, width = 0.42f, thick = 0.06f, up = dirXY(62f), bias = -0.08f)
    add(Rod(v(top.x + 0.1f, 0.03f), top + armDir * 0.15f - dirXY(62f) * 0.05f, 0.03f, Ink.FRAME, bias = -0.3f))
    for (side in Side.entries) {
        val hand = body.handOf(side)
        machineHandle(hand, pivot = body.armOf(side).elbow + V3.Z * (side.sign * 0.12f), grip = V3.Z)
    }
}

/**
 * Barbell wrist curl: seated, forearms resting along the thighs with the wrists just past the knees;
 * only the hands move, curling the bar up and lowering it. [reverse] holds it palms down: the bar
 * hangs under the fists and the knuckles rise through a shorter range.
 */
internal fun wristCurl(reverse: Boolean) = Motion.rep(Tempo.short(), Camera(48f)) { p ->
    val hands = forearmsOnThighs(if (reverse) lerp(-25f, 50f, p) else lerp(-55f, 62f, p), reverse)
    barbell(hands, length = 1.3f, plateRadius = 0.1f, plates = 1)
}

/**
 * The seated wrist-curl position shared by the barbell and dumbbell versions: on the end of a bench,
 * each forearm lying along the top of its thigh (the elbow on the thigh, the wrist just past the
 * knee), the trunk leaning forward just enough for the upper arms to reach; the hands bend [bend]
 * degrees up (negative: down). Returns the centre of the load held in the fingers, between the hands:
 * on top of the fists palms up, under them palms down ([palmsDown]).
 */
internal fun FrameBuilder.forearmsOnThighs(bend: Float, palmsDown: Boolean = false): V3 {
    val seatTop = Kit.BENCH_TOP
    val pelvis = v(-0.15f, seatTop + SEAT_HIP)
    body.torso(pelvis, Basis.UPRIGHT.pitch(38f), nod = 18f)
    body.standOn(0.33f, width = 0.32f, out = 6f)
    flatBench(-0.6f, 0.05f, seatTop)
    // Where each forearm rests: on top of the thigh, the wrist a little past the knee cap.
    val elbows = Side.entries.associateWith { side ->
        val leg = body.legOf(side)
        val along = (leg.knee - leg.hip).unit()
        val top = orthogonal(V3.Y, along)
        val wrist = leg.knee + along * 0.05f + top * (BodySize.THIGH_RADIUS + BodySize.WRIST_RADIUS - 0.01f)
        wrist to wrist - along * BodySize.WRIST
    }
    // The lean at which the upper arm reaches the elbow on the thigh exactly.
    val elbow = elbows.getValue(Side.NEAR).second
    val lean = solve(10f, 70f) { a ->
        body.torso(pelvis, Basis.UPRIGHT.pitch(a), nod = 18f)
        body.shoulder(Side.NEAR).distanceTo(elbow) - BodySize.UPPER_ARM
    }
    body.torso(pelvis, Basis.UPRIGHT.pitch(lean), nod = 18f)
    for (side in Side.entries) {
        val (wrist, e) = elbows.getValue(side)
        val along = (wrist - e).unit()
        val s = body.shoulder(side)
        body.armWrist(side, wrist, e - s, rotate(along, V3.Z, rad(bend)))
    }
    val near = body.armOf(Side.NEAR)
    val far = body.armOf(Side.FAR)
    // The palm faces up (or down) square to the bent hand.
    val palm = (orthogonal(V3.Y, (near.hand - near.wrist).unit()) + orthogonal(V3.Y, (far.hand - far.wrist).unit())).unit()
    return (near.hand + far.hand) * 0.5f + palm * (if (palmsDown) -0.03f else 0.03f)
}

/**
 * A cable triceps pushdown facing a high pulley: elbows pinned by the ribs, forearms from above
 * horizontal down to straight arms. [rope] spreads the hands apart at the bottom.
 */
internal fun pushdown(rope: Boolean) = Motion.rep(Tempo.liftFirst(), Camera(24f)) { p ->
    val lean = 12f
    body.torso(v(-0.05f, BodySize.STAND - 0.01f), Basis.UPRIGHT.pitch(lean), nod = 4f)
    body.standOn(0f, width = 0.26f, out = 6f)
    val elbow = lerp(100f, 4f, p)
    val out = if (rope) lerp(-4f, 6f, p) else -4f
    for (side in Side.entries) body.armAngles(side, limbDir(Basis.UPRIGHT, side, 2f, out), elbow, fold = V3.X)
    val near = body.handOf(Side.NEAR)
    val far = body.handOf(Side.FAR)
    val pulley = v(0.62f, 2.05f)
    if (rope) {
        val knot = (near + far) * 0.5f + V3.Y * 0.16f
        add(Cord(listOf(knot, near), 0.026f, Ink.CABLE, bias = 0.02f))
        add(Cord(listOf(knot, far), 0.026f, Ink.CABLE, bias = -0.02f))
        cable(pulley, knot, fit = false)
    } else {
        val handle = (near + far) * 0.5f
        handleBar(handle, 0.5f)
        cable(pulley, handle, fit = false)
    }
    add(Block(v(0.72f, 1.1f), Basis.UPRIGHT, v(0.1f, 1.1f, 0.2f), Ink.FRAME, fit = false, bias = -0.6f))
}

/** The centre of the [side] fist as placed so far. */
internal fun Rig.handOf(side: Side): V3 = armOf(side).hand
