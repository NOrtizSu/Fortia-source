package com.enjoyyourtime.globalfitness.ui.training.motion

import kotlin.math.PI
import kotlin.math.sin
import kotlin.math.sqrt

// Upper-body patterns added after 1.11: curl, triceps and press variants, chest-supported and
// landmine rows, a single-arm pulldown, the Z press, prone Y-T-W raises and scapular pull-ups. They
// reuse the shared helpers and leave the other patterns untouched.

/** The axis of a dumbbell held in a neutral grip: across the fist, in the plane the forearm bends in. */
private fun neutralHandle(arm: ArmPose): V3 = orthogonal(arm.apex, (arm.hand - arm.elbow).unit())

/** A single cable handle (a D-handle) held at [hand], its bar along [axis]. */
private fun FrameBuilder.dHandle(hand: V3, axis: V3) {
    val a = axis.unit() * 0.06f
    add(Rod(hand - a, hand + a, 0.018f, Ink.METAL, bias = -0.02f))
}

/**
 * Lying face down on an incline bench, the trunk leaning [lean] degrees, feet on the floor behind;
 * the pad runs along the trunk from the hips to the upper chest, so the arms hang straight down past
 * its top edge. The head [nod]s and the shoulders [protract] as in [Rig.torso].
 */
private fun FrameBuilder.proneIncline(lean: Float, nod: Float, protract: Float = 0f) {
    val basis = Basis.UPRIGHT.pitch(lean)
    body.torso(v(-0.32f, 0.78f), basis, nod = nod, protract = protract)
    body.standOn(-0.62f, width = 0.32f, out = 8f, lift = 20f, pole = v(1f, 0.1f, 0.2f))
    val padStart = body.onHips(0.17f, -0.2f)
    pad(padStart, padStart + basis.u * 0.56f, width = 0.32f, thick = 0.08f, up = -basis.f, bias = -0.15f)
    add(Rod(v(padStart.x + 0.05f, 0.02f), padStart + basis.u * 0.25f + basis.f * 0.05f, 0.03f, Ink.FRAME, bias = -0.3f))
    add(Rod(v(padStart.x - 0.25f, 0.02f), v(padStart.x + 0.6f, 0.02f), 0.025f, Ink.FRAME, bias = -0.3f))
}

/** Spider curl: chest on an incline bench, the arms hang straight down and curl the dumbbells up in front. */
internal fun spiderCurl() = Motion.rep(Tempo.liftFirst(), Camera(30f)) { p ->
    proneIncline(52f, nod = -22f)
    val elbow = lerp(8f, 134f, p)
    for (side in Side.entries) {
        body.armAngles(side, v(0.03f, -1f, side.sign * 0.06f), elbow, fold = V3.X)
        dumbbell(body.handOf(side))
    }
}

/**
 * One-arm dumbbell preacher curl: seated with the near upper arm on the sloped pad, the dumbbell
 * curled from an almost straight arm; the far arm rests on the pad.
 */
internal fun dumbbellPreacherCurl() = Motion.rep(Tempo.liftFirst(), Camera(32f)) { p ->
    val seatTop = 0.55f
    seated(seatTop = seatTop, recline = -14f, footX = 0.38f, width = 0.32f, drawSeat = false, nod = 8f)
    machineSeat(-0.02f, seatTop)
    val armDir = limbDir(Basis.UPRIGHT, Side.NEAR, 44f, -2f)
    // The curl stops with the forearm short of vertical, the dumbbell in front of the shoulder, clear of the face.
    body.armAngles(Side.NEAR, armDir, lerp(16f, 88f, p), fold = V3.Y)
    dumbbell(body.handOf(Side.NEAR))
    val padDir = limbDir(Basis.UPRIGHT, Side.NEAR, 44f)
    val top = body.shoulders() + padDir * 0.06f - dirXY(44f) * 0.08f
    pad(top, top + padDir * 0.3f, width = 0.42f, thick = 0.06f, up = dirXY(44f), bias = -0.08f)
    add(Rod(v(top.x + 0.12f, 0.03f), top + padDir * 0.18f - dirXY(44f) * 0.05f, 0.03f, Ink.FRAME, bias = -0.3f))
    // The far arm rests on the pad, still.
    body.armAngles(Side.FAR, limbDir(Basis.UPRIGHT, Side.FAR, 44f, -2f), 24f, fold = V3.Y)
}

