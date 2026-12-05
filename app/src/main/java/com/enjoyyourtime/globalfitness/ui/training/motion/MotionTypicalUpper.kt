package com.enjoyyourtime.globalfitness.ui.training.motion

import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.sin

// Everyday chest, back, shoulder and arm patterns added after 1.13: grip and width variants of the
// presses, rows, pulldowns and pull-ups, the iso-lateral plate-loaded row and pulldown, front raises
// with a bar, a plate and a cable, rotator-cuff rotations, the high cable curl and triceps variants.
// They reuse the shared helpers and leave the other patterns untouched.

/** A single cable handle (a D-handle) held at [hand], its bar along [axis]. */
private fun FrameBuilder.singleHandle(hand: V3, axis: V3) {
    val a = axis.unit() * 0.06f
    add(Rod(hand - a, hand + a, 0.018f, Ink.METAL, bias = -0.02f))
}

/** How far a bar sits from the centre of the fist, towards the palm (it lies in the fingers). */
private const val PALM_OFFSET = 0.03f

/** The palm side of a fist held palm up, turned the way the elbow bends (an underhand grip). */
private fun underhandPalm(arm: ArmPose): V3 = orthogonal(-arm.apex, (arm.hand - arm.elbow).unit())

/** [underhandPalm] averaged over both arms: where a two-handed bar sits relative to the fists' centres. */
private fun underhandSide(rig: Rig): V3 = (underhandPalm(rig.armOf(Side.NEAR)) + underhandPalm(rig.armOf(Side.FAR))).unit()

/** From the hands towards the elbows, averaged over both arms: the plane an EZ bar's camber is drawn in. */
private fun forearmPlane(rig: Rig): V3 =
    orthogonal((rig.armOf(Side.NEAR).elbow - rig.handOf(Side.NEAR)) + (rig.armOf(Side.FAR).elbow - rig.handOf(Side.FAR)), V3.Z)

/**
 * A handle on a lever turning about [pivot] in the x-y plane, moving from [from] at 0 to [to] at 1 on
 * the arc between them (depth blended), so the lever keeps its length.
 */
private fun onArc(pivot: V3, from: V3, to: V3, p: Float): V3 {
    val a = (from - pivot).withZ(0f)
    val b = (to - pivot).withZ(0f)
    val r = lerp(a.length, b.length, p)
    return (pivot + dirXY(lerp(angleXY(a), angleXY(b), p)) * r).withZ(lerp(from.z, to.z, p))
}

/** How far each lever of an iso-lateral machine has moved at [phase]: the near arm first, then the far one. */
private fun alternating(side: Side, phase: Float): Float {
    val t = phase * ISO_LOOP - if (side == Side.NEAR) 0f else ISO_LOOP / 2
    return if (t in 0f..ISO_LOOP / 2) ramp(t, 0.2f to 0f, 1.0f to 1f, 1.2f to 1f, 2.1f to 0f) else 0f
}

private const val ISO_LOOP = 4.4f

// ---- Chest ------------------------------------------------------------------------------------------

/**
 * Decline chest press machine: seated against the back pad, the handles pressed from beside the lower
 * chest forwards and down to arm's length.
 */
internal fun machineDeclineChestPress() = Motion.rep(Tempo.liftFirst(), Camera(28f)) { p ->
    val seatTop = 0.48f
    seated(seatTop = seatTop, recline = 12f, footX = 0.42f, width = 0.3f, drawSeat = false)
    machineSeat(0f, seatTop)
    backRest(v(-0.14f, seatTop), 12f, length = 0.72f)
    val shoulders = body.shoulders()
    val reach = dirXY(-26f) * 0.55f
    for (side in Side.entries) {
        val start = body.onChest(0.16f, -0.22f, side.sign * 0.29f)
        val end = (shoulders + reach).withZ(side.sign * 0.19f)
        val hand = lerp(start, end, p)
        body.arm(side, hand, v(-0.4f, -1f, side.sign * 0.9f))
        machineHandle(hand, pivot = v(-0.05f, 0.55f, side.sign * 0.4f))
    }
    weightColumn(-0.62f, lift = p * 0.18f)
}

