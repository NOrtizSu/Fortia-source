package com.enjoyyourtime.globalfitness.ui.training.motion

import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

// Core and full-body patterns: crunches, leg raises, planks, twists, side bends, mountain
// climbers, burpees, Turkish get-ups, clean and press, carries and the neck machine.

private const val TAU = 2 * PI.toFloat()

/** Crunch variants. */
internal enum class Crunch { FLOOR, SIT_UP, CABLE, MACHINE }

/**
 * Crunches curl the upper back off the floor (the lower back stays down); sit-ups bring the whole
 * trunk up; the cable crunch kneels and curls down against a rope; the machine curls seated.
 */
internal fun crunch(kind: Crunch) = Motion.rep(Tempo.liftFirst(), Camera(if (kind == Crunch.CABLE || kind == Crunch.MACHINE) 26f else -24f)) { p ->
    when (kind) {
        Crunch.FLOOR, Crunch.SIT_UP -> {
            val sitUp = kind == Crunch.SIT_UP
            val pelvis = v(0f, 0.115f)
            body.torso(
                pelvis,
                if (sitUp) Basis.SUPINE.pitch(lerp(0f, 70f, p)) else Basis.SUPINE,
                bend = if (sitUp) lerp(0f, 12f, p) else lerp(0f, 40f, p),
                nod = lerp(8f, 20f, p),
            )
            body.standOn(0.42f, width = 0.26f, out = 6f, pole = v(0.3f, 1f, 0.1f))
            mat()
            if (sitUp) {
                for (side in Side.entries) body.arm(side, body.onChest(0.14f, -0.12f, side.sign * 0.06f), body.chest.dir(0f, -1f, side.sign * 1f))
            } else {
                behindHead()
            }
        }
        Crunch.CABLE -> {
            val knee = v(0f, BodySize.KNEE_RADIUS)
            val hip = knee + dirXY(76f) * BodySize.THIGH
            // Tall with a slight hinge at the start; the column an arm's length ahead, clear of the head at the bottom.
            body.torso(hip, Basis.UPRIGHT.pitch(lerp(14f, 42f, p)), bend = lerp(2f, 52f, p), nod = lerp(0f, 20f, p))
            for (side in Side.entries) body.leg(side, v(-0.42f, 0.17f, side.sign * 0.11f), v(1f, -1.5f, 0f), Foot(dirXY(250f), dirXY(340f)))
            val pulley = v(0.86f, 2.0f)
            for (side in Side.entries) body.arm(side, body.onChest(0.13f, 0.2f, side.sign * 0.08f), body.chest.dir(0.2f, -1f, side.sign * 0.6f))
            val knot = (body.handOf(Side.NEAR) + body.handOf(Side.FAR)) * 0.5f + (pulley - body.neck).unit() * 0.12f
            add(Cord(listOf(knot, body.handOf(Side.NEAR)), 0.026f, Ink.CABLE))
            add(Cord(listOf(knot, body.handOf(Side.FAR)), 0.026f, Ink.CABLE))
            cable(pulley, knot, fit = false)
            add(Block(v(0.99f, 1.05f), Basis.UPRIGHT, v(0.1f, 1.05f, 0.24f), Ink.FRAME, fit = false, bias = -0.6f))
            mat()
        }
        Crunch.MACHINE -> {
            val seatTop = 0.5f
            body.torso(v(0f, seatTop + SEAT_HIP), Basis.UPRIGHT.pitch(lerp(0f, 16f, p)), bend = lerp(0f, 34f, p), nod = lerp(0f, 14f, p))
            machineSeat(0f, seatTop)
            body.standOn(0.38f, width = 0.28f, out = 6f)
            for (side in Side.entries) {
                val hand = body.onChest(0.08f, 0.1f, side.sign * 0.2f)
                body.arm(side, hand, body.chest.dir(0.3f, -1f, side.sign * 0.4f))
                add(Rod(hand, body.onChest(-0.15f, 0.12f, side.sign * 0.22f), 0.025f, Ink.METAL))
                roller(body.shoulder(side) + body.chest.dir(0.04f, 0.06f, 0f), length = 0.12f, radius = 0.045f)
            }
            add(Rod(body.onChest(-0.15f, 0.12f, 0.24f), v(-0.35f, 1.0f, 0.24f), 0.03f, Ink.FRAME, bias = -0.2f))
            add(Rod(v(-0.35f, 0f, 0.24f), v(-0.35f, 1.05f, 0.24f), 0.04f, Ink.FRAME, bias = -0.4f))
        }
    }
}

/** A thin exercise mat under a figure lying on the floor. */
internal fun FrameBuilder.mat() {
    box(v(-0.95f, 0f, -0.35f), v(0.7f, 0.012f, 0.35f), Ink.PAD, fit = false, bias = -0.8f)
}

/** Hands behind the head, elbows out. */
private fun FrameBuilder.behindHead() {
    val pose = body
    for (side in Side.entries) {
        val target = pose.onChest(-0.07f, 0.2f, side.sign * 0.07f)
        pose.arm(side, target, pose.chest.dir(0.3f, 0.2f, side.sign * 1f))
    }
}

/** Leg raises: hanging from a bar, or lying on the floor; straight legs rise to level / vertical. */
internal fun legRaise(hanging: Boolean) = Motion.rep(Tempo.liftFirst(), Camera(if (hanging) 26f else -24f)) { p ->
    if (hanging) {
        val barY = 2.3f
        val shoulder = v(-0.02f, barY - armReach(0.3f - BodySize.SHOULDER_HALF, 0.02f, 0.985f))
        hangFrom(shoulder, lean = lerp(0f, -10f, p))
        for (side in Side.entries) body.arm(side, v(0f, barY, side.sign * 0.3f), v(-0.1f, -1f, side.sign * 1f))
        val raise = lerp(4f, 90f, p)
        for (side in Side.entries) body.legAngles(side, limbDir(Basis.UPRIGHT, side, raise, 2f), lerp(6f, 4f, p), fold = dirXY(raise - 180f))
        pullUpBar(0f, barY)
    } else {
        body.torso(v(0f, 0.115f), Basis.SUPINE, nod = 6f)
        val raise = lerp(4f, 84f, p)
        for (side in Side.entries) body.legAngles(side, v(cos(rad(raise)), sin(rad(raise)), side.sign * 0.02f), 4f, fold = dirXY(raise - 90f))
        // Arms flat on the floor beside the hips, nearly straight.
        for (side in Side.entries) body.arm(side, v(0.08f, BodySize.FIST_RADIUS, side.sign * 0.27f), v(0f, -0.2f, side.sign * 1f))
        mat()
    }
}