/**
 * Bayesian cable curl: facing away from a low pulley in a split stance, the near upper arm angled
 * behind the trunk; the cable handle curls from a straight arm up to the front of the shoulder.
 */
internal fun bayesianCableCurl() = Motion.rep(Tempo.liftFirst(), Camera(30f)) { p ->
    body.torso(v(0.02f, BodySize.STAND - 0.05f), Basis.UPRIGHT.pitch(8f), nod = -4f)
    body.stand(Side.NEAR, -0.2f, z = 0.12f, out = 6f)
    body.stand(Side.FAR, 0.22f, z = -0.12f, out = 6f)
    body.armAngles(Side.NEAR, limbDir(Basis.UPRIGHT, Side.NEAR, -26f, 8f), lerp(6f, 142f, p), fold = body.chest.f)
    body.arm(Side.FAR, body.onHips(0.02f, 0.12f, -0.2f), v(-0.6f, 0f, -1f))
    val hand = body.handOf(Side.NEAR)
    dHandle(hand, V3.Z)
    cable(v(-0.78f, 0.2f, hand.z), hand, fit = false)
    add(Block(v(-0.9f, 1.05f, 0.2f), Basis.UPRIGHT, v(0.1f, 1.05f, 0.22f), Ink.FRAME, fit = false, bias = -0.6f))
}

/**
 * Barbell drag curl: the elbows travel back while the bar slides up the front of the body from the
 * thighs to the lower chest, never moving away from it.
 */
internal fun dragCurl() = Motion.rep(Tempo.liftFirst(), Camera(26f)) { p ->
    body.torso(v(0f, BodySize.STAND), nod = 4f)
    body.standOn(0f, width = 0.26f)
    val half = 0.22f
    val shoulders = body.shoulders()
    val low = v(0.12f, shoulders.y - armReach(half - BodySize.SHOULDER_HALF, 0.12f - shoulders.x))
    val high = body.onChest(0.125f + Kit.BAR_RADIUS + 0.02f, -0.27f)
    val bar = lerp(low, high.withZ(0f), p)
    for (side in Side.entries) body.arm(side, bar.withZ(side.sign * half), v(-1f, -0.2f, side.sign * 0.35f))
    barbell(bar, length = 1.5f, plateRadius = 0.15f, plates = 1)
}

/**
 * Cross-body hammer curl, alternating: each dumbbell, held with a neutral grip, curls up and across
 * the body towards the opposite shoulder, the upper arm staying by the side.
 */
internal fun crossBodyHammerCurl() = Motion.rep(
    Track.keys(0f to 0f, 0.35f to 0f, 1.25f to 1f, 1.45f to 1f, 2.45f to 0f, 2.8f to 0f, 3.7f to -1f, 3.9f to -1f, 4.9f to 0f),
    Camera(52f, 6f),
) { s ->
    body.torso(v(0f, BodySize.STAND), nod = 4f)
    body.standOn(0f, width = 0.26f)
    for (side in Side.entries) {
        val p = if (side == Side.NEAR) s.coerceAtLeast(0f) else (-s).coerceAtLeast(0f)
        val fold = body.chest.dir(1f, 0f, -side.sign * 0.85f)
        body.armAngles(side, limbDir(body.chest, side, lerp(2f, 14f, p), lerp(7f, 3f, p)), lerp(10f, 132f, p), fold = fold)
        val arm = body.armOf(side)
        dumbbell(arm.hand, axis = neutralHandle(arm))
    }
}

/** A flat bench and a figure lying on it, feet on the floor; returns the pelvis. */
private fun FrameBuilder.onFlatBench(): V3 {
    val basis = Basis.SUPINE
    val junction = v(0.05f, Kit.BENCH_TOP)
    val pelvis = junction + basis.f * 0.115f - basis.u * 0.03f
    body.torso(pelvis, basis)
    bench(junction, 0f)
    body.standOn(pelvis.x + 0.52f, width = 0.5f, out = 10f, pole = v(0.35f, 1f, 0.35f))
    return pelvis
}

/**
 * Tate press, seen from the feet: lying on a flat bench with straight arms over the shoulders, the
 * elbows bend out to the sides and the dumbbells come down inwards to touch the chest.
 */