/**
 * Wide push-up, seen from the front quarter and a little above: the hands planted well outside the
 * shoulders, the elbows bending out to the sides while the straight body lowers to just above the floor.
 */
internal fun widePushUp() = Motion.rep(Tempo.lowerFirst(), Camera(40f, 18f)) { p ->
    val ankle = v(-0.85f, 0.185f)
    val line = BodySize.THIGH + BodySize.SHIN - 0.01f + BodySize.LOWER_SPINE + BodySize.UPPER_SPINE - BodySize.SHOULDER_DROP
    val half = 0.42f
    val top = asin((BodySize.FIST_RADIUS + armReach(half - BodySize.SHOULDER_HALF) - ankle.y) / line)
    val bottom = asin((0.28f - ankle.y) / line)
    val angle = deg(lerp(top, bottom, p))
    val hands = ankle.x + line * cos(top)
    // The head stays in line with the trunk as it lowers, the chin clear of the floor at the bottom.
    plankBody(ankle, angle, nod = lerp(8f, -18f, p))
    for (side in Side.entries) body.arm(side, v(hands, BodySize.FIST_RADIUS, side.sign * half), v(-0.4f, 0.4f, side.sign * 1f))
}

// ---- Back -------------------------------------------------------------------------------------------

/**
 * Behind-the-neck lat pulldown, seen from behind and to the side so the bar shows behind the head:
 * seated upright under the pulley with a wide grip, the bar comes from arm's length overhead straight
 * down behind the head to about ear height, the elbows driving down and out; the head stays in line,
 * tucked only a little. The stack stands in front, out of the way of the view; the camera stays
 * nearly level so the stack on the column's face shows in every frame, not only once lifted.
 */
internal fun behindNeckLatPulldown() = Motion.rep(Tempo.liftFirst(), Camera(-40f, 2f)) { p ->
    val seatTop = 0.44f
    seated(seatTop = seatTop, recline = 2f, footX = 0.42f, width = 0.3f, nod = lerp(0f, 8f, p))
    roller(v(0.3f, seatTop + SEAT_HIP + 0.135f), length = 0.42f)
    val shoulders = body.shoulders()
    val neck = body.neck
    val handZ = 0.46f
    val behind = neck.x - 0.15f
    val top = v(behind, shoulders.y + armReach(handZ - BodySize.SHOULDER_HALF, behind - shoulders.x))
    val bottom = v(behind, neck.y + 0.11f)
    val bar = lerp(top, bottom, p)
    for (side in Side.entries) body.arm(side, bar.withZ(side.sign * handZ), v(-0.1f, -1f, side.sign * 1.2f))
    val attach = bar + V3.Y * 0.02f
    handleBar(attach, 1.25f)
    val pulley = v(behind, 2.3f)
    cableStack(0.8f, pulley, attach, lift = p * 0.22f)
    add(Rod(v(0.8f, 2.3f), pulley, 0.035f, Ink.FRAME, fit = false, bias = -0.5f))
}

/**
 * Wide-grip seated cable row, seen from the front and a little above: a long bar held wide comes from
 * arm's length to the lower chest with the elbows out to the sides, the trunk from a slight forward
 * lean to upright.
 */
