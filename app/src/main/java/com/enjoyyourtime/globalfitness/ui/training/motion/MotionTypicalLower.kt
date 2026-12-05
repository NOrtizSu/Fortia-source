package com.enjoyyourtime.globalfitness.ui.training.motion

import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.sin

// Leg, glute, core and grip patterns of the everyday gym exercises added after 1.13: the single-leg
// press, the V-squat, squats, lunges and deadlifts with dumbbells or a bar, the dumbbell hip thrust,
// the captain's chair, seated knee tucks, oblique crunches, side bends on the Roman chair, the reverse
// plank, the stomach vacuum, the wrist roller and the hand gripper. They reuse the shared helpers and
// leave the other patterns untouched.

private const val TAU = 2 * PI.toFloat()

/** Hip joints to the shoulder line. */
private const val SPINE = BodySize.LOWER_SPINE + BodySize.UPPER_SPINE - BodySize.SHOULDER_DROP

/** Hip joints to the ankles of a nearly straight leg. */
private const val LEGS = BodySize.THIGH + BodySize.SHIN - 0.01f

/**
 * Single-leg press on the 45° sled: the near foot in the middle of the platform bends towards the
 * chest and presses back, the far foot rests on the floor in front of the seat.
 */
internal fun singleLegPress() = Motion.rep(Tempo.lowerFirst(), Camera(22f)) { p ->
    val hip = v(0f, 0.52f)
    val basis = Basis.UPRIGHT.pitch(-52f)
    body.torso(hip, basis, nod = 22f)
    val rail = dirXY(42f)
    val toes = dirXY(132f)
    val ankle = hip + rail * lerp(0.82f, 0.48f, p) + toes * 0.05f
    body.leg(Side.NEAR, ankle.withZ(0.07f), toes + V3.Z * 0.2f, Foot(toes, -rail))
    body.stand(Side.FAR, 0.5f, z = -0.16f, out = 8f, pole = v(1f, 0.6f, -0.15f))
    // The platform rests against the ball of the working foot.
    val leg = body.legOf(Side.NEAR)
    val sole = ((leg.heel + leg.toe) * 0.5f).withZ(0f)
    val plate = sole + rail * (BodySize.FOOT_RADIUS + 0.025f) + toes * 0.04f
    add(Block(plate, Basis(rail, toes, V3.Z), v(0.025f, 0.26f, 0.24f), Ink.FRAME, bias = -0.1f))
    // Seat and back pad, rails, handles.
    pad(hip + basis.dir(-0.12f, -0.2f, 0f), hip + basis.dir(-0.14f, 0.62f, 0f), width = 0.38f, thick = 0.08f, up = basis.f, bias = -0.25f)
    pad(hip - V3.Y * 0.13f - rail * 0.2f, hip - V3.Y * 0.13f + rail * 0.15f, width = 0.38f, thick = 0.08f, up = toes, bias = -0.25f)
    for (s in listOf(-1f, 1f)) add(Rod(hip + rail * 0.3f + V3.Z * (s * 0.38f) - toes * 0.1f, hip + rail * 1.5f + V3.Z * (s * 0.38f) - toes * 0.1f, 0.025f, Ink.FRAME, fit = false, bias = -0.4f))
    add(Rod(v(hip.x - 0.3f, 0.02f), v(hip.x + 1.2f, 0.02f), 0.03f, Ink.FRAME, fit = false, bias = -0.4f))
    for (side in Side.entries) body.arm(side, hip + v(0.12f, 0.02f, side.sign * 0.3f), v(-0.3f, -1f, side.sign * 0.6f))
}

/**
 * V-squat machine: standing on the angled platform with the shoulders under the pads of a lever
 * that pivots in front of the feet; the hips sink back and down between the feet as the pads swing
 * down along the lever's arc, the trunk leaning a little forward, and drive back up.
 */