/** Plank variants. */
internal enum class Plank { FRONT, SIDE, COPENHAGEN }

/**
 * Planks: a still hold with slow breathing — the forearm plank seen from the side; the side plank
 * and the Copenhagen plank (top leg on a bench) seen from the front.
 */
internal fun plank(kind: Plank) = Motion.cycle(3.6f, camera = if (kind == Plank.FRONT) Camera(22f) else Camera(84f, 6f)) { phase ->
    val breath = sin(phase * TAU)
    if (kind == Plank.FRONT) {
        val ankle = v(-0.86f, 0.185f)
        val shoulderY = BodySize.UPPER_ARM + BodySize.ELBOW_RADIUS + 0.004f
        val line = BodySize.THIGH + BodySize.SHIN - 0.01f + BodySize.LOWER_SPINE + BodySize.UPPER_SPINE - BodySize.SHOULDER_DROP
        val angle = deg(asin((shoulderY - ankle.y) / line)) + 0.35f * breath
        plankBody(ankle, angle, nod = 6f)
        val shoulders = body.shoulders()
        for (side in Side.entries) {
            val elbow = v(shoulders.x, BodySize.ELBOW_RADIUS, side.sign * BodySize.SHOULDER_HALF)
            val hand = elbow + v(sqrt(BodySize.FOREARM * BodySize.FOREARM - 0.06f * 0.06f), 0f, -side.sign * 0.06f)
            body.arm(side, hand.withY(BodySize.FIST_RADIUS), v(-0.3f, -1f, side.sign * 0.1f))
        }
        mat()
        return@cycle
    }
    sidePlank(kind == Plank.COPENHAGEN, breath)
}

/**
 * Side-lying plank on the far forearm, seen from the front: the body is a straight line from the
 * feet (on the floor, or the top foot on a bench for the Copenhagen plank) to the head.
 */
private fun FrameBuilder.sidePlank(copenhagen: Boolean, breath: Float) {
    val feet = if (copenhagen) v(0f, Kit.BENCH_TOP + 0.05f, 0.62f) else v(0f, 0.07f, 0.62f)
    val legLine = BodySize.THIGH + BodySize.SHIN - 0.01f
    val spine = BodySize.LOWER_SPINE + BodySize.UPPER_SPINE - BodySize.SHOULDER_DROP
    // Body angle that puts the far shoulder an upper arm above its elbow on the floor.
    val shoulderY = BodySize.UPPER_ARM + BodySize.ELBOW_RADIUS + 0.004f
    val angle = solve(-30f, 40f) { a ->
        val basis = Basis.UPRIGHT.roll(a - 90f)
        val pelvis = feet + basis.u * legLine - basis.l * (if (copenhagen) BodySize.HIP_HALF else 0f)
        (pelvis + basis.u * spine - basis.l * BodySize.SHOULDER_HALF).y - shoulderY
    } + 0.3f * breath
    val basis = Basis.UPRIGHT.roll(angle - 90f)
    val pelvis = feet + basis.u * legLine - basis.l * (if (copenhagen) BodySize.HIP_HALF else 0f)
    body.torso(pelvis, basis, sideways = 4f, nod = -6f)
    if (copenhagen) {
        body.leg(Side.NEAR, feet, basis.f, Foot(basis.f, basis.u))
        // The bottom leg lifted towards the underside of the bench, which stands on legs so it shows.
        body.leg(Side.FAR, feet - basis.l * 0.2f, basis.f, Foot(basis.f, basis.u))
        val padY = Kit.BENCH_TOP - Kit.PAD_HALF_THICK
        pad(v(0f, padY, 0.42f), v(0f, padY, 0.95f), width = 0.5f, bias = -0.4f)
        for (z in listOf(0.5f, 0.87f)) add(Rod(v(0f, 0.03f, z), v(0f, Kit.BENCH_TOP - 0.08f, z), 0.028f, Ink.FRAME, bias = -0.45f))
    } else {
        for (side in Side.entries) body.leg(side, feet + basis.l * (side.sign * 0.06f + 0.03f), basis.f, Foot(basis.f, basis.u))
    }
    val far = body.shoulder(Side.FAR)
    val elbow = v(far.x, BodySize.ELBOW_RADIUS, far.z)
    body.arm(Side.FAR, elbow + v(BodySize.FOREARM, 0f, 0f).withY(BodySize.FIST_RADIUS - BodySize.ELBOW_RADIUS), v(-0.3f, -1f, 0f))
    body.arm(Side.NEAR, pelvis + basis.l * 0.19f + basis.u * 0.05f, basis.l + basis.u * 0.6f - basis.f * 0.3f)
}

/**
 * Russian twist: sitting back in a V with the feet up, rotating the trunk from side to side, hands
 * together; seen from above the near side, so the knees do not hide the hands at the far hip.
 */
internal fun russianTwist() = Motion.cycle(2.6f, camera = Camera(34f, 34f)) { phase ->
    val s = sin(phase * TAU)
    val twist = 46f * s
    body.torso(v(0f, 0.12f), Basis.UPRIGHT.pitch(-38f), twist = twist, nod = 10f)
    for (side in Side.entries) body.leg(side, v(0.48f, 0.2f, side.sign * 0.09f), v(0.2f, 1f, 0f))
    // Hands together in front of the chest, brought down towards the floor beside the hip at each end.
    val front = body.onChest(0.36f, -0.2f)
    val floor = v(-0.02f, 0.16f, (if (s >= 0f) 1f else -1f) * 0.32f)
    val hands = lerp(front, floor, Ease.IN_OUT.apply(kotlin.math.abs(s)) * 0.85f)
    for (side in Side.entries) body.reachArm(side, hands + body.chest.l * (side.sign * 0.05f), body.chest.dir(0f, -1f, side.sign * 1f))
}

