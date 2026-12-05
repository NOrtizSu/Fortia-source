package com.enjoyyourtime.globalfitness.ui.training.motion

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

// Lower-body patterns: squats and hinges.

/** Where a squat's load sits. */
internal enum class SquatLoad { BACK_BAR, FRONT_BAR, SMITH, GOBLET_DUMBBELL, GOBLET_KETTLEBELL, BODYWEIGHT }

/** Middle of the feet: where a balanced load stays above. */
private const val MID_FOOT = 0.05f

/**
 * A squat: hips back and down to thighs about parallel, feet planted shoulder-width and turned
 * out, knees tracking the toes. The pelvis is placed so the load (or the trunk, without one) stays
 * over the middle of the feet, which sets how far the hips travel back. The front squat is seen
 * more from the front, so the near plate clears the head and the racked bar.
 */
internal fun squat(load: SquatLoad) = Motion.rep(Tempo.lowerFirst(), Camera(if (load == SquatLoad.FRONT_BAR) 45f else 22f)) { p ->
    val upright = load == SquatLoad.FRONT_BAR || load == SquatLoad.GOBLET_DUMBBELL || load == SquatLoad.GOBLET_KETTLEBELL
    val lean = lerp(4f, if (upright) 24f else if (load == SquatLoad.BODYWEIGHT) 36f else 44f, p)
    val basis = Basis.UPRIGHT.pitch(lean)
    val spine = BodySize.LOWER_SPINE + BodySize.UPPER_SPINE
    val loadAt = when (load) {
        SquatLoad.BACK_BAR, SquatLoad.SMITH -> basis.u * spine + basis.dir(-0.13f, -0.06f, 0f)
        SquatLoad.FRONT_BAR -> basis.u * spine + basis.dir(0.14f, -0.07f, 0f)
        SquatLoad.GOBLET_DUMBBELL, SquatLoad.GOBLET_KETTLEBELL -> basis.u * (spine - 0.17f) + basis.dir(0.25f, 0f, 0f)
        SquatLoad.BODYWEIGHT -> basis.u * 0.36f
    }
    val goblet = load == SquatLoad.GOBLET_DUMBBELL || load == SquatLoad.GOBLET_KETTLEBELL
    val pelvis = v(MID_FOOT - loadAt.x * (if (goblet) 0.55f else 1f), lerp(0.915f, if (upright) 0.47f else 0.5f, p))
    body.torso(pelvis, basis, nod = -lean * 0.45f)
    body.standOn(0f, width = 0.34f, out = 18f, pole = v(1f, 0.1f, 0.3f))
    val load3 = pelvis + loadAt
    when (load) {
        SquatLoad.BACK_BAR, SquatLoad.SMITH -> {
            barbell(load3)
            for (side in Side.entries) body.arm(side, load3.withZ(side.sign * 0.44f), basis.dir(-0.7f, -1f, side.sign * 0.4f))
            if (load == SquatLoad.SMITH) smithRails(load3.x, 2.1f)
        }
        SquatLoad.FRONT_BAR -> {
            barbell(load3)
            for (side in Side.entries) body.arm(side, load3.withZ(side.sign * 0.24f), basis.dir(1f, 0.4f, side.sign * 0.3f))
        }
        SquatLoad.GOBLET_DUMBBELL, SquatLoad.GOBLET_KETTLEBELL -> {
            for (side in Side.entries) body.arm(side, load3 + basis.u * 0.05f + V3.Z * (side.sign * 0.06f), basis.dir(0.1f, -1f, side.sign * 0.6f))
            if (load == SquatLoad.GOBLET_DUMBBELL) dumbbell(load3 - basis.u * 0.03f, axis = basis.u, headRadius = 0.075f)
            else kettlebell(load3 + basis.u * 0.05f, down = -basis.u, radius = 0.105f)
        }
        SquatLoad.BODYWEIGHT -> for (side in Side.entries) {
            body.armAngles(side, limbDir(Basis.UPRIGHT, side, lerp(25f, 88f, p), 4f), elbow = 6f, fold = V3.Y)
        }
    }
}

/**
 * A deadlift from the floor: the bar travels straight up over the middle of the feet, dragging up the
 * shins and thighs, shoulders just in front of it until it passes the knees; [sumo] stands wide with the
 * hands inside the knees. The trunk leans only as much as keeps the bar on the front of the legs (the
 * knees move back out of its way as it rises), and locks out tall with the bar on the thighs.
 */