internal fun vSquat() = Motion.rep(Tempo.lowerFirst(), Camera(26f, 4f)) { p ->
    val ankle = v(0.05f, 0.25f)
    val foot = Foot(dirXY(16f), dirXY(106f))
    // The shoulder line travels on an arc round the pivot, from standing tall to thighs about parallel.
    val pivot = v(0.88f, 0.9f)
    val radius = 1.04f
    val top = angleXY(v(0.05f, 1.54f) - pivot)
    val bottom = angleXY(v(-0.15f, 1.04f) - pivot)
    val shoulders = pivot + dirXY(lerp(top, bottom, p)) * radius
    val lean = lerp(6f, 26f, p)
    val basis = Basis.UPRIGHT.pitch(lean)
    body.torso(shoulders - basis.u * SPINE, basis, nod = -lean * 0.4f)
    for (side in Side.entries) body.leg(side, ankle.withZ(side.sign * 0.15f), v(1f, 0.25f, side.sign * 0.3f), foot)
    // The angled foot platform on its base.
    val sole = ankle - foot.up * (BodySize.SOLE + BodySize.FOOT_RADIUS + 0.025f)
    add(Block(sole + foot.dir * 0.05f, Basis(foot.dir, foot.up, V3.Z), v(0.3f, 0.025f, 0.34f), Ink.FRAME, bias = -0.3f))
    add(Rod(v(-0.3f, 0.03f), v(1.0f, 0.03f), 0.03f, Ink.FRAME, fit = false, bias = -0.4f))
    add(Rod(sole + foot.dir * 0.2f - foot.up * 0.03f, v(0.25f, 0.03f), 0.03f, Ink.FRAME, bias = -0.4f))
    // Shoulder pads on the lever, the handles in front of them; the lever arms run outside the body to the pivot.
    for (side in Side.entries) roller(body.shoulder(side) + basis.u * 0.08f - basis.f * 0.01f, length = 0.13f, radius = 0.05f)
    val yoke = body.shoulders() + basis.u * 0.08f
    for (side in Side.entries) {
        val hand = yoke + basis.dir(0.16f, 0.04f, side.sign * 0.3f)
        body.arm(side, hand, v(-0.2f, -1f, side.sign * 0.7f))
        add(Rod(hand - basis.f * 0.05f, hand + basis.f * 0.05f, 0.02f, Ink.METAL))
        val end = yoke.withZ(side.sign * 0.36f)
        add(Rod(yoke.withZ(side.sign * 0.2f), end, 0.025f, Ink.FRAME, bias = -0.1f))
        add(Rod(end, pivot.withZ(side.sign * 0.36f), 0.032f, Ink.FRAME, bias = -0.2f))
    }
    // Plate horn on the far lever arm, the pivot on its post.
    val horn = lerp(yoke.withZ(-0.36f), pivot.withZ(-0.36f), 0.45f)
    add(Rod(horn, horn - V3.Z * 0.16f, 0.022f, Ink.METAL, bias = -0.3f))
    add(Disc(horn - V3.Z * 0.1f, V3.Z, Kit.PLATE_RADIUS, 0.045f, Ink.PLATE, hub = 0.035f, bias = -0.3f))
    for (s in listOf(-1f, 1f)) add(Rod(v(pivot.x, 0.03f, s * 0.36f), pivot.withZ(s * 0.36f), 0.04f, Ink.FRAME, fit = false, bias = -0.5f))
}

/**
 * Dumbbell squat: a dumbbell in each hand hanging at the sides, hips back and down to thighs about
 * parallel, chest up; the dumbbells go straight down outside the legs.
 */
internal fun dumbbellSquat() = Motion.rep(Tempo.lowerFirst(), Camera(22f)) { p ->
    val lean = lerp(4f, 34f, p)
    val basis = Basis.UPRIGHT.pitch(lean)
    // The trunk stays over the middle of the feet, the hips travelling back as they sink.
    val pelvis = v(0.05f - 0.36f * sin(rad(lean)), lerp(0.915f, 0.5f, p))
    body.torso(pelvis, basis, nod = -lean * 0.45f)
    body.standOn(0f, width = 0.3f, out = 14f, pole = v(1f, 0.1f, 0.25f))
    for (side in Side.entries) {
        // Straight arms hanging plumb from the shoulders, a little out so the weights pass beside the knees.
        val s = body.shoulder(side)
        val out = 0.13f
        val hand = s + v(0.01f, -armReach(out, 0.01f, 0.985f), side.sign * out)
        body.arm(side, hand, v(-0.2f, 0.1f, side.sign * 1f))
        dumbbell(hand, axis = V3.X)
    }
}

/**
 * Barbell reverse lunge: the bar on the upper back, the far foot steps back and the rear knee drops
 * towards the floor while the front (near) foot stays planted; then back to standing.
 */