/** The [side] hand towards [target], as far as an arm only just short of straight reaches. */
internal fun Rig.reachArm(side: Side, target: V3, pole: V3, reach: Float = 0.58f) {
    val s = shoulder(side)
    val to = target - s
    arm(side, if (to.length > reach) s + to.unit() * reach else target, pole)
}

/** Cable woodchop, seen from the front: a diagonal pull from high on the near side to low past the far knee, the trunk turning with it. */
internal fun woodchop() = Motion.rep(Tempo.liftFirst(), Camera(70f)) { p ->
    val turn = lerp(42f, -40f, p)
    // Down to just outside the far knee: the knees bend and the trunk hinges and turns into it.
    body.torso(v(lerp(-0.03f, -0.05f, p), lerp(0.9f, 0.64f, p)), Basis.UPRIGHT.pitch(lerp(6f, 36f, p)), twist = turn)
    body.standOn(0f, width = 0.5f, out = 14f, pole = v(1f, 0.1f, 0.3f))
    val hands = lerp(v(0.18f, 1.62f, 0.42f), v(0.3f, 0.6f, -0.34f), p)
    for (side in Side.entries) body.arm(side, hands + V3.Z * (side.sign * 0.04f), v(-0.3f, -1f, side.sign * 0.5f))
    add(Rod(hands - V3.Y * 0.05f, hands + V3.Y * 0.05f, 0.02f, Ink.METAL))
    cable(v(-0.1f, 2.05f, 0.95f), hands, fit = false)
}

/** Rotary torso machine: seated with the legs fixed, the trunk turns against the chest pad; seen from above the front. */
internal fun rotaryTorso() = Motion.rep(Tempo.liftFirst(), Camera(60f, 42f)) { p ->
    val seatTop = 0.5f
    body.torso(v(0f, seatTop + SEAT_HIP), twist = lerp(-4f, 40f, p))
    machineSeat(0f, seatTop)
    body.standOn(0.4f, width = 0.24f, out = 4f)
    val padAt = body.onChest(0.24f, -0.16f)
    add(Block(padAt, body.chest, v(0.03f, 0.13f, 0.17f), Ink.PAD, bias = 0.15f))
    for (side in Side.entries) {
        val hand = body.onChest(0.3f, -0.1f, side.sign * 0.2f)
        body.arm(side, hand, body.chest.dir(-0.2f, -1f, side.sign * 1f))
        add(Rod(hand - body.chest.u * 0.06f, hand + body.chest.u * 0.06f, 0.02f, Ink.METAL))
    }
}

/** Dumbbell side bend, seen from the front: bending sideways towards the dumbbell and back up. */
internal fun sideBend() = Motion.rep(Tempo.lowerFirst(), Camera(84f)) { p ->
    body.torso(v(0f, BodySize.STAND), sideways = lerp(-6f, 26f, p))
    body.standOn(0f, width = 0.32f)
    body.armAngles(Side.NEAR, v(0.03f, -1f, 0.08f), 6f, fold = V3.X)
    dumbbell(body.handOf(Side.NEAR), axis = V3.X)
    // The free hand on the waist, the elbow out to the side.
    body.arm(Side.FAR, body.onHips(0f, 0.2f, -0.2f), body.chest.dir(-0.3f, 0f, -1f))
}

/** A point by the head in the head's own axes, from the head's centre. */
internal fun Rig.head(forward: Float, up: Float, lateral: Float): V3 =
    neck + chest.u * BodySize.NECK + chest.dir(forward, up, lateral)

/**
 * Mountain climbers: from the top of a push-up, one knee is driven in to the chest while the other
 * leg is long behind on its toes; then they switch quickly, scissoring in the air with a little hop
 * of the hips: the knee coming in passes forward under the body, bent, while the leg going back
 * extends long with the foot low and lands on its toes. The shoulders stay over the hands.
 */
internal fun mountainClimber() = Motion.cycle(1.4f, camera = Camera(22f)) { phase ->
    val ankle = v(-0.86f, 0.185f)
    val line = BodySize.THIGH + BodySize.SHIN - 0.01f + BodySize.LOWER_SPINE + BodySize.UPPER_SPINE - BodySize.SHOULDER_DROP
    val angle = deg(asin((0.55f - ankle.y) / line))
    val shoulders = ankle + dirXY(angle) * line
    // Each leg holds in (1) or back (0), switching within [CLIMBER_SWITCH] of a cycle either side of 0 and ½.
    val drives = Side.entries.map { side -> climberDrive((phase + if (side == Side.NEAR) 0f else 0.5f) % 1f) }
    val toSwitch = minOf(phase, kotlin.math.abs(phase - 0.5f), 1f - phase)
    val hop = if (toSwitch < CLIMBER_SWITCH) 0.5f + 0.5f * cos(PI.toFloat() * toSwitch / CLIMBER_SWITCH) else 0f
    // The hop lifts the hips at the switch so the knee passing under them stays off the floor.
    val torso = angle - 8f * drives.max() - 24f * hop
    val spine = BodySize.LOWER_SPINE + BodySize.UPPER_SPINE - BodySize.SHOULDER_DROP
    body.torso(shoulders - dirXY(torso) * spine, Basis.UPRIGHT.pitch(90f - torso), nod = 10f)
    for (side in Side.entries) {
        val drive = drives[side.ordinal]
        val local = (phase + if (side == Side.NEAR) 0f else 0.5f) % 1f
        // Coming in around the start of its half, going back around the middle.
        val coming = local < 0.25f || local > 0.75f
        val planted = ankle.withZ(side.sign * 0.1f)
        val onToes = onToes(angle)
        if (drive < 0.01f) {
            body.leg(side, planted, v(0f, -1f, 0f), onToes)
        } else {
            // The foot travels low between its planted spot and the knee-in pose (the thigh
            // forward under the chest, the knee bent 135°), the knee pointing forward and down:
            // the leg going back extends long behind, skimming the floor, instead of kicking up,
            // so the body stays in a plank. The foot going back reaches the back early and the
            // one coming in leaves a little late, dipping so it never rises above its knee; at
            // the switch one leg is always long, its knee well off the floor.
            val hip = body.hip(side)
            val knee = hip + dirXY(335f) * BodySize.THIGH
            val tucked = knee + dirXY(200f) * BodySize.SHIN
            val swing = sin(PI.toFloat() * drive)
            val along = if (coming) drive.pow(1.3f) else drive * drive * drive * drive
            val lift = if (coming) -0.03f * swing * swing else 0.02f * swing
            // A little out to the side as it passes under the hips, coming in.
            val out = if (coming) side.sign * 0.05f * swing else 0f
            var at = lerp(planted, tucked.withZ(planted.z), along) + v(0f, lift, out)
            // No further than the straight leg reaches while the hips hop.
            val reach = BodySize.THIGH + BodySize.SHIN - 0.01f
            if (at.distanceTo(hip) > reach) at = hip + (at - hip).unit() * reach
            val point = lerp(angle - 85f + 360f, 240f, Ease.IN_OUT.apply((drive / 0.5f).coerceAtMost(1f)))
            body.leg(side, at, knee - lerp(hip, tucked, 0.5f), Foot(dirXY(point), dirXY(point + 90f)))
        }
        body.arm(side, v(shoulders.x, BodySize.FIST_RADIUS, side.sign * 0.27f), v(-1f, 0.2f, side.sign * 0.8f))
    }
}