internal fun deadlift(sumo: Boolean): Motion {
    val handZ = if (sumo) 0.19f else 0.27f
    val plate = 0.225f
    // Sumo: knees pushed well out, so the shins stay near vertical and the trunk more upright.
    val stance = HingeStance(if (sumo) 0.03f else -0.03f, width = if (sumo) 0.72f else 0.26f, out = if (sumo) 35f else 6f, pole = if (sumo) v(0.6f, 0.1f, 1f) else v(1f, 0.1f, 0.12f))
    val barX = if (sumo) 0.11f else 0.115f
    val clear = barClear()
    val top = hingeTop(barX, handZ, stance, clear)
    return Motion.rep(Track.rep(go = 1.0f, hold = 0.35f, back = 1.05f, rest = 0.45f), Camera(if (sumo) 42f else 22f)) { p ->
        val barY = lerp(plate, top.bar.y, Ease.IN_OUT.apply(p))
        val rise = (barY - plate) / (top.bar.y - plate)
        val bar = v(barX, barY)
        // Hips and shoulders rise together off the floor; the hips drive through only near the top.
        val late = rise * rise * rise * rise
        pullFromLegs(bar, ahead = lerp(if (sumo) 0.04f else 0.06f, top.ahead, late), handZ, stance, clear, minLean = lerp(if (sumo) 42f else 58f, -2f, late))
        barbell(bar, plateRadius = plate)
        for (side in Side.entries) body.arm(side, bar.withZ(side.sign * handZ), v(-0.3f, 0.2f, side.sign * 1f))
    }
}

/**
 * A Romanian deadlift: knees soft and nearly still, hips pushed back while the weight slides down the
 * thighs to just below the knees, back flat. With dumbbells they hang in front of the thighs.
 */
internal fun romanianDeadlift(grip: Grip) = Motion.rep(Tempo.lowerFirst(), Camera(22f)) { p ->
    val dumbbells = grip == Grip.DUMBBELLS
    val handZ = if (dumbbells) 0.2f else 0.25f
    val bar = hingeWithSoftKnees(RDL_BAR_X, RDL_STANCE, handZ, lean = lerp(-2f, RDL_LEAN, p), legReach = lerp(STANDING_REACH, RDL_REACH, p), clear = barClear(if (dumbbells) 0.068f else Kit.BAR_RADIUS))
    if (dumbbells) {
        for (side in Side.entries) {
            val hand = bar.withZ(side.sign * handZ)
            body.arm(side, hand, v(-0.3f, 0.2f, side.sign * 1f))
            dumbbell(hand)
        }
    } else {
        barbell(bar)
        for (side in Side.entries) body.arm(side, bar.withZ(side.sign * handZ), v(-0.3f, 0.2f, side.sign * 1f))
    }
}

/** The feet of a hinge, both flat at ankle position [x], [width] apart, turned out [out] degrees, knees towards [pole]. */
internal class HingeStance(val x: Float, val width: Float, val out: Float, val pole: V3) {
    fun place(body: Rig) = body.standOn(x, width, out, pole = pole)

    /** The near ankle. */
    val ankle: V3 get() = v(x, BodySize.ANKLE, width / 2)
}

/** Bar over the middle of the feet, stance, depth (trunk lean) and knee bend at the bottom of the Romanian deadlifts. */
internal const val RDL_BAR_X = 0.09f
internal val RDL_STANCE = HingeStance(-0.03f, width = 0.24f, out = 4f, pole = v(1f, 0.1f, 0.1f))
internal const val RDL_LEAN = 80f
internal const val RDL_REACH = 0.835f

/** Hip joints to ankles of a figure standing tall (knees just soft). */
internal const val STANDING_REACH = 0.857f

/** Hip joints to the shoulder line, along the spine. */
private const val HINGE_SPINE = BodySize.LOWER_SPINE + BodySize.UPPER_SPINE - BodySize.SHOULDER_DROP

/** How far what the hands hold stays outside the legs at [bar] (negative: sunk in), on the body as placed. */
internal typealias BarClearance = Rig.(bar: V3) -> Float

/** A bar (or the heads of dumbbells hanging beside it) of [radius] across the body: it passes the legs at every depth. */
internal fun barClear(radius: Float = Kit.BAR_RADIUS): BarClearance = { bar -> legsClearance(bar, radius, flat = true) }