internal fun wideGripSeatedCableRow() = Motion.rep(Tempo.liftFirst(), Camera(44f, 10f)) { p ->
    val seatTop = 0.32f
    val footX = 0.8f
    body.torso(v(0f, seatTop + SEAT_HIP), Basis.UPRIGHT.pitch(lerp(8f, -2f, p)), nod = lerp(-10f, 0f, p), protract = lerp(0.03f, -0.03f, p))
    for (side in Side.entries) body.leg(side, v(footX, 0.3f, side.sign * 0.12f), v(0.2f, 1f, 0f), Foot(dirXY(70f), dirXY(160f)))
    pad(v(-0.35f, seatTop - 0.04f), v(0.35f, seatTop - 0.04f), width = 0.3f, bias = -0.15f)
    add(Block(v(footX + 0.12f, 0.3f), Basis.UPRIGHT.pitch(-20f), v(0.03f, 0.2f, 0.22f), Ink.FRAME, bias = -0.2f))
    val shoulders = body.shoulders()
    val half = 0.34f
    val lateral = half - BodySize.SHOULDER_HALF
    // The arms start nearly straight, reaching out to the wide bar.
    val start = v(shoulders.x + armReach(lateral, 0.12f, 0.995f), shoulders.y - 0.12f)
    val end = body.onChest(0.24f, -0.24f)
    val bar = lerp(start, end.withZ(0f), p)
    for (side in Side.entries) body.arm(side, bar.withZ(side.sign * half), v(-1f, 0.15f, side.sign * 1.3f))
    handleBar(bar, 0.95f)
    cable(v(footX + 0.26f, 0.38f), bar, fit = false)
    add(Block(v(footX + 0.39f, 0.9f), Basis.UPRIGHT, v(0.1f, 0.9f, 0.2f), Ink.FRAME, fit = false, bias = -0.6f))
}

/**
 * Bent-over dumbbell row: hinged with a flat back and soft knees, both dumbbells (palms facing each
 * other) row from hanging arms up to the sides of the waist.
 */
internal fun dumbbellBentOverRow() = Motion.rep(Tempo.liftFirst(), Camera(30f, 6f)) { p ->
    val lean = 55f
    body.torso(v(-0.2f, 0.83f), Basis.UPRIGHT.pitch(lean), nod = -lean * 0.45f, protract = lerp(0.03f, -0.03f, p))
    body.standOn(-0.02f, width = 0.28f, out = 10f, pole = v(1f, 0.1f, 0.2f))
    for (side in Side.entries) {
        val s = body.shoulder(side)
        val hang = s + v(0.08f, -armReach(0.04f, 0.08f), side.sign * 0.04f)
        val end = body.onHips(0.13f, 0.2f, side.sign * 0.25f)
        val hand = lerp(hang, end, p)
        body.arm(side, hand, v(-1f, 1f, side.sign * 0.25f))
        dumbbell(hand, axis = V3.X)
    }
}

/**
 * Underhand barbell row (Yates row): hinged less, about 40°, the bar held palms up about shoulder
 * width rows from in front of the thighs to the lower stomach, the elbows close to the body.
 */
internal fun reverseGripBarbellRow() = Motion.rep(Tempo.liftFirst(), Camera(26f)) { p ->
    val lean = 40f
    body.torso(v(-0.17f, 0.85f), Basis.UPRIGHT.pitch(lean), nod = -lean * 0.4f, protract = lerp(0.03f, -0.03f, p))
    body.standOn(-0.02f, width = 0.28f, out = 10f, pole = v(1f, 0.1f, 0.2f))
    val shoulders = body.shoulders()
    val half = 0.2f
    val lateral = half - BodySize.SHOULDER_HALF
    val ahead = firstClearing(0.03f, 0.35f) { a -> body.legsClearance(shoulders + v(a, -armReach(lateral, a), 0f), Kit.BAR_RADIUS + 0.035f, flat = true) }
    val hang = v(shoulders.x + ahead, shoulders.y - armReach(lateral, ahead))
    val belly = body.onChest(0.15f + Kit.BAR_RADIUS, -0.42f)
    val line = lerp(hang, v(belly.x, belly.y), p)
    for (side in Side.entries) body.arm(side, line.withZ(side.sign * half), v(-1f, 0.15f, side.sign * 0.1f))
    val hands = (body.handOf(Side.NEAR) + body.handOf(Side.FAR)) * 0.5f
    barbell(hands + underhandSide(body) * PALM_OFFSET, plateRadius = 0.2f)
}

/**
 * Wide-grip pull-up, seen from the front: hands about one and a half shoulder widths apart, from a
 * dead hang until the chin clears the bar, the elbows driving down and out.
 */