internal fun barbellReverseLunge() = Motion.rep(Track.rep(go = 1.3f, hold = 0.2f, back = 1.1f, rest = 0.4f), Camera(24f)) { p ->
    val step = Ease.IN_OUT.apply((p / 0.42f).coerceIn(0f, 1f))
    val sink = Ease.IN_OUT.apply(((p - 0.3f) / 0.7f).coerceIn(0f, 1f))
    body.torso(v(lerp(0f, -0.3f, step), lerp(lerp(BodySize.STAND, 0.86f, step), 0.48f, sink)), Basis.UPRIGHT.pitch(5f))
    body.stand(Side.NEAR, 0f, z = 0.11f)
    body.stand(
        Side.FAR,
        lerp(-0.02f, -0.68f, step),
        z = -0.11f,
        floor = 0.07f * sin(PI.toFloat() * step) * (1 - sink),
        lift = lerp(0f, 52f, Ease.IN_OUT.apply(((p - 0.15f) / 0.85f).coerceIn(0f, 1f))),
        pole = v(0.4f, -1f, 0f),
    )
    val bar = body.onChest(-0.13f, -0.06f)
    barbell(bar)
    for (side in Side.entries) body.arm(side, bar.withZ(side.sign * 0.44f), body.chest.dir(-0.7f, -1f, side.sign * 0.4f))
}

/**
 * Dumbbell deadlift: the dumbbells on the floor beside the feet, gripped with the hips back, knees
 * bent and back flat; hips and shoulders rise together to standing tall with the weights at the
 * sides of the thighs, and lower the same way.
 */
internal fun dumbbellDeadlift() = Motion.rep(Track.rep(go = 1.0f, hold = 0.35f, back = 1.05f, rest = 0.45f), Camera(26f, 6f)) { p ->
    val handZ = 0.27f
    val head = 0.1f
    val handleX = 0.03f
    val handleY = lerp(head + 0.012f, 0.79f, Ease.IN_OUT.apply(p))
    val rise = Ease.IN_OUT.apply(p)
    hingeTo(v(handleX, handleY), lerp(54f, -2f, rise), ahead = lerp(0.06f, -0.02f, rise), handZ = handZ)
    body.standOn(-0.02f, width = 0.27f, out = 8f, pole = v(1f, 0.1f, 0.15f))
    for (side in Side.entries) {
        val hand = v(handleX, handleY, side.sign * handZ)
        body.arm(side, hand, v(-0.3f, 0.2f, side.sign * 1f))
        dumbbell(hand, axis = V3.X, headRadius = head)
    }
}

/**
 * Dumbbell hip thrust: upper back on a bench, one dumbbell held across the hips with both hands;
 * the hips rise until the body is straight from shoulders to knees, chin tucked.
 */
internal fun dumbbellHipThrust() = Motion.rep(Tempo.liftFirst(), Camera(-24f)) { p ->
    val shoulders = v(-0.52f, 0.47f)
    val angle = lerp(-40f, 2f, p)
    val pelvis = shoulders + dirXY(angle) * SPINE
    val basis = Basis.UPRIGHT.pitch(-90f - angle)
    body.torso(pelvis, basis, nod = 26f)
    body.standOn(0.36f, width = 0.34f, out = 8f, pole = v(0.3f, 1f, 0.2f))
    box(v(-0.84f, 0f, -0.32f), v(-0.55f, 0.43f, 0.32f), Ink.PAD, bias = -0.3f)
    // The dumbbell lies across the hip crease, the hands on the handle beside its heads, elbows out.
    val weight = pelvis + basis.f * (BodySize.THIGH_RADIUS + 0.075f) + basis.u * 0.02f
    for (side in Side.entries) body.arm(side, weight.withZ(side.sign * 0.05f), v(0f, 0.3f, side.sign * 1f))
    dumbbell(weight, axis = V3.Z, headRadius = 0.075f, bias = 0.05f)
}

/**
 * Captain's chair: back against the back pad, forearms on the arm pads with the hands on the grips,
 * the legs hanging; the knees come up to hip height or higher, the hips curling off the pad, then
 * lower slowly.
 */
