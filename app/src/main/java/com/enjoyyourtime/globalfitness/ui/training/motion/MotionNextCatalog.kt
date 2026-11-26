package com.enjoyyourtime.globalfitness.ui.training.motion

/**
 * Animations of the gym exercises added after 1.11, in catalog order (joined into [MotionCatalog]):
 * the patterns of MotionNextCore, MotionNextLegs, MotionNextUpper and MotionNextPlyo, or existing
 * patterns with their parameters.
 */
internal val nextMotions: Map<String, () -> Motion> = mapOf(
    // Core [core]
    "ab_wheel_rollout" to { abWheelRollout() },
    "plank_shoulder_tap" to { plankShoulderTap() },
    "plank_up_down" to { plankUpDown() },
    "flutter_kicks" to { flutterKicks() },
    "scissor_kicks" to { scissorKicks() },
    "heel_taps" to { heelTaps() },
    "toe_touch_crunch" to { toeTouchCrunch() },
    "decline_sit_up" to { declineSitUp() },
    "side_plank_hip_dip" to { sidePlankHipDip() },
    "hanging_oblique_knee_raise" to { hangingObliqueKneeRaise() },
    "lying_windshield_wiper" to { lyingWindshieldWiper() },
    "cable_side_bend" to { cableSideBend() },

    // Glutes, hips and legs [legs]
    "clamshell" to { clamshell() },
    "fire_hydrant" to { fireHydrant() },
    "side_lying_leg_raise" to { sideLyingLegRaise() },
    "monster_walk" to { monsterWalk() },
    "frog_pump" to { frogPump() },
    "single_leg_hip_thrust" to { singleLegHipThrust() },
    "b_stance_hip_thrust" to { bStanceHipThrust() },
    "curtsy_lunge" to { curtsyLunge() },
    "glute_ham_raise" to { gluteHamRaise() },
    "slider_hamstring_curl" to { sliderHamstringCurl() },
    "box_squat" to { boxSquat() },
    "stiff_leg_deadlift" to { stiffLegDeadlift() },
    "step_down" to { stepDown() },

    // Upper body [upper]
    "spider_curl" to { spiderCurl() },
    "dumbbell_preacher_curl" to { dumbbellPreacherCurl() },
    "bayesian_cable_curl" to { bayesianCableCurl() },
    "drag_curl" to { dragCurl() },
    "cross_body_hammer_curl" to { crossBodyHammerCurl() },
    "tate_press" to { tatePress() },
    "dumbbell_skull_crusher" to { dumbbellSkullCrusher() },
    "single_arm_cable_pushdown" to { singleArmCablePushdown() },
    "decline_dumbbell_press" to { benchPress(Grip.DUMBBELLS, incline = -15f) },
    "dumbbell_squeeze_press" to { dumbbellSqueezePress() },
    "seal_row" to { sealRow() },
    "meadows_row" to { meadowsRow() },
    "single_arm_lat_pulldown" to { singleArmLatPulldown() },
    "z_press" to { zPress() },
    "prone_y_t_w_raise" to { proneYtwRaise() },
    "scapular_pull_up" to { scapularPullUp() },

    // Plyometrics and conditioning [plyo]
    "broad_jump" to { broadJump() },
    "lateral_bound" to { lateralBound() },
    "depth_jump" to { depthJump() },
    "star_jump" to { starJump() },
    "squat_thrust" to { squatThrust() },
    "jumping_lunge" to { jumpingLunge() },
    "inchworm" to { inchworm() },
    "burpee_pull_up" to { burpeePullUp() },
    "lateral_shuffle" to { lateralShuffle() },

)
