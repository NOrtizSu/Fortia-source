package com.enjoyyourtime.globalfitness.ui.training.motion

/**
 * Animations of the everyday gym exercises added after 1.13, in catalog order (joined into
 * [MotionCatalog]): the patterns of MotionTypicalUpper and MotionTypicalLower, or existing patterns
 * with their parameters.
 */
internal val typicalMotions: Map<String, () -> Motion> = mapOf(
    // Chest, back, shoulders and arms [gym-upper]
    "machine_decline_chest_press" to { machineDeclineChestPress() },
    "wide_push_up" to { widePushUp() },
    "behind_neck_lat_pulldown" to { behindNeckLatPulldown() },
    "wide_grip_seated_cable_row" to { wideGripSeatedCableRow() },
    "dumbbell_bent_over_row" to { dumbbellBentOverRow() },
    "reverse_grip_barbell_row" to { reverseGripBarbellRow() },
    "wide_grip_pull_up" to { wideGripPullUp() },
    "iso_lateral_row" to { isoLateralRow() },
    "iso_lateral_lat_pulldown" to { isoLateralLatPulldown() },
    "behind_neck_press" to { behindNeckPress() },
    "barbell_front_raise" to { barbellFrontRaise() },
    "plate_front_raise" to { plateFrontRaise() },
    "cable_front_raise" to { cableFrontRaise() },
    "dumbbell_upright_row" to { dumbbellUprightRow() },
    "cable_external_rotation" to { cableExternalRotation() },
    "side_lying_external_rotation" to { sideLyingExternalRotation() },
    "high_cable_curl" to { highCableCurl() },
    "reverse_grip_triceps_pushdown" to { reverseGripTricepsPushdown() },
    "ez_bar_overhead_triceps_extension" to { ezBarOverheadTricepsExtension() },
    "cable_triceps_kickback" to { cableTricepsKickback() },

    // Legs, glutes, core and grip [gym-lower]
    "single_leg_press" to { singleLegPress() },
    "v_squat_machine" to { vSquat() },
    "dumbbell_squat" to { dumbbellSquat() },
    "dumbbell_split_squat" to { lunge(Lunge.SPLIT, Grip.DUMBBELLS) },
    "barbell_reverse_lunge" to { barbellReverseLunge() },
    "dumbbell_deadlift" to { dumbbellDeadlift() },
    "dumbbell_hip_thrust" to { dumbbellHipThrust() },
    "captains_chair_leg_raise" to { captainsChairLegRaise() },
    "bench_knee_tuck" to { benchKneeTuck() },
    "oblique_crunch" to { obliqueCrunch() },
    "roman_chair_side_bend" to { romanChairSideBend() },
    "reverse_plank" to { reversePlank() },
    "stomach_vacuum" to { stomachVacuum() },
    "wrist_roller" to { wristRoller() },
    "hand_gripper" to { handGripper() },

)