internal fun wideGripPullUp() = Motion.rep(Tempo.liftFirst(), Camera(60f, 4f)) { p ->
    val barY = 2.3f
    val barX = 0.02f
    val half = 0.5f
    val lateral = half - BodySize.SHOULDER_HALF
    val shoulder = v(barX + lerp(-0.03f, -0.1f, p), barY - lerp(armReach(lateral, 0.03f, 0.985f), PULL_UP_TOP, p))
    hangFrom(shoulder, lean = lerp(2f, -8f, p), nod = lerp(0f, -10f, p))
    for (side in Side.entries) body.arm(side, v(barX, barY, side.sign * half), v(-0.1f, -1f, side.sign * 1.3f))
    for (side in Side.entries) body.legAngles(side, limbDir(body.hips, side, 10f, 2f), lerp(25f, 45f, p), fold = -body.hips.f)
    pullUpBar(barX, barY)
}

/**
 * Iso-lateral row (plate-loaded): seated with the chest on the pad, each arm rows its own lever from
 * arm's length to the ribs, one after the other. Each lever hangs from a pivot high in front, the
 * handle on its end and the plates on a horn just below the handle.
 */
internal fun isoLateralRow() = Motion.cycle(ISO_LOOP, camera = Camera(30f)) { phase ->
    val seatTop = 0.5f
    seated(seatTop = seatTop, recline = -8f, footX = 0.45f, width = 0.32f, drawSeat = false)
    machineSeat(0f, seatTop)
    add(Block(body.onChest(0.2f, -0.22f), body.chest, v(0.04f, 0.2f, 0.15f), Ink.PAD, bias = -0.05f))
    val shoulders = body.shoulders()
    val start = v(shoulders.x + armReach(0.04f, 0.1f) * 0.98f, shoulders.y - 0.1f)
    val end = body.onChest(0.04f, -0.2f)
    val pivot = v((start.x + end.x) / 2 + 0.05f, 1.95f)
    for (side in Side.entries) {
        val hand = onArc(pivot, start.withZ(side.sign * 0.21f), end.withZ(side.sign * 0.26f), alternating(side, phase))
        body.arm(side, hand, v(-1f, 0f, side.sign * 0.5f))
        val g = V3.Y * 0.08f
        add(Rod(hand - g, hand + g, 0.02f, Ink.METAL, bias = -0.02f))
        val axle = pivot.withZ(side.sign * 0.33f)
        add(Rod(axle, hand + g + V3.Z * (side.sign * 0.03f), 0.03f, Ink.FRAME, bias = -0.25f))
        val down = (hand - axle).withZ(0f).unit()
        add(Disc(hand + down * 0.16f + V3.Z * (side.sign * 0.12f), V3.Z, 0.17f, 0.05f, Ink.PLATE, hub = 0.035f, bias = -0.3f))
    }
    add(Rod(pivot.withY(0f), pivot, 0.04f, Ink.FRAME, fit = false, bias = -0.5f))
}

/**
 * Iso-lateral front pulldown (plate-loaded): seated with the thighs under the pad, each arm pulls its
 * own lever from overhead in front down to the side of the upper chest, one after the other. The
 * levers turn about pivots behind the head, the plates on horns behind the pivots.
 */
internal fun isoLateralLatPulldown() = Motion.cycle(ISO_LOOP, camera = Camera(30f, 4f)) { phase ->
    val seatTop = 0.44f
    seated(seatTop = seatTop, recline = 4f, footX = 0.42f, width = 0.3f, nod = -6f)
    roller(v(0.3f, seatTop + SEAT_HIP + 0.135f), length = 0.42f)
    for (side in Side.entries) {
        val s = body.shoulder(side)
        val top = s + v(0.2f, armReach(0.1f, 0.2f), side.sign * 0.1f)
        val bottom = body.onChest(0.13f, -0.1f, side.sign * 0.27f)
        val pivot = v(s.x - 0.55f, s.y + 0.22f, side.sign * 0.42f)
        val hand = onArc(pivot, top, bottom, alternating(side, phase))
        body.arm(side, hand, v(-0.2f, -1f, side.sign * 0.9f))
        machineHandle(hand, pivot = pivot)
        val back = (pivot - hand).withZ(0f).unit()
        add(Disc(pivot + back * 0.14f + V3.Z * (side.sign * 0.1f), V3.Z, 0.17f, 0.05f, Ink.PLATE, hub = 0.035f, bias = -0.3f))
        add(Rod(pivot.withY(0.02f), pivot, 0.035f, Ink.FRAME, fit = false, bias = -0.5f))
    }
}