/** Half the time a [mountainClimber] switch takes, as a fraction of the cycle. */
private const val CLIMBER_SWITCH = 0.14f

/** How far a mountain climber's leg is driven in at [local] (its own phase): in for the first half, back for the second, switching quickly. */
private fun climberDrive(local: Float): Float {
    val w = CLIMBER_SWITCH
    return when {
        local < w -> Ease.IN_OUT.apply((local + w) / (2 * w))
        local < 0.5f - w -> 1f
        local < 0.5f + w -> 1f - Ease.IN_OUT.apply((local - 0.5f + w) / (2 * w))
        local < 1f - w -> 0f
        else -> Ease.IN_OUT.apply((local - 1f + w) / (2 * w))
    }
}

/**
 * The [side] leg to [ankle] like [Rig.leg], the pole tipped up just enough that the knee stays on or
 * above the floor (legs folding on their way down to kneel or jumping in).
 */
private fun Rig.legKneeOffFloor(side: Side, ankle: V3, pole: V3, foot: Foot? = null) {
    leg(side, ankle, kneeOffFloorPole(hip(side), ankle, pole), foot)
}

/** [pole] tipped up just enough that a leg from [hip] to [ankle] keeps its knee on or above the floor. */
private fun kneeOffFloorPole(hip: V3, ankle: V3, pole: V3): V3 {
    val rest = BodySize.KNEE_RADIUS + 0.004f
    val kneeY = { lift: Float -> twoBone(hip, ankle, BodySize.THIGH, BodySize.SHIN, pole + V3.Y * lift).mid.y }
    if (kneeY(0f) >= rest) return pole
    var lo = 0f
    var hi = 3f
    repeat(20) {
        val mid = (lo + hi) / 2
        if (kneeY(mid) >= rest) hi = mid else lo = mid
    }
    return pole + V3.Y * hi
}

/** The relaxed foot [Rig] gives a leg from [hip] to [ankle] bent towards [pole]: toes the way the knee cap points. */
private fun relaxedFoot(hip: V3, ankle: V3, pole: V3): Foot {
    val ik = twoBone(hip, ankle, BodySize.THIGH, BodySize.SHIN, pole)
    val shin = (ik.end - ik.mid).unit()
    val bend = (ik.mid - hip).unit() - shin
    val forward = orthogonal(bend + ik.apex * 0.3f, shin, ik.apex)
    val dir = (forward * cos(rad(15f)) + shin * sin(rad(15f))).unit()
    return Foot(dir, orthogonal(-shin, dir))
}

/** Two foot orientations blended ([w] 0: [a], 1: [b]). */
private fun blendFeet(a: Foot, b: Foot, w: Float): Foot {
    val t = w.coerceIn(0f, 1f)
    val dir = lerp(a.dir, b.dir, t).unit()
    return Foot(dir, orthogonal(lerp(a.up, b.up, t), dir))
}

/** [ankle] raised just enough that a foot oriented as [foot] stays on or above the floor. */
internal fun footAbove(ankle: V3, foot: Foot): V3 {
    val sole = ankle.y - foot.up.y * BodySize.SOLE
    val lowest = minOf(sole + foot.dir.y * BodySize.TOE, sole - foot.dir.y * BodySize.HEEL)
    return if (lowest >= BodySize.FOOT_RADIUS) ankle else ankle.withY(ankle.y + BodySize.FOOT_RADIUS - lowest)
}

/**
 * A key pose of the burpee: pelvis, trunk lean, ankle placement and the hands — planted on the
 * floor ([hands] in world space when [onFloor]) or held relative to the shoulders.
 */
private class KeyPose(
    val time: Float,
    val pelvis: V3,
    val lean: Float,
    val hands: V3,
    val ankle: V3,
    val onFloor: Boolean = false,
    /** 0: feet flat; 1: on the toes behind a horizontal body. */
    val toes: Float = 0f,
)

/** Shoulder line of a key pose. */
private fun KeyPose.shoulders(): V3 = pelvis + Basis.UPRIGHT.pitch(lean).u * (BodySize.LOWER_SPINE + BodySize.UPPER_SPINE - BodySize.SHOULDER_DROP)

/**
 * The pose at [time] between [keys] (times increasing, the last equal in pose to the first). Hands
 * planted in both keys stay put; otherwise they swing around the shoulders (direction and reach
 * blended separately), so the arms never fold through the body on the way.
 */