internal fun captainsChairLegRaise() = Motion.rep(Tempo.liftFirst(), Camera(26f, 4f)) { p ->
    val pelvis = v(0f, 1.22f)
    body.torso(pelvis, Basis.UPRIGHT.pitch(lerp(0f, -8f, p)), bend = lerp(0f, 8f, p), nod = 6f, shrug = 0.03f)
    // Upper arms straight down, forearms level along the pads.
    for (side in Side.entries) body.armAngles(side, v(0.02f, -1f, side.sign * 0.06f), 90f, fold = V3.X)
    for (side in Side.entries) {
        val a = body.armOf(side)
        val along = (a.hand - a.elbow).unit()
        val under = V3.Y * -(BodySize.ELBOW_RADIUS + 0.035f)
        pad(a.elbow + under - along * 0.06f, a.elbow + under + along * 0.3f, width = 0.12f, thick = 0.06f, bias = -0.1f)
        add(Rod(a.hand - V3.Y * 0.06f, a.hand + V3.Y * 0.05f, 0.02f, Ink.METAL, bias = 0.05f))
    }
    val raise = lerp(4f, 102f, p)
    for (side in Side.entries) body.legAngles(side, limbDir(Basis.UPRIGHT, side, raise, 2f), lerp(8f, 108f, p), fold = dirXY(raise - 180f))
    // Back pad behind the trunk, posts and base of the tower.
    val back = v(-0.17f, pelvis.y + 0.25f)
    add(Block(back, Basis.UPRIGHT, v(0.04f, 0.32f, 0.17f), Ink.PAD, bias = -0.3f))
    for (s in listOf(-1f, 1f)) {
        add(Rod(v(-0.26f, 0.03f, s * 0.36f), v(-0.26f, 2.1f, s * 0.36f), 0.035f, Ink.FRAME, fit = false, bias = BEHIND))
        add(Rod(v(-0.26f, body.armOf(Side.NEAR).elbow.y - 0.1f, s * 0.36f), v(0.24f, body.armOf(Side.NEAR).elbow.y - 0.1f, s * 0.3f), 0.025f, Ink.FRAME, bias = -0.2f))
    }
    add(Rod(v(-0.5f, 0.03f), v(0.45f, 0.03f), 0.03f, Ink.FRAME, fit = false, bias = -0.4f))
}

/**
 * Seated knee tuck: sitting on the end of a bench, hands gripping it behind the hips, feet off the
 * floor; the legs stretch out as the trunk leans back, then the knees come in to the chest as the
 * trunk comes up to meet them.
 */
internal fun benchKneeTuck() = Motion.rep(Tempo.liftFirst(), Camera(-26f, 6f)) { p ->
    val seat = v(0.05f, Kit.BENCH_TOP + SEAT_HIP)
    val lean = lerp(-46f, -22f, p)
    body.torso(seat, Basis.UPRIGHT.pitch(lean), bend = lerp(4f, 16f, p), nod = lerp(18f, 12f, p))
    flatBench(-0.95f, 0.17f)
    val thigh = lerp(14f, 64f, p)
    for (side in Side.entries) {
        body.legAngles(side, v(cos(rad(thigh)), sin(rad(thigh)), side.sign * 0.04f), lerp(12f, 124f, p), fold = dirXY(thigh - 90f))
        // Hands on the edges of the bench just behind the hips, elbows pointing back.
        body.arm(side, v(seat.x - 0.12f, Kit.BENCH_TOP + 0.01f, side.sign * 0.17f), v(-1f, 0.2f, side.sign * 0.3f))
    }
}

/**
 * Oblique crunch, seen from above the feet: lying on the back with both knees dropped to the far
 * side and the hands behind the head; the shoulders curl up off the floor towards the ceiling.
 */
internal fun obliqueCrunch() = Motion.rep(Tempo.liftFirst(), Camera(-24f, 44f)) { p ->
    val hips = Basis.SUPINE.turn(-34f)
    body.torso(v(0f, 0.13f), hips, bend = lerp(0f, 34f, p), twist = 30f, nod = lerp(8f, 20f, p))
    handsBehindHead()
    // The knees fall together to the far side, the feet stacked near the midline.
    body.leg(Side.FAR, v(0.46f, BodySize.ANKLE, -0.16f), v(0.15f, 0.05f, -1f))
    body.leg(Side.NEAR, v(0.46f, BodySize.ANKLE + 0.08f, -0.12f), v(0.15f, 0.3f, -1f))
    mat()
}

/**
 * Roman chair side bend, seen from the front: lying sideways on the 45° back extension bench, the
 * far hip on the pad and the feet stacked under the rollers, arms crossed on the chest; the trunk
 * bends sideways down towards the floor and back up past straight.
 */