// ---- Shoulders --------------------------------------------------------------------------------------

/**
 * Seated behind-the-neck press: on an upright bench with a low back pad, the bar pressed from behind
 * the head at about ear height to straight arms over the crown; the head stays in line.
 */
internal fun behindNeckPress() = Motion.rep(Tempo.liftFirst(), Camera(26f, 4f)) { p ->
    val seatTop = 0.47f
    seated(seatTop = seatTop, recline = 0f, footX = 0.42f, width = 0.36f, nod = 4f)
    backRest(v(-0.13f, seatTop), 0f, length = 0.42f)
    val shoulders = body.shoulders()
    val neck = body.neck
    val half = 0.33f
    val bottom = v(neck.x - 0.145f, neck.y + 0.12f)
    val top = v(shoulders.x - 0.05f, shoulders.y + armReach(half - BodySize.SHOULDER_HALF, -0.05f))
    val bar = lerp(bottom, top, p)
    barbell(bar)
    for (side in Side.entries) body.arm(side, bar.withZ(side.sign * half), v(0.15f, -1f, side.sign * 1.2f))
}

/** Barbell front raise: an overhand bar raised on straight arms from the thighs to shoulder height. */
internal fun barbellFrontRaise() = Motion.rep(Tempo.liftFirst(), Camera(30f)) { p ->
    body.torso(v(0f, BodySize.STAND))
    body.standOn(0f, width = 0.28f)
    for (side in Side.entries) body.armAngles(side, limbDir(body.chest, side, lerp(13f, 88f, p), 6f), 8f, fold = V3.Y)
    barbell((body.handOf(Side.NEAR) + body.handOf(Side.FAR)) * 0.5f, length = 1.5f, plateRadius = 0.14f, plates = 1)
}

/**
 * Plate front raise: a weight plate held with both hands at 3 and 9 o'clock, raised on nearly straight
 * arms from in front of the thighs to about eye height.
 */
internal fun plateFrontRaise() = Motion.rep(Tempo.liftFirst(), Camera(34f)) { p ->
    body.torso(v(0f, BodySize.STAND))
    body.standOn(0f, width = 0.28f)
    for (side in Side.entries) body.armAngles(side, limbDir(body.chest, side, lerp(15f, 96f, p), 1f), 12f, fold = V3.Y)
    val near = body.handOf(Side.NEAR)
    val far = body.handOf(Side.FAR)
    add(Disc((near + far) * 0.5f, V3.X, (near.z - far.z) / 2, 0.035f, Ink.PLATE, hub = 0.045f))
}

/**
 * Single-arm cable front raise: back to a low pulley, the cable running between the legs; the near
 * arm raises the handle from in front of the hips to shoulder height, the far hand on the hip.
 */
internal fun cableFrontRaise() = Motion.rep(Tempo.liftFirst(), Camera(32f, 4f)) { p ->
    body.torso(v(0.02f, BodySize.STAND - 0.01f), Basis.UPRIGHT.pitch(3f))
    body.standOn(0f, width = 0.36f)
    body.armAngles(Side.NEAR, limbDir(body.chest, Side.NEAR, lerp(12f, 90f, p), -15f), 10f, fold = V3.Y)
    body.arm(Side.FAR, body.onHips(0.02f, 0.12f, -0.2f), v(-0.6f, 0f, -1f))
    val hand = body.handOf(Side.NEAR)
    singleHandle(hand, V3.Z)
    cable(v(-0.7f, 0.12f), hand, fit = false)
    add(Block(v(-0.82f, 1.05f), Basis.UPRIGHT, v(0.1f, 1.05f, 0.2f), Ink.FRAME, fit = false, bias = -0.6f))
}