private fun blendKeys(keys: List<KeyPose>, time: Float): Pair<KeyPose, V3> {
    var i = 1
    while (i < keys.size - 1 && keys[i].time < time) i++
    val a = keys[i - 1]
    val b = keys[i]
    val t = Ease.IN_OUT.apply(((time - a.time) / (b.time - a.time)).coerceIn(0f, 1f))
    val k = KeyPose(time, lerp(a.pelvis, b.pelvis, t), lerp(a.lean, b.lean, t), V3.ZERO, lerp(a.ankle, b.ankle, t), toes = lerp(a.toes, b.toes, t))
    val hands = if (a.onFloor && b.onFloor) {
        lerp(a.hands, b.hands, t)
    } else {
        val from = if (a.onFloor) a.hands - a.shoulders() else a.hands
        val to = if (b.onFloor) b.hands - b.shoulders() else b.hands
        val angle = lerp(angleXY(from), angleXY(to), t)
        k.shoulders() + dirXY(angle) * lerp(from.length, to.length, t)
    }
    return Pair(k, hands)
}

/**
 * Burpee: squat down with the hands on the floor (outside the knees), jump the feet back to a
 * plank, do a push-up, jump the feet in again and jump up with the arms overhead.
 */
internal fun burpee(): Motion {
    val stand = v(0f, BodySize.STAND)
    val down = v(0.06f, -0.5f)
    val up = v(0.02f, 0.56f)
    val squat = v(-0.2f, 0.48f)
    val floorHands = v(0.3f, BodySize.FIST_RADIUS)
    val plankAnkle = v(-0.86f, 0.185f)
    val plankPelvis = plankAnkle + dirXY(17f) * (BodySize.THIGH + BodySize.SHIN - 0.01f)
    // The bottom of the push-up: the straight body lowered until the chest nears the floor.
    val pushUpPelvis = plankAnkle + dirXY(6f) * (BodySize.THIGH + BodySize.SHIN - 0.01f)
    val flat = v(0f, BodySize.ANKLE)
    val keys = listOf(
        KeyPose(0f, stand, 3f, down, flat),
        KeyPose(0.45f, squat, 78f, floorHands, flat, onFloor = true),
        KeyPose(0.85f, plankPelvis, 73f, floorHands, plankAnkle, onFloor = true, toes = 1f),
        KeyPose(1.25f, pushUpPelvis, 84f, floorHands, plankAnkle, onFloor = true, toes = 1f),
        KeyPose(1.6f, plankPelvis, 73f, floorHands, plankAnkle, onFloor = true, toes = 1f),
        KeyPose(2.0f, squat, 78f, floorHands, flat, onFloor = true),
        KeyPose(2.7f, v(0f, 1.1f), 0f, up, v(0f, 0.26f)),
        KeyPose(3.25f, v(0f, 0.86f), 6f, down, flat),
        KeyPose(3.6f, stand, 3f, down, flat),
    )
    return Motion.cycle(3.6f, camera = Camera(22f)) { phase ->
        val (k, hands) = blendKeys(keys, phase * 3.6f)
        // The hips hop up a little as the feet jump back or in, so the legs fold in the air; the
        // trunk tips further forward so the shoulders stay over the planted hands.
        val hop = 4 * k.toes * (1 - k.toes)
        body.torso(k.pelvis + V3.Y * (0.1f * hop), Basis.UPRIGHT.pitch(k.lean + 12f * hop), nod = -k.lean * 0.4f)
        for (side in Side.entries) {
            // The feet jump between the squat and the plank: they leave the floor on the way, toes
            // pointed, then land flat or on the toes behind the plank; never below the floor.
            val inAir = hop
            val point = lerp(lerp(0f, 17f - 85f, k.toes), -75f, inAir)
            val foot = Foot(dirXY(point), dirXY(point + 90f))
            // Knees forward over the feet in the squat (inside the arms), pointing down in the plank.
            val pole = v(1f, lerp(0.2f, -0.2f, k.toes), side.sign * 0.05f)
            body.legKneeOffFloor(side, footAbove(k.ankle + V3.Y * (0.1f * inAir), foot).withZ(side.sign * 0.12f), pole, foot)
            body.arm(side, hands.withZ(side.sign * 0.29f), v(-1f, -0.2f, side.sign * 0.5f))
        }
    }
}

/**
 * A key pose of the Turkish get-up: the pelvis, the lower spine's lean ([pitch], as
 * Basis.UPRIGHT.pitch) and its sideways tilt towards the support hand ([roll]), the head's [nod],
 * and where the far ankle is (with the knee's pole, [V3.ZERO] to aim the knee at its kneeling spot,
 * and the foot) — the near foot stays planted.
 */
private class GetUpKey(val pelvis: V3, val pitch: Float, val roll: Float, val nod: Float, val ankle: V3, val pole: V3, val foot: Foot)

/** Where the far hand is planted, from lying until the half-kneel. */
private val GET_UP_HAND = v(-0.12f, BodySize.FIST_RADIUS, -0.6f)

/** The near foot, planted from lying to standing. */
private val GET_UP_FOOT = v(0.38f, BodySize.ANKLE, 0.14f)

/** Knee on the floor behind (leaning on the hand), then under the hips (half-kneeling). */
private val GET_UP_KNEE_BACK = v(-0.35f, BodySize.KNEE_RADIUS + 0.006f, -0.15f)
private val GET_UP_KNEE = v(-0.12f, BodySize.KNEE_RADIUS + 0.006f, -0.1f)

/** A kneeling foot: the toes tucked under, behind the knee. */
private val KNEELING_FOOT = Foot(dirXY(250f), dirXY(340f))