internal fun romanChairSideBend() = Motion.rep(Tempo.lowerFirst(), Camera(84f, 6f)) { p ->
    // Body line rising at 45° towards the far side (head towards -Z), the near side facing up.
    val basis = Basis.UPRIGHT.roll(-45f)
    val feet = v(0f, 0.32f, 0.6f)
    val pelvis = feet + basis.u * LEGS
    body.torso(pelvis, basis, sideways = lerp(10f, -50f, p), nod = 4f, tilt = lerp(6f, -12f, p))
    for (side in Side.entries) {
        val ankle = feet + basis.l * (side.sign * BodySize.HIP_HALF)
        body.leg(side, ankle, basis.f, Foot(basis.f, basis.u))
    }
    for (side in Side.entries) body.arm(side, body.onChest(0.14f, -0.1f, side.sign * 0.05f), body.chest.dir(0f, -1f, side.sign * 1f))
    // Hip pad under the far hip, foot plate, ankle rollers above and below the stacked feet, base.
    val padAt = pelvis - basis.l * (BodySize.HIP_HALF + BodySize.THIGH_RADIUS + 0.05f) - basis.u * 0.04f
    pad(padAt - basis.u * 0.18f, padAt + basis.u * 0.12f, width = 0.38f, thick = 0.08f, up = basis.l, bias = -0.2f)
    val plate = feet - basis.u * (BodySize.SOLE + BodySize.FOOT_RADIUS + 0.02f) + basis.f * 0.05f
    add(Block(plate, Basis(basis.f, basis.u, basis.l), v(0.13f, 0.02f, 0.2f), Ink.FRAME, bias = -0.2f))
    for (s in listOf(-1f, 1f)) {
        val c = feet + basis.l * (s * (BodySize.HIP_HALF + 0.09f)) + basis.u * 0.03f
        add(Rod(c - V3.X * 0.18f, c + V3.X * 0.18f, 0.045f, Ink.PAD))
    }
    add(Rod(v(0f, 0.03f, 0.85f), v(0f, 0.03f, -0.4f), 0.03f, Ink.FRAME, bias = -0.4f))
    add(Rod(v(0f, 0.03f, -0.2f), padAt - basis.l * 0.06f, 0.03f, Ink.FRAME, bias = -0.4f))
    add(Rod(v(0f, 0.03f, 0.75f), plate - basis.u * 0.03f, 0.03f, Ink.FRAME, bias = -0.4f))
}

/**
 * Reverse plank: face up, hands on the floor under the shoulders on straight arms, heels on the
 * floor, the body a straight line from the shoulders to the heels; a still hold with slow breathing.
 */
internal fun reversePlank() = Motion.cycle(3.6f, camera = Camera(-26f, 6f)) { phase ->
    val breath = sin(phase * TAU)
    val ankle = v(0.8f, 0.098f)
    val shoulderY = BodySize.FIST_RADIUS + armReach(0.03f, 0f, 0.985f)
    val line = LEGS + SPINE
    val angle = deg(asin((shoulderY - ankle.y) / line)) + 0.3f * breath
    val basis = Basis.UPRIGHT.pitch(angle - 90f)
    val pelvis = ankle + basis.u * LEGS
    body.torso(pelvis, basis, nod = -10f, shrug = 0.004f * breath)
    val foot = Foot(dirXY(62f), dirXY(152f))
    for (side in Side.entries) body.leg(side, ankle.withZ(side.sign * 0.1f), basis.f, foot)
    for (side in Side.entries) {
        val s = body.shoulder(side)
        body.arm(side, v(s.x + 0.01f, BodySize.FIST_RADIUS, side.sign * (BodySize.SHOULDER_HALF + 0.03f)), v(-1f, 0f, side.sign * 0.3f))
    }
    mat()
}

/**
 * Stomach vacuum: standing with the knees soft, leaning forward with the hands on the thighs; a
 * slow full breath out (the trunk rounding a little, the shoulders dropping), then a long hold with
 * the belly drawn in, breathing shallowly, and a release.
 */