/**
 * How far a ball of [radius] at [p] stays outside the [leg] as drawn (thigh and shin), negative when it
 * sinks in. [flat] measures in the side plane only, for a bar across the body that passes the legs at
 * whatever depth they are.
 */
internal fun legClearance(p: V3, radius: Float, leg: LegPose, flat: Boolean = false): Float = minOf(
    capsuleGap(p, leg.hip, BodySize.THIGH_RADIUS, leg.knee, BodySize.KNEE_RADIUS, flat),
    capsuleGap(p, leg.knee, BodySize.KNEE_RADIUS, leg.ankle, BodySize.ANKLE_RADIUS, flat),
) - radius

/** [legClearance] against both legs. */
internal fun Rig.legsClearance(p: V3, radius: Float, flat: Boolean = false): Float =
    minOf(legClearance(p, radius, legOf(Side.NEAR), flat), legClearance(p, radius, legOf(Side.FAR), flat))

/**
 * Distance from [p] to the surface of the capsule [a]-[b]. A point behind the capsule (the way from the
 * capsule to it points mostly backwards, beside its length) counts as inside: what the hands hold stays
 * in front of the legs, never between them and the body.
 */
private fun capsuleGap(p: V3, a: V3, ra: Float, b: V3, rb: Float, flat: Boolean): Float {
    val q = if (flat) p.withZ(0f) else p
    val from = if (flat) a.withZ(0f) else a
    val ab = (if (flat) b.withZ(0f) else b) - from
    val t = (((q - from) dot ab) / (ab dot ab).coerceAtLeast(1e-6f)).coerceIn(0f, 1f)
    val c = from + ab * t
    val r = lerp(ra, rb, t)
    val d = q.distanceTo(c)
    val behind = t > 0.02f && t < 0.98f && q.x - c.x < -0.5f * d
    return if (behind) -d - r else d - r
}

/** The value from [from] towards [to] at which [gap] stops being negative, or [from] itself when it already clears. */
internal fun firstClearing(from: Float, to: Float, gap: (Float) -> Float): Float = if (gap(from) >= 0f) from else solve(from, to, gap)

/** [firstClearing] with [gap] measured on a trial frame laid out by [place]; then lays this frame out with the value found. */
internal fun FrameBuilder.layOutClearing(from: Float, to: Float, place: FrameBuilder.(Float) -> Unit, gap: Rig.(Float) -> Float): Float {
    val x = firstClearing(from, to) { FrameBuilder().apply { place(it) }.body.gap(it) }
    place(x)
    return x
}

/**
 * A hinge pulling a bar at [bar] up the legs, the shoulders [ahead] of it: the trunk leans as little as
 * keeps the bar on the front of the legs (more lean takes the hips back and up and the knees back with
 * them), never less than [minLean]. Returns the lean.
 */
internal fun FrameBuilder.pullFromLegs(bar: V3, ahead: Float, handZ: Float, stance: HingeStance, clear: BarClearance, minLean: Float = -2f): Float =
    layOutClearing(minLean, 85f, { lean -> hingeTo(bar, lean, ahead, handZ); stance.place(body) }) { _ -> clear(bar) }

/**
 * A hinge with soft knees (the hip joints [legReach] from the ankles) and the trunk at [lean]: the
 * weight at [barX] hangs from nearly straight arms touching the front of the legs, the shoulders as
 * far in front of it as that allows. Lays the frame out and returns where the bar is.
 */
internal fun FrameBuilder.hingeWithSoftKnees(barX: Float, stance: HingeStance, handZ: Float, lean: Float, legReach: Float, clear: BarClearance): V3 {
    val basis = Basis.UPRIGHT.pitch(lean)
    val lateral = abs(handZ - BodySize.SHOULDER_HALF)
    val ankle = stance.ankle
    fun barAt(ahead: Float): V3 {
        val x = barX + ahead - basis.u.x * HINGE_SPINE
        val dx = x - ankle.x
        val dz = ankle.z - BodySize.HIP_HALF
        val y = ankle.y + sqrt((legReach * legReach - dx * dx - dz * dz).coerceAtLeast(0.01f))
        return v(barX, y + basis.u.y * HINGE_SPINE - armReach(lateral, ahead, straightness = 0.985f))
    }
    val ahead = layOutClearing(0.4f, -0.3f, { a -> hingeTo(barAt(a), lean, a, handZ); stance.place(body) }) { clear(barAt(it)) }
    return barAt(ahead)
}