internal fun tatePress() = Motion.rep(Tempo.lowerFirst(), Camera(70f, 30f)) { p ->
    onFlatBench()
    for (side in Side.entries) {
        val s = body.shoulder(side)
        val top = s + v(0.02f, armReach(0f, 0.02f), 0f)
        val low = body.onChest(0.17f, -0.16f, side.sign * 0.09f)
        val hand = lerp(top, low, p)
        body.arm(side, hand, v(0f, 0.25f, side.sign * 1f))
        val arm = body.armOf(side)
        // Palms towards the feet: the handle across the forearm and the palm.
        dumbbell(hand, axis = ((arm.hand - arm.elbow).unit() cross V3.X).unit())
    }
}

/**
 * Dumbbell skull crusher: lying on a flat bench, the upper arms angled slightly back over the head,
 * the dumbbells (palms facing each other) lowered beside the head and pressed back up.
 */
internal fun dumbbellSkullCrusher() = Motion.rep(Tempo.lowerFirst(), Camera(-24f)) { p ->
    body.torso(v(-0.05f, Kit.BENCH_TOP + 0.115f), Basis.SUPINE)
    flatBench(-0.62f, 0.55f)
    body.standOn(0.5f, width = 0.5f, out = 10f, pole = v(0.35f, 1f, 0.35f))
    for (side in Side.entries) {
        body.armAngles(side, v(-0.2f, 0.98f, side.sign * 0.06f), lerp(6f, 112f, p), fold = -V3.X)
        val arm = body.armOf(side)
        dumbbell(arm.hand, axis = orthogonal(V3.X, (arm.hand - arm.elbow).unit()))
    }
}

/**
 * Single-arm cable pushdown facing a high pulley: the near elbow pinned by the ribs, the forearm
 * pushes a single handle from above level down to a straight arm; the far hand rests on the hip.
 */
internal fun singleArmCablePushdown() = Motion.rep(Tempo.liftFirst(), Camera(28f)) { p ->
    body.torso(v(-0.05f, BodySize.STAND - 0.01f), Basis.UPRIGHT.pitch(10f), nod = 4f)
    body.standOn(0f, width = 0.28f, out = 6f)
    body.armAngles(Side.NEAR, limbDir(Basis.UPRIGHT, Side.NEAR, 2f, -2f), lerp(100f, 4f, p), fold = V3.X)
    body.arm(Side.FAR, body.onHips(0.02f, 0.12f, -0.2f), v(-0.6f, 0f, -1f))
    val hand = body.handOf(Side.NEAR)
    dHandle(hand, V3.Z)
    cable(v(0.62f, 2.05f, hand.z), hand, fit = false)
    add(Block(v(0.72f, 1.1f, 0.2f), Basis.UPRIGHT, v(0.1f, 1.1f, 0.2f), Ink.FRAME, fit = false, bias = -0.6f))
}

/**
 * Dumbbell squeeze press: lying on a flat bench, two dumbbells pressed together (palms facing each
 * other) travel from the chest to arm's length over it, the elbows close to the body.
 */
internal fun dumbbellSqueezePress() = Motion.rep(Tempo.lowerFirst(), Camera(-40f, 14f)) { p ->
    onFlatBench()
    val shoulders = body.shoulders()
    val half = 0.075f
    val top = v(shoulders.x + 0.05f, shoulders.y + armReach(BodySize.SHOULDER_HALF - half, ahead = 0.05f))
    val low = body.onChest(0.2f, -0.15f)
    val at = lerp(top, v(low.x, low.y), p)
    for (side in Side.entries) {
        val hand = at.withZ(side.sign * half)
        body.arm(side, hand, v(0.6f, -1f, side.sign * 0.5f))
        dumbbell(hand, axis = V3.X)
    }
}

/**
 * Seal row: lying face down on a high flat bench, the barbell rows from hanging arms up to the
 * underside of the bench; the legs lie long on the pad.
 */