/** Dumbbell upright row: both dumbbells pulled up close to the body towards the chest, elbows leading up and out. */
internal fun dumbbellUprightRow() = Motion.rep(Tempo.liftFirst(), Camera(40f)) { p ->
    body.torso(v(0f, BodySize.STAND), nod = 4f)
    body.standOn(0f, width = 0.28f)
    for (side in Side.entries) {
        val s = body.shoulder(side)
        val bottom = v(s.x + 0.1f, s.y - armReach(0.01f, 0.1f), side.sign * 0.185f)
        val top = v(s.x + 0.17f, s.y - 0.03f, side.sign * 0.2f)
        val hand = lerp(bottom, top, p)
        body.arm(side, hand, v(-0.2f, 1f, side.sign * 1f))
        dumbbell(hand, axis = V3.Z, headRadius = 0.06f)
    }
}

/**
 * Cable external rotation, seen from the front and a little above: side-on to a pulley at elbow
 * height on the far side, the near elbow pinned at the side and bent 90°, the forearm turns out from
 * across the waist against the cable.
 */
internal fun cableExternalRotation() = Motion.rep(Tempo.liftFirst(), Camera(58f, 14f)) { p ->
    body.torso(v(0f, BodySize.STAND))
    body.standOn(0f, width = 0.3f)
    val a = rad(lerp(-55f, 50f, p))
    body.armAngles(Side.NEAR, v(0.03f, -1f, 0.08f), 90f, fold = v(cos(a), 0f, sin(a)))
    body.hang(Side.FAR)
    val hand = body.handOf(Side.NEAR)
    singleHandle(hand, V3.Y)
    cable(v(0.1f, hand.y, -0.7f), hand, fit = false)
    add(Block(v(0.1f, 1.05f, -0.82f), Basis.UPRIGHT, v(0.12f, 1.05f, 0.08f), Ink.FRAME, fit = false, bias = -0.6f))
}

/** Lying on the far side: chest towards +Z, head towards +X, the near side up. */
private val LYING_ON_SIDE = Basis(V3.Z, V3.X, V3.Y)

/**
 * Side-lying dumbbell external rotation, seen from the side and a little above: lying on the far
 * side, the head on the lower arm, legs stacked; the top elbow rests on the waist bent 90° and the
 * forearm turns from across the belly up towards the ceiling.
 */
internal fun sideLyingExternalRotation() = Motion.rep(Tempo.liftFirst(), Camera(16f, 18f)) { p ->
    body.torso(v(0f, 0.2f), LYING_ON_SIDE, sideways = 14f, tilt = -16f)
    val far = body.shoulder(Side.FAR)
    body.arm(Side.FAR, v(far.x + 0.56f, BodySize.FIST_RADIUS + 0.014f, 0.02f), v(0f, 0.4f, 1f))
    val base = v(-cos(rad(10f)), 0f, sin(rad(10f)))
    body.legAngles(Side.FAR, (base - V3.Y * 0.07f).unit(), 20f, fold = -V3.Z)
    body.legAngles(Side.NEAR, (base - V3.Y * 0.03f).unit(), 20f, fold = -V3.Z)
    val upper = (body.onHips(0.03f, 0.26f, 0.13f) - body.shoulder(Side.NEAR)).unit()
    val a = rad(lerp(-40f, 80f, p))
    body.armAngles(Side.NEAR, upper, 90f, fold = v(0f, sin(a), cos(a)))
    dumbbell(body.handOf(Side.NEAR), axis = V3.X, headRadius = 0.05f)
    box(v(-1.0f, 0f, -0.35f), v(1.0f, 0.012f, 0.35f), Ink.PAD, fit = false, bias = -0.8f)
}

// ---- Arms ---------------------------------------------------------------------------------------------

/**
 * High cable curl (double biceps), seen from the front: standing between two high pulleys, the upper
 * arms out to the sides at shoulder height and still, palms up; the forearms curl the handles in
 * towards the ears.
 */