/** The top of a pull: standing tall, the weight on the front of the thighs; where it is and how far the shoulders are in front of it. */
internal class HingeTop(val bar: V3, val ahead: Float)

internal fun hingeTop(barX: Float, handZ: Float, stance: HingeStance, clear: BarClearance): HingeTop {
    val frame = FrameBuilder()
    val bar = frame.hingeWithSoftKnees(barX, stance, handZ, lean = -2f, legReach = STANDING_REACH, clear = clear)
    return HingeTop(bar, frame.body.shoulders().x - bar.x)
}

/** A good morning: bar on the upper back, knees soft, hinging until the trunk is near horizontal. */
internal fun goodMorning() = Motion.rep(Tempo.lowerFirst(), Camera(22f)) { p ->
    val lean = lerp(0f, 78f, p)
    val basis = Basis.UPRIGHT.pitch(lean)
    val ankleX = -0.02f
    val hipX = lerp(0.0f, -0.22f, p)
    val legReach = 0.84f
    val dx = hipX - ankleX
    val pelvis = v(hipX, BodySize.ANKLE + sqrt(legReach * legReach - dx * dx))
    body.torso(pelvis, basis, nod = -lean * 0.5f)
    body.standOn(ankleX, width = 0.28f, out = 8f)
    val bar = body.onChest(-0.13f, -0.06f)
    barbell(bar)
    for (side in Side.entries) body.arm(side, bar.withZ(side.sign * 0.44f), basis.dir(-0.7f, -1f, side.sign * 0.4f))
}

/**
 * A cable pull-through: facing away from a low pulley, the rope between the legs; hinge back,
 * then drive the hips forward to stand tall.
 */
internal fun pullThrough() = Motion.rep(Tempo.lowerFirst(), Camera(22f)) { p ->
    val lean = lerp(2f, 70f, p)
    val basis = Basis.UPRIGHT.pitch(lean)
    val ankleX = 0f
    val hipX = lerp(0.02f, -0.2f, p)
    val legReach = lerp(0.835f, 0.78f, p)
    val dx = hipX - ankleX
    body.torso(v(hipX, BodySize.ANKLE + sqrt(legReach * legReach - dx * dx)), basis, nod = -lean * 0.4f)
    body.standOn(ankleX, width = 0.46f, out = 15f, pole = v(1f, 0.1f, 0.45f))
    // Nearly straight arms, the hands together on the rope: in front of the groin when standing, drawn
    // back through the legs (behind the knees, between the thighs) at the bottom of the hinge.
    val pulley = v(-0.95f, 0.2f)
    val back = rad(lerp(-12f, 26f, p))
    val inward = BodySize.SHOULDER_HALF - 0.035f
    val arm = (BodySize.UPPER_ARM + BodySize.FOREARM) * 0.975f
    val reach = sqrt(arm * arm - inward * inward)
    for (side in Side.entries) {
        val s = body.shoulder(side)
        body.arm(side, (s + v(-sin(back), -cos(back), 0f) * reach).withZ(side.sign * 0.035f), v(-0.2f, 0f, side.sign * 1f))
    }
    val hands = (body.handOf(Side.NEAR) + body.handOf(Side.FAR)) * 0.5f
    cable(pulley, hands)
    add(Rod(v(-0.95f, 0f), v(-0.95f, 1.9f), 0.05f, Ink.FRAME, fit = false, bias = -0.5f))
}

/**
 * A two-hand kettlebell swing: hike the bell back between the legs with a flat back, then snap
 * the hips forward so it floats to chest height on straight arms.
 */
internal fun kettlebellSwing() = Motion.rep(Track.rep(go = 0.55f, hold = 0.12f, back = 0.6f, rest = 0.1f, goEase = Ease.OUT, backEase = Ease.IN), Camera(22f)) { p ->
    val lean = lerp(55f, -3f, p)
    val basis = Basis.UPRIGHT.pitch(lean)
    body.torso(v(lerp(-0.24f, 0.01f, p), lerp(0.79f, 0.915f, p)), basis, nod = -lean * 0.5f)
    body.standOn(0f, width = 0.42f, out = 14f, pole = v(1f, 0.1f, 0.35f))
    val swing = lerp(-28f, 92f, p)
    val dir = dirXY(swing - 90f)
    val grip = body.shoulders() + dir * 0.56f
    val elbows = dirXY(swing + 180f)
    for (side in Side.entries) body.arm(side, grip.withZ(side.sign * 0.045f), elbows + V3.Z * (side.sign * 0.3f))
    kettlebell(grip, down = dir)
}