internal fun sealRow() = Motion.rep(Tempo.liftFirst(), Camera(24f)) { p ->
    val top = 0.98f
    val pelvis = v(-0.3f, top + 0.12f)
    body.torso(pelvis, Basis.PRONE, nod = -18f, protract = lerp(0.03f, -0.03f, p))
    for (side in Side.entries) body.legAngles(side, v(-1f, -0.03f, side.sign * 0.04f), 4f, fold = V3.Y)
    val shoulders = body.shoulders()
    val half = 0.28f
    val hang = v(shoulders.x + 0.02f, shoulders.y - armReach(half - BodySize.SHOULDER_HALF, 0.02f))
    val pull = v(shoulders.x - 0.12f, top - 0.13f)
    val bar = lerp(hang, pull, p)
    for (side in Side.entries) body.arm(side, bar.withZ(side.sign * half), v(-1f, 0.6f, side.sign * 0.35f))
    barbell(bar, plateRadius = 0.2f)
    val front = shoulders.x - 0.03f
    pad(v(pelvis.x - 0.95f, top - 0.04f), v(front, top - 0.04f), width = 0.3f, bias = -0.15f)
    for (x in listOf(pelvis.x - 0.82f, front - 0.42f)) {
        add(Rod(v(x, 0.03f), v(x, top - 0.08f), 0.03f, Ink.FRAME, bias = -0.2f))
        add(Rod(v(x, 0.03f, -0.16f), v(x, 0.03f, 0.16f), 0.025f, Ink.FRAME, bias = -0.2f))
    }
    add(Rod(v(pelvis.x - 0.82f, top - 0.12f), v(front - 0.42f, top - 0.12f), 0.025f, Ink.FRAME, bias = -0.2f))
}

/**
 * Meadows row: side-on to a landmine bar running across in front, hinged in a split stance with the
 * far forearm on the front thigh; the near hand rows the bar's loaded end (overhand) up beside the
 * hip, the end moving on the bar's arc.
 */
internal fun meadowsRow() = Motion.rep(Tempo.liftFirst(), Camera(34f, 8f)) { p ->
    val lean = 58f
    val basis = Basis.UPRIGHT.pitch(lean)
    body.torso(v(-0.12f, 0.8f), basis, nod = -lean * 0.4f, protract = lerp(0.04f, -0.03f, p))
    body.stand(Side.FAR, 0.18f, z = -0.17f, out = 10f, pole = v(1f, 0.1f, -0.1f))
    body.stand(Side.NEAR, -0.36f, z = 0.2f, out = 10f)
    val farLeg = body.legOf(Side.FAR)
    body.arm(Side.FAR, lerp(farLeg.hip, farLeg.knee, 0.72f) + v(0.03f, 0.1f, -0.02f), v(-0.2f, -1f, -0.6f))
    val pivot = v(1.05f, 0.05f, -1.8f)
    val s = body.shoulder(Side.NEAR)
    val hang = s + v(0.03f, -armReach(0.04f, 0.03f), 0.04f)
    val end = body.onHips(0.12f, 0.16f, 0.3f)
    // The hand rises along the arc of the bar about its pivot: depth follows from the height.
    val radius = hang.distanceTo(pivot)
    val target = lerp(hang, end, p)
    val dx = target.x - pivot.x
    val dy = target.y - pivot.y
    val hand = v(target.x, target.y, pivot.z + sqrt((radius * radius - dx * dx - dy * dy).coerceAtLeast(0.01f)))
    body.arm(Side.NEAR, hand, v(-0.6f, 1f, 0.9f))
    landmine(pivot, hand)
}

/**
 * Single-arm lat pulldown, seated with the thighs under the pads: the near hand pulls a single
 * handle from arm's length overhead down to the side of the chest, the elbow driving to the hip.
 */
internal fun singleArmLatPulldown() = Motion.rep(Tempo.liftFirst(), Camera(44f)) { p ->
    val seatTop = 0.44f
    seated(seatTop = seatTop, recline = lerp(4f, 10f, p), footX = 0.42f, width = 0.3f, nod = -6f)
    roller(v(0.3f, seatTop + SEAT_HIP + 0.135f), length = 0.42f)
    val s = body.shoulder(Side.NEAR)
    val top = v(s.x + 0.05f, s.y + armReach(0.06f, 0.05f), s.z + 0.06f)
    val bottom = body.onChest(0.1f, -0.12f, 0.27f)
    val hand = lerp(top, bottom, p)
    body.arm(Side.NEAR, hand, v(-0.2f, -1f, 0.9f))
    dHandle(hand, V3.X)
    body.arm(Side.FAR, body.legOf(Side.FAR).knee + v(-0.12f, 0.08f, 0f), v(-0.3f, -1f, -0.5f))
    val pulley = v(top.x, 2.3f, top.z)
    cableStack(-0.5f, pulley, hand + V3.Y * 0.02f, lift = p * 0.2f)
    add(Rod(v(-0.5f, 2.3f), pulley, 0.035f, Ink.FRAME, fit = false, bias = -0.5f))
}