internal fun stomachVacuum() = Motion.cycle(5.8f, camera = Camera(30f)) { phase ->
    // Breathing out over the first quarter, holding with small breaths, letting go at the end.
    val exhale = Ease.IN_OUT.apply((phase / 0.25f).coerceIn(0f, 1f)) * (1f - Ease.IN_OUT.apply(((phase - 0.85f) / 0.15f).coerceIn(0f, 1f)))
    val shallow = 0.15f * sin(phase * TAU * 5f) * exhale
    val lean = 38f
    body.torso(v(-0.12f, 0.86f), Basis.UPRIGHT.pitch(lean), bend = 7f * exhale + shallow, nod = -14f, shrug = -0.012f * exhale + 0.002f * shallow)
    body.standOn(0.02f, width = 0.3f, out = 10f, pole = v(1f, 0.1f, 0.2f))
    for (side in Side.entries) {
        val leg = body.legOf(side)
        val along = (leg.knee - leg.hip).unit()
        val front = orthogonal(V3.Y + V3.X, along)
        body.arm(side, lerp(leg.hip, leg.knee, 0.66f) + front * (BodySize.THIGH_RADIUS + BodySize.FIST_RADIUS - 0.01f), v(0.2f, -0.2f, side.sign * 1f))
    }
}

/**
 * Wrist roller: standing, arms straight in front at shoulder height holding the roller palms down;
 * the wrists turn it one hand after the other, winding the cord until the plate reaches the roller,
 * then unwind it the same way.
 */
internal fun wristRoller() = Motion.rep(Track.rep(go = 2.4f, hold = 0.25f, back = 2.6f, rest = 0.35f), Camera(32f, 6f)) { p ->
    body.torso(v(0f, BodySize.STAND), nod = 6f)
    body.standOn(0f, width = 0.3f, out = 8f)
    val roller = body.shoulders() + v(0.565f, -0.04f, 0f)
    // Each wrist flexes and extends five times over the climb, the two hands half a turn apart.
    val turns = 5f
    for (side in Side.entries) {
        val offset = if (side == Side.NEAR) 0f else 0.5f
        val bend = 36f * sin(TAU * (turns * p + offset))
        val handDir = dirXY(bend - 4f)
        val fist = roller.withZ(side.sign * 0.17f)
        body.armWrist(side, fist - handDir * BodySize.HAND, v(-0.1f, -1f, side.sign * 0.25f), handDir)
    }
    add(Rod(roller.withZ(-0.27f), roller.withZ(0.27f), 0.02f, Ink.METAL))
    // The cord wound round the middle of the roller, and the plate hanging from it.
    add(Rod(roller.withZ(-0.04f), roller.withZ(0.04f), 0.024f + 0.014f * p, Ink.CABLE, bias = 0.02f))
    val plateY = lerp(0.2f, roller.y - 0.2f, p)
    add(Cord(listOf(roller + v(0.02f, -0.02f), v(roller.x + 0.02f, plateY + 0.1f)), 0.01f, Ink.CABLE, bias = 0.01f))
    add(Disc(v(roller.x + 0.02f, plateY), V3.Z, 0.11f, 0.03f, Ink.PLATE, hub = 0.025f))
}

/**
 * Hand gripper: standing, the near forearm raised in front of the chest with the gripper in the
 * fist, thumb up; the handles squeeze together until they touch and open again slowly.
 */
internal fun handGripper() = Motion.rep(Track.rep(go = 0.5f, hold = 0.4f, back = 0.8f, rest = 0.35f), Camera(12f, 4f)) { p ->
    body.torso(v(0f, BodySize.STAND), nod = 10f)
    body.standOn(0f, width = 0.3f, out = 8f)
    body.armAngles(Side.NEAR, v(0.12f, -1f, 0.08f), 90f, fold = V3.X)
    body.hang(Side.FAR, forward = 4f, out = 8f)
    val a = body.armOf(Side.NEAR)
    val fist = a.hand
    val forearm = (a.hand - a.elbow).unit()
    val up = orthogonal(V3.Y, forearm)
    val across = (forearm cross up).unit()
    // The spring above the thumb; the palm handle stays, the finger handle closes onto it. Drawn a
    // little large and opening wide, seen nearly side on, so the squeeze reads at a small size.
    val coil = fist + up * 0.07f
    add(Disc(coil, across, 0.03f, 0.02f, Ink.METAL, bias = 0.06f))
    val length = 0.2f
    val palm = rotate(-up, across, rad(-6f))
    add(Rod(coil, coil + palm * length, 0.016f, Ink.PLATE, bias = 0.05f))
    val fingers = rotate(-up, across, rad(lerp(46f, 1f, p) - 6f))
    add(Rod(coil, coil + fingers * length, 0.016f, Ink.PLATE, bias = 0.07f))
}