private val GET_UP_KEYS: List<GetUpKey> = run {
    val lyingAnkle = v(0.82f, 0.09f, -0.26f)
    val up = v(0.2f, 1f, 0f)
    // While the leg lies long (keys 0 to 3) the foot is worked out from the leg's line (heel down).
    val heel = Foot.flat(Side.FAR)
    listOf(
        // 0 lying, the bell pressed up; 1 onto the far elbow; 2 onto the far hand.
        GetUpKey(v(0f, 0.115f, 0f), -90f, 0f, 10f, lyingAnkle, up, heel),
        GetUpKey(v(0f, 0.115f, 0f), -60f, -15f, 0f, lyingAnkle, up, heel),
        GetUpKey(v(0f, 0.115f, 0f), -25f, -10f, -10f, lyingAnkle, up, heel),
        // 3 hips up into a bridge; 4 the far leg sweeping back under the body.
        GetUpKey(v(0.04f, 0.36f, 0f), -62f, -24f, -14f, lyingAnkle, v(0f, 0.2f, -1f), heel),
        GetUpKey(v(0f, 0.39f, -0.05f), -20f, -46f, -10f, v(-0.2f, 0.16f, -0.32f), v(0f, 0.3f, -1f), Foot(dirXY(200f), dirXY(290f))),
        // 5 the knee down behind, leaning on the hand; 6 half-kneeling tall, the hand off the floor.
        GetUpKey(v(-0.044f, 0.454f, -0.092f), 25f, -50f, -8f, GET_UP_KNEE_BACK + v(-0.42f, 0.11f, 0f), V3.ZERO, KNEELING_FOOT),
        GetUpKey(GET_UP_KNEE + v(0f, BodySize.THIGH, BodySize.HIP_HALF), 0f, 0f, -14f, GET_UP_KNEE + v(-0.42f, 0.11f, 0f), V3.ZERO, KNEELING_FOOT),
        // 7 up out of the lunge onto the back toes; 8 the back foot steps up: standing.
        GetUpKey(v(0.08f, 0.86f, 0f), 4f, 0f, -6f, liftedAnkle(-0.42f, 0f, 40f).withZ(-0.1f), v(1f, -0.2f, 0f), Foot(dirXY(-40f), dirXY(50f))),
        GetUpKey(v(0.36f, 0.92f, 0.01f), 0f, 0f, 0f, v(0.38f, BodySize.ANKLE, -0.1f), v(1f, 0.15f, 0f), Foot.flat(Side.FAR, 6f)),
    )
}

/**
 * Turkish get-up: from lying on the back with the kettlebell pressed up in the near hand (near knee
 * bent, the far arm and leg out wide), onto the far elbow, the far hand, hips up into a bridge, the
 * far leg swept back under the body onto the knee, the trunk up to a half-kneel, and standing up
 * out of the lunge; then every step back down. The bell arm stays vertical all the way. The driver
 * is the stage (0 lying .. 8 standing), eased into each step.
 */
internal fun turkishGetUp(): Motion {
    // Brisk, to fit the whole get-up and the way back down in one loop of under six seconds.
    val up = listOf(0.36f, 0.34f, 0.36f, 0.5f, 0.4f, 0.34f, 0.4f, 0.36f)
    val down = listOf(0.3f, 0.3f, 0.3f, 0.36f, 0.34f, 0.28f, 0.32f, 0.28f)
    val keys = mutableListOf(Key(0f, 0f), Key(0.2f, 0f))
    var t = 0.2f
    for (i in 1..8) {
        t += up[i - 1]
        keys += Key(t, i.toFloat())
    }
    t += 0.2f
    keys += Key(t, 8f)
    for (i in 7 downTo 0) {
        t += down[i]
        keys += Key(t, i.toFloat())
    }
    return Motion.rep(Track(keys), Camera(40f, 8f)) { stage -> getUpFrame(stage) }
}

private fun FrameBuilder.getUpFrame(stage: Float) {
    val i = stage.toInt().coerceIn(0, GET_UP_KEYS.size - 2)
    val f = (stage - i).coerceIn(0f, 1f)
    val a = GET_UP_KEYS[i]
    val b = GET_UP_KEYS[i + 1]
    body.torso(lerp(a.pelvis, b.pelvis, f), Basis.UPRIGHT.pitch(lerp(a.pitch, b.pitch, f)).roll(lerp(a.roll, b.roll, f)), nod = lerp(a.nod, b.nod, f))
    // The near foot stays planted; its knee points up while lying, forward once kneeling.
    body.leg(Side.NEAR, GET_UP_FOOT, lerp(v(0.3f, 1f, 0.2f), v(1f, 0.2f, 0.15f), ((stage - 3f) / 3f).coerceIn(0f, 1f)), Foot.flat(Side.NEAR, 6f))
    // The far leg: long on the floor, swept back under, kneeling, then stepping up beside the near foot.
    val hip = body.hip(Side.FAR)
    var ankle = lerp(a.ankle, b.ankle, f)
    if (i == 7) ankle += V3.Y * (0.12f * sin(PI.toFloat() * f))
    // The sweep swings the foot round in a wide arc, not straight under the hip.
    if (i == 3) ankle -= V3.Z * (0.24f * sin(PI.toFloat() * f))
    // Kneeling, the pole points from the middle of the leg at the knee on the floor (which slides
    // forward under the hips between keys 5 and 6), so the knee lands exactly there.
    val knee = lerp(GET_UP_KNEE_BACK, GET_UP_KNEE, (stage - 5f).coerceIn(0f, 1f))
    val kneelPole = knee - (hip + ankle) * 0.5f
    val poleA = if (a.pole == V3.ZERO) kneelPole else a.pole
    val poleB = if (b.pole == V3.ZERO) kneelPole else b.pole
    // Heel down with the toes up, square to the leg while it lies long out at an angle (from
    // key 3 on, square to where it lay, as the sweep carries the foot behind the hip).
    val toes = dirXY(angleXY((if (i <= 2) ankle else a.ankle) - hip) + 90f)
    val heel = Foot(toes, rotate(toes, V3.Z, rad(90f)))
    val fa = if (i <= 3) heel else a.foot
    val fb = if (i + 1 <= 3) heel else b.foot
    // The knee never dips into the floor on its way down to it.
    val pole = kneeOffFloorPole(hip, ankle, lerp(poleA, poleB, f))
    val foot = if (stage > 3f && stage < 5f) {
        // Swept under the body the leg turns out of the X-Y plane: the foot follows the knee cap
        // (relaxed), easing in from the heel-down foot and out into the kneeling foot.
        val relaxed = relaxedFoot(hip, ankle, pole)
        when {
            stage < 3.5f -> blendFeet(heel, relaxed, (stage - 3f) / 0.5f)
            stage > 4.5f -> blendFeet(relaxed, KNEELING_FOOT, (stage - 4.5f) / 0.5f)
            else -> relaxed
        }
    } else {
        // The foot turns in its own plane (the keys' feet all lie in the X-Y plane) the short way round.
        val from = angleXY(fa.dir)
        var to = angleXY(fb.dir)
        if (to - from > 180f) to -= 360f
        if (from - to > 180f) to += 360f
        val turn = lerp(from, to, f)
        Foot(dirXY(turn), dirXY(turn + 90f))
    }
    // Sweeping under, and rising from the knee, the toes stay on or above the floor: the ankle
    // lifts as the foot turns down.
    if (i == 6 || (stage > 3f && stage < 5f)) ankle = footAbove(ankle, foot)
    body.leg(Side.FAR, ankle, pole, foot)
    // The far hand stays planted until the half-kneel, then comes off the floor and swings out to
    // the side (turning about the shoulder, so it never reaches further than the arm).
    val farShoulder = body.shoulder(Side.FAR)
    val toFloor = GET_UP_HAND - farShoulder
    val handOff = (stage - 5f).coerceIn(0f, 1f)
    val swing = lerp(toFloor.unit(), limbDir(body.chest, Side.FAR, 14f, 32f), handOff).unit()
    val reach = lerp(minOf(toFloor.length, 0.585f), 0.56f, handOff)
    val elbowDown = 1f - kotlin.math.abs(stage - 1f).coerceAtMost(1f)
    body.arm(Side.FAR, if (handOff <= 0f) GET_UP_HAND else farShoulder + swing * reach, lerp(v(-0.6f, -0.3f, -1f), V3(0f, -1f, 0f), elbowDown))
    // The bell arm vertical over its shoulder the whole way.
    val top = body.shoulder(Side.NEAR) + V3.Y * 0.565f
    body.arm(Side.NEAR, top, v(0f, -0.2f, 1f))
    kettlebell(top, down = v(-0.3f, -0.4f, 0.1f), radius = 0.1f)
    mat()
}