internal fun highCableCurl() = Motion.rep(Tempo.liftFirst(), Camera(80f, 4f)) { p ->
    body.torso(v(0f, BodySize.STAND))
    body.standOn(0f, width = 0.32f)
    for (side in Side.entries) {
        body.armAngles(side, v(0.12f, 0.02f, side.sign * 1f), lerp(10f, 132f, p), fold = V3.Y)
        val hand = body.handOf(side)
        singleHandle(hand, V3.X)
        cable(v(0.05f, 2.05f, side.sign * 1.2f), hand, fit = false)
        add(Block(v(0.05f, 1.1f, side.sign * 1.3f), Basis.UPRIGHT, v(0.1f, 1.1f, 0.08f), Ink.FRAME, fit = false, bias = -0.6f))
    }
}

/**
 * Reverse-grip triceps pushdown facing a high pulley: the bar held palms up (it sits on the palm side
 * of the fists), elbows pinned by the ribs, forearms from above level down to straight arms.
 */
internal fun reverseGripTricepsPushdown() = Motion.rep(Tempo.liftFirst(), Camera(30f)) { p ->
    body.torso(v(-0.05f, BodySize.STAND - 0.01f), Basis.UPRIGHT.pitch(10f), nod = 4f)
    body.standOn(0f, width = 0.26f, out = 6f)
    for (side in Side.entries) body.armAngles(side, limbDir(Basis.UPRIGHT, side, 2f, -2f), lerp(100f, 4f, p), fold = V3.X)
    val handle = (body.handOf(Side.NEAR) + body.handOf(Side.FAR)) * 0.5f + underhandSide(body) * PALM_OFFSET
    handleBar(handle, 0.5f)
    cable(v(0.62f, 2.05f), handle, fit = false)
    add(Block(v(0.72f, 1.1f), Basis.UPRIGHT, v(0.1f, 1.1f, 0.2f), Ink.FRAME, fit = false, bias = -0.6f))
}

/**
 * Seated EZ-bar overhead triceps extension: on a bench with a low back pad, the upper arms up by the
 * ears, the EZ bar lowered behind the head and pressed back up.
 */
internal fun ezBarOverheadTricepsExtension() = Motion.rep(Tempo.lowerFirst(), Camera(28f)) { p ->
    seated(seatTop = Kit.BENCH_TOP, footX = 0.42f, width = 0.32f, drawSeat = false)
    flatBench(-0.6f, 0.3f)
    backRest(v(-0.13f, Kit.BENCH_TOP), 0f, length = 0.42f)
    for (side in Side.entries) body.armAngles(side, limbDir(Basis.UPRIGHT, side, 168f, -7f), lerp(10f, 128f, p), fold = -V3.X)
    ezBar((body.handOf(Side.NEAR) + body.handOf(Side.FAR)) * 0.5f, camber = forearmPlane(body), plateRadius = 0.14f)
}

/**
 * Cable triceps kickback: hinged forward facing a low pulley, the near upper arm along the trunk; the
 * forearm swings from hanging to straight back, the far hand braced on the far thigh.
 */
internal fun cableTricepsKickback() = Motion.rep(Tempo.liftFirst(), Camera(26f)) { p ->
    val basis = Basis.UPRIGHT.pitch(60f)
    body.torso(v(-0.18f, 0.84f), basis, nod = -28f)
    body.standOn(0f, width = 0.3f, pole = v(1f, 0.1f, 0.15f))
    body.armAngles(Side.NEAR, v(-0.95f, -0.3f, 0.08f), lerp(92f, 6f, p), fold = -V3.Y)
    val farLeg = body.legOf(Side.FAR)
    body.arm(Side.FAR, lerp(farLeg.hip, farLeg.knee, 0.75f) + v(0.06f, 0.07f, 0f), v(-0.3f, -0.4f, -1f))
    val hand = body.handOf(Side.NEAR)
    singleHandle(hand, V3.Z)
    cable(v(0.62f, 0.12f, 0.36f), hand, fit = false)
    add(Block(v(0.74f, 1.0f, 0.36f), Basis.UPRIGHT, v(0.1f, 1.0f, 0.2f), Ink.FRAME, fit = false, bias = -0.6f))
}