/**
 * Z press: sitting on the floor with the legs straight out in front, the bar pressed from the front
 * of the shoulders to locked out overhead, the head moving back out of its way.
 */
internal fun zPress() = Motion.rep(Tempo.liftFirst(), Camera(44f, 6f)) { p ->
    val dodge = sin(PI.toFloat() * p)
    body.torso(v(0f, 0.11f), Basis.UPRIGHT.pitch(-2f), nod = -16f * dodge)
    for (side in Side.entries) {
        // The knees soft, bending up.
        val dir = v(1f, -0.05f, side.sign * 0.14f).unit()
        body.legAngles(side, dir, 3f, fold = V3.Y, foot = Foot(dirXY(80f), dirXY(170f)))
    }
    val shoulders = body.shoulders()
    val half = 0.27f
    val bottom = v(shoulders.x + 0.17f, shoulders.y + 0.03f)
    val top = v(shoulders.x - 0.02f, shoulders.y + armReach(half - BodySize.SHOULDER_HALF, -0.02f))
    val bar = lerp(bottom, top, p) + V3.X * (0.06f * dodge)
    barbell(bar)
    for (side in Side.entries) body.arm(side, bar.withZ(side.sign * half), v(0.6f, -1f, side.sign * lerp(0.4f, 1f, p)))
    box(v(-0.6f, 0f, -0.4f), v(1.1f, 0.012f, 0.4f), Ink.PAD, fit = false, bias = -0.8f)
}

/**
 * Prone Y-T-W raises, seen from behind and above: chest on an incline bench, the light dumbbells
 * rise from hanging arms into a Y (overhead in line with the trunk), then a T (out to the sides),
 * then a W (elbows bent, pulled back and down), lowering to hanging between letters.
 */
internal fun proneYtwRaise() = Motion.cycle(5.4f, camera = Camera(-56f, 26f)) { phase ->
    val t = phase * 3
    val i = t.toInt().coerceAtMost(2)
    val raise = ramp(t - i, 0.08f to 0f, 0.42f to 1f, 0.62f to 1f, 0.94f to 0f)
    proneIncline(52f, nod = -24f, protract = lerp(0.02f, -0.035f, raise))
    val basis = body.chest
    for (side in Side.entries) {
        val hang = v(0.03f, -1f, side.sign * 0.06f).unit()
        val (dir, elbow) = when (i) {
            0 -> Pair(limbDir(basis, side, 165f, 32f), 4f)
            1 -> Pair(limbDir(basis, side, 92f, 88f), 4f)
            else -> Pair(limbDir(basis, side, -15f, 55f), 95f)
        }
        body.armAngles(side, lerp(hang, dir, raise).unit(), lerp(6f, elbow, raise), fold = basis.u + basis.l * (side.sign * 0.2f))
        val arm = body.armOf(side)
        dumbbell(arm.hand, axis = orthogonal(v(0.7f, 1f, 0f), (arm.hand - arm.elbow).unit()), headRadius = 0.05f)
    }
}

/**
 * Scapular pull-up, seen from behind: hanging from the bar on straight arms, the shoulder blades
 * pull down and back so the body rises a few centimetres, chest slightly up; then back to a full hang.
 */
internal fun scapularPullUp() = Motion.rep(Track.rep(go = 0.7f, hold = 0.5f, back = 1.0f, rest = 0.5f), Camera(-50f, 6f)) { p ->
    val barY = 2.3f
    val half = 0.36f
    val shoulder = v(0f, barY - armReach(half - BodySize.SHOULDER_HALF, 0f, 0.985f))
    hangFrom(shoulder, lean = lerp(1f, -8f, p), nod = lerp(0f, -6f, p), shrug = lerp(0.07f, -0.03f, p))
    for (side in Side.entries) body.arm(side, v(0f, barY, side.sign * half), v(-0.1f, -1f, side.sign * 1f))
    for (side in Side.entries) body.legAngles(side, limbDir(body.hips, side, 6f, 3f), 14f, fold = -body.hips.f)
    pullUpBar(0f, barY)
}