/**
 * Kettlebell clean and press with one arm: from between the legs the bell is cleaned to the rack
 * at the shoulder, pressed overhead, lowered back to the rack and swung back down.
 */
internal fun cleanAndPress() = Motion.rep(Track.keys(0f to 0f, 0.35f to 0f, 0.95f to 1f, 1.25f to 1f, 1.95f to 2f, 2.3f to 2f, 3.0f to 1f, 3.3f to 1f, 4.0f to 0f), Camera(26f)) { stage ->
    val clean = stage.coerceIn(0f, 1f)
    val press = (stage - 1f).coerceIn(0f, 1f)
    val lean = lerp(30f, 2f, clean)
    body.torso(v(lerp(-0.12f, 0f, clean), lerp(0.8f, BodySize.STAND, clean)), Basis.UPRIGHT.pitch(lean), nod = -lean * 0.5f)
    body.standOn(0f, width = 0.4f, out = 12f, pole = v(1f, 0.1f, 0.3f))
    val s = body.shoulder(Side.NEAR)
    val hang = s + v(0.06f, -0.56f, -0.1f)
    val rack = body.onChest(0.13f, -0.03f, 0.1f)
    val overhead = s + v(-0.02f, 0.565f, 0.02f)
    val hand = if (stage <= 1f) {
        lerp(hang, rack, clean) + V3.X * (0.12f * sin(PI.toFloat() * clean))
    } else {
        lerp(rack, overhead, press)
    }
    body.arm(Side.NEAR, hand, if (stage <= 1f) v(-0.4f, -1f, 0.3f) else v(0.2f, -1f, lerp(0.3f, 1f, press)))
    body.armAngles(Side.FAR, limbDir(body.chest, Side.FAR, 8f, 24f), 12f, fold = body.chest.f)
    val down = when {
        stage <= 1f -> lerp(-V3.Y, v(-0.6f, -0.6f, 0f), clean)
        else -> lerp(v(-0.6f, -0.6f, 0f), v(-0.35f, -0.6f, 0f), press)
    }
    kettlebell(hand, down = down)
}

/**
 * A walking step for the near or far leg at [phase] (0..1) of the stride: stance with the foot on
 * the floor moving back from [center] + [reach] to [center] − [reach], then swing forward with the
 * foot lifted [lift]. Pair it with [gaitPelvis] (walks) or [runPelvis] (runs) for the pelvis
 * height, so the stance knee stays nearly straight.
 */
internal fun FrameBuilder.gaitLeg(side: Side, phase: Float, reach: Float, lift: Float, stance: Float, floor: Float = 0f, heelKick: Float = 0f, center: Float = 0f) {
    val z = side.sign * 0.1f
    val stanceAnkle = gaitStance(phase, reach, stance, floor, center)
    if (stanceAnkle != null) {
        val (ankle, angle) = stanceAnkle
        val a = rad(angle)
        body.leg(side, ankle.withZ(z), v(1f, 0.1f, 0f), Foot(v(cos(a), -sin(a)), v(sin(a), cos(a))))
    } else {
        // From the toe-off position back to the next heel strike, lifted on the way (and kicked up
        // behind when running).
        val s = (phase - stance) / (1 - stance)
        val from = liftedAnkle(center - reach, floor, 32f)
        val to = v(center + reach, floor + BodySize.ANKLE)
        val arc = sin(PI.toFloat() * s)
        val ankle = lerp(from, to, Ease.IN_OUT.apply(s)) + V3.Y * (lift * arc + heelKick * arc * arc * (1 - s)) - V3.X * (heelKick * 0.4f * arc)
        val a = rad(lerp(32f, -10f, s))
        body.leg(side, ankle.withZ(z), v(1f, 0.1f, 0f), Foot(v(cos(a), -sin(a)), v(sin(a), cos(a))))
    }
}

/**
 * The ankle of a [gaitLeg] in stance at [phase] and the foot's angle (heel strike with the toes up,
 * flat, then rolling onto the toes), or null while the leg swings.
 */
private fun gaitStance(phase: Float, reach: Float, stance: Float, floor: Float = 0f, center: Float = 0f): Pair<V3, Float>? {
    if (phase >= stance) return null
    val s = phase / stance
    val x = center + lerp(reach, -reach, s)
    val angle = when {
        s < 0.15f -> lerp(-10f, 0f, s / 0.15f)
        s > 0.45f -> lerp(0f, 32f, (s - 0.45f) / 0.55f)
        else -> 0f
    }
    val ankle = if (angle >= 0f) liftedAnkle(x, floor, angle) else v(x, floor + BodySize.ANKLE)
    return ankle to angle
}