/** Lunge set-ups. */
internal enum class Lunge {
    /** Step forward into the lunge and push back to standing. */
    FORWARD,

    /** Split squat: feet stay in a split stance, the body goes straight down. */
    SPLIT,

    /** Rear foot on a bench behind. */
    BULGARIAN,
}

/**
 * A lunge's long step, ankle to ankle; how far the front ankle is ahead of the hips at the bottom (front
 * shin about vertical) and the hip height there: both knees near 90°, the back knee under the hips.
 */
internal const val LONG_LUNGE_STRIDE = 0.91f
internal const val LONG_LUNGE_SHIN = 0.39f
internal const val LONG_LUNGE_HIPS = 0.54f

/** The highest the hip joints at x = [x] can be while that leg still reaches [ankle] (on its side). */
internal fun hipHeightWithin(x: Float, ankle: V3, reach: Float = 0.852f): Float {
    val dx = x - ankle.x
    val dz = abs(ankle.z) - BodySize.HIP_HALF
    return ankle.y + sqrt((reach * reach - dx * dx - dz * dz).coerceAtLeast(0f))
}

/**
 * Lunges and split squats: the front (near) knee bends to about 90° while the rear knee drops
 * towards the floor, trunk upright. [grip] sets the load: dumbbells at the sides, a bar on the back
 * (SMITH adds the rails), or hands on the hips.
 */
internal fun lunge(kind: Lunge, grip: Grip) = Motion.rep(
    if (kind == Lunge.FORWARD) Track.rep(go = 1.3f, hold = 0.2f, back = 1.1f, rest = 0.4f) else Tempo.lowerFirst(),
    Camera(24f),
) { p ->
    val front: Float
    val pelvis: V3
    when (kind) {
        Lunge.FORWARD -> {
            // A long step: at the bottom both knees bend about 90°, the back knee under the hips a
            // hand's width off the floor. The hips go no higher than both feet can reach.
            val step = Ease.IN_OUT.apply((p / 0.5f).coerceIn(0f, 1f))
            val lift = lerp(0f, 55f, Ease.IN_OUT.apply(((p - 0.1f) / 0.8f).coerceIn(0f, 1f)))
            val floor = 0.08f * sin(PI.toFloat() * step)
            front = lerp(0.02f, LONG_LUNGE_STRIDE, step)
            val x = lerp(0f, LONG_LUNGE_STRIDE - LONG_LUNGE_SHIN, Ease.IN_OUT.apply((p / 0.9f).coerceIn(0f, 1f)))
            val y = lerp(BodySize.STAND, LONG_LUNGE_HIPS, Ease.IN_OUT.apply(((p - 0.1f) / 0.9f).coerceIn(0f, 1f)))
            val reach = minOf(hipHeightWithin(x, liftedAnkle(0f, 0f, lift).withZ(-0.11f)), hipHeightWithin(x, v(front, BodySize.ANKLE + floor, 0.11f)))
            pelvis = v(x, minOf(y, reach))
            body.torso(pelvis, Basis.UPRIGHT.pitch(4f))
            body.stand(Side.NEAR, front, z = 0.11f, floor = floor)
            body.stand(Side.FAR, 0f, z = -0.11f, lift = lift, pole = v(0.4f, -1f, 0f))
        }
        Lunge.SPLIT -> {
            front = 0.3f
            pelvis = v(-0.03f, lerp(0.83f, 0.47f, p))
            body.torso(pelvis, Basis.UPRIGHT.pitch(4f))
            body.stand(Side.NEAR, front, z = 0.11f)
            body.stand(Side.FAR, -0.38f, z = -0.11f, lift = lerp(42f, 58f, p), pole = v(0.4f, -1f, 0f))
        }
        Lunge.BULGARIAN -> {
            front = 0.3f
            pelvis = v(-0.05f, lerp(0.84f, 0.5f, p))
            body.torso(pelvis, Basis.UPRIGHT.pitch(lerp(4f, 12f, p)))
            body.stand(Side.NEAR, front, z = 0.11f)
            body.leg(Side.FAR, v(-0.55f, Kit.BENCH_TOP + 0.06f, -0.1f), v(0.3f, -1f, 0f), Foot(dirXY(192f), dirXY(282f)))
            flatBench(-1.3f, -0.45f)
        }
    }
    when (grip) {
        Grip.DUMBBELLS -> for (side in Side.entries) {
            body.hang(side, forward = 0f, out = 8f)
            dumbbell(body.handOf(side), axis = V3.X)
        }
        Grip.BARBELL, Grip.SMITH -> {
            val bar = body.onChest(-0.13f, -0.06f)
            barbell(bar)
            for (side in Side.entries) body.arm(side, bar.withZ(side.sign * 0.44f), body.chest.dir(-0.7f, -1f, side.sign * 0.4f))
            if (grip == Grip.SMITH) smithRails(bar.x, 2.1f)
        }
        else -> for (side in Side.entries) body.arm(side, body.onHips(0.02f, 0.12f, side.sign * 0.2f), v(-0.6f, 0f, side.sign * 1f))
    }
}