/** Hip joint to ankle of a leg whose knee is bent [knee] degrees. */
private fun legSpan(knee: Float): Float {
    val t = BodySize.THIGH
    val s = BodySize.SHIN
    return sqrt(t * t + s * s + 2 * t * s * cos(rad(knee)))
}

/** The highest pelvis (centred at x = [pelvisX]) whose hip reaches [ankle] with the knee bent [knee] degrees. */
private fun pelvisOver(ankle: V3, pelvisX: Float, knee: Float): Float {
    val span = legSpan(knee)
    val dx = ankle.x - pelvisX
    val dz = BodySize.HIP_HALF - 0.1f
    return ankle.y + sqrt((span * span - dx * dx - dz * dz).coerceAtLeast(0.01f))
}

/** 0 at [x] = 0, 1 a quarter turn later, 0 again at a half: the twice-a-stride rise and fall of the pelvis. */
private fun strideWave(x: Float): Float = 0.5f - 0.5f * cos(x * 4 * PI.toFloat())

/**
 * Pelvis height of a walk at [phase] (the near leg's [gaitLeg] phase; the far leg is half a stride
 * later; [stance] over half the stride, so both feet are down for a moment): highest at mid-stance
 * with the stance knee bent [knee] degrees (never above [top]), lowest while both feet are down,
 * where the leading leg lands nearly straight. The pelvis is at [pelvisX].
 */
internal fun gaitPelvis(phase: Float, reach: Float, stance: Float, floor: Float = 0f, knee: Float = 12f, pelvisX: Float = 0f, center: Float = 0f, top: Float = BodySize.STAND + floor): Float =
    stridePelvis(phase, stance, v(center, floor + BodySize.ANKLE), v(center + reach, floor + BodySize.ANKLE), knee, pelvisX, top)

/**
 * Pelvis height of a run at [phase] (as [gaitPelvis]; [stance] under half the stride, so there is
 * a flight): lowest at mid-stance with the knee bent about [knee] degrees, rising up to [bob]
 * metres through the flight, but never so high that the landing foot cannot reach the floor with
 * the knee soft. Land under the body ([center] behind the hips) so the knee need not lock.
 */
internal fun runPelvis(phase: Float, reach: Float, stance: Float, floor: Float = 0f, knee: Float = 27f, bob: Float = 0.014f, pelvisX: Float = 0f, center: Float = 0f): Float =
    stridePelvis(phase, stance, v(center, floor + BodySize.ANKLE), v(center + reach, floor + BodySize.ANKLE), knee, pelvisX, bob = bob)

/** A running stride for [gaitLeg] and [runPelvis]: the foot lands just ahead of the hips and pushes off well behind. */
internal const val RUN_REACH = 0.25f
internal const val RUN_STANCE = 0.38f
internal const val RUN_CENTER = -0.1f

/**
 * The pelvis height of [gaitPelvis] (a walk: [stance] over half the stride) or [runPelvis] (a run)
 * for any surface, from the stance ankle at mid-stance [mid] and at the heel strike [strike].
 */
internal fun stridePelvis(phase: Float, stance: Float, mid: V3, strike: V3, knee: Float, pelvisX: Float = 0f, top: Float = 9f, bob: Float = 0.014f): Float {
    if (stance > 0.5f) {
        val high = minOf(top, pelvisOver(mid, pelvisX, knee))
        val landing = pelvisOver(strike, pelvisX, 6f)
        // The lowest point: half way through the double support that starts at the near heel strike.
        val low = (stance - 0.5f) / 2
        val atStrike = strideWave(-low)
        val bottom = minOf(high, (landing - high * atStrike) / (1 - atStrike))
        return lerp(bottom, high, strideWave(phase - low))
    }
    val lowest = pelvisOver(mid, pelvisX, knee)
    val landing = pelvisOver(strike, pelvisX, 12f)
    val atStrike = strideWave(-stance / 2)
    val rise = if (atStrike > 0.01f) minOf(bob, maxOf(0f, (landing - lowest) / atStrike)) else bob
    return lowest + rise * strideWave(phase - stance / 2)
}

/** Farmer's carry: walking tall with a heavy dumbbell in each hand, shoulders set. */
internal fun farmersCarry() = Motion.cycle(2.2f, cycles = 2, camera = Camera(26f)) { phase ->
    body.torso(v(0f, gaitPelvis(phase, 0.25f, 0.6f)), Basis.UPRIGHT.pitch(2f), shrug = 0.02f)
    for (side in Side.entries) {
        gaitLeg(side, (phase + if (side == Side.NEAR) 0f else 0.5f) % 1f, reach = 0.25f, lift = 0.07f, stance = 0.6f)
        body.hang(side, forward = 2f * sin((phase + if (side == Side.NEAR) 0f else 0.5f) * TAU), out = 9f)
        dumbbell(body.handOf(side), axis = V3.X, headRadius = 0.08f)
    }
}

/** Neck machine: seated with the forehead on the pad, the neck bending forward against it and back. */
internal fun neckMachine() = Motion.rep(Tempo.liftFirst(), Camera(26f)) { p ->
    val seatTop = 0.5f
    seated(seatTop = seatTop, recline = 0f, footX = 0.4f, width = 0.3f, nod = lerp(-16f, 30f, p), drawSeat = false)
    machineSeat(0f, seatTop)
    val pose = body
    val padAt = pose.onChest(0f, 0f) + Basis.UPRIGHT.pitch(lerp(-16f, 30f, p)).let { it.u * BodySize.NECK + it.f * (BodySize.HEAD_RADIUS + 0.05f) }
    val headBasis = Basis.UPRIGHT.pitch(lerp(-16f, 30f, p))
    add(Block(padAt, headBasis, v(0.025f, 0.065f, 0.09f), Ink.PAD, bias = 0.2f))
    add(Rod(padAt + headBasis.f * 0.03f, v(0.05f, 1.75f), 0.025f, Ink.FRAME, fit = false, bias = -0.2f))
    for (side in Side.entries) body.arm(side, body.onHips(0.12f, 0.02f, side.sign * 0.28f), v(-0.3f, -1f, side.sign * 0.6f))
}