/**
 * Dumbbell step-up: the near foot on a box drives the body up until standing on it, the far foot
 * following onto the box beside it; then back down, the far foot first.
 */
internal fun stepUp() = Motion.rep(Track.rep(go = 1.1f, hold = 0.25f, back = 1.1f, rest = 0.35f), Camera(24f)) { p ->
    val boxTop = 0.45f
    box(v(0.1f, 0f, -0.3f), v(0.56f, boxTop, 0.3f), Ink.PAD, bias = -0.2f)
    val pelvis = v(lerp(-0.08f, 0.27f, Ease.IN_OUT.apply(p)), lerp(0.85f, boxTop + 0.88f, Ease.IN_OUT.apply(((p - 0.1f) / 0.9f).coerceIn(0f, 1f))))
    body.torso(pelvis, Basis.UPRIGHT.pitch(lerp(16f, 3f, p)))
    body.stand(Side.NEAR, 0.3f, z = 0.11f, floor = boxTop)
    // The far foot pushes off and trails low behind the hip, the leg nearly straight, while the
    // near leg lifts the body (far enough back for the toes to stay clear of the edge of the box);
    // once the body is high enough it swings forward, knee leading, and lands flat beside the near one.
    val floorAnkle = v(-0.2f, BodySize.ANKLE, -0.11f)
    val boxAnkle = v(0.3f, boxTop + BodySize.ANKLE, -0.11f)
    val carried = v(pelvis.x - 0.35f, pelvis.y - 0.76f, -0.11f)
    val off = Ease.IN_OUT.apply(((p - 0.15f) / 0.3f).coerceIn(0f, 1f))
    val swing = ((p - 0.78f) / 0.17f).coerceIn(0f, 1f)
    val ankle = lerp(lerp(floorAnkle, carried, off), boxAnkle, Ease.IN_OUT.apply(swing)) + V3.Y * (0.06f * sin(PI.toFloat() * swing))
    body.leg(Side.FAR, ankle, v(1f, 0.2f, 0f), Foot.flat(Side.FAR, 0f))
    // In the air the toes tip down as far as the shin leans forward over them, keeping the ankle
    // within its range; flat again before the foot lands.
    val far = body.legOf(Side.FAR)
    val pitch = (45f - angleXY(far.knee - far.ankle)).coerceAtLeast(0f)
    if (pitch > 0f) body.leg(Side.FAR, ankle, v(1f, 0.2f, 0f), Foot(dirXY(-pitch), dirXY(90f - pitch)))
    for (side in Side.entries) {
        body.hang(side, forward = 2f, out = 8f)
        dumbbell(body.handOf(side), axis = V3.X)
    }
}

/** Wall sit: back flat against a wall, thighs level, breathing while holding. */
internal fun wallSit() = Motion.cycle(3.2f, camera = Camera(24f)) { phase ->
    val breath = sin(phase * 2 * PI.toFloat())
    box(v(-0.48f, 0f, -0.6f), v(-0.36f, 1.9f, 0.6f), Ink.FRAME, fit = false, bias = -0.6f)
    body.torso(v(-0.23f, 0.505f), bend = -1.5f * breath, shrug = 0.006f * breath)
    for (side in Side.entries) body.leg(side, v(0.2f, BodySize.ANKLE, side.sign * 0.13f), v(1f, 0.2f, 0f), Foot.flat(side, 6f))
    // Hands off the thighs: the arms hang by the sides, clear of the legs.
    for (side in Side.entries) body.hang(side, forward = 0f, out = 14f)
}
