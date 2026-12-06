package com.arise.rcn1.mapping

import com.arise.rcn1.rc.RcN1Protocol

object Defaults {
    private const val S = RcN1Protocol.CMD_GET_STATE

    /**
     * Button bit positions in the 06/27 reply as published by usatenko/DjiMini2RCasJoystick
     * (RC-N1 = "DJI Mini 2 RC"). They are NOT verified for every firmware: the app marks
     * them as unverified until you confirm or re-learn them in "Learn buttons".
     * Offsets are payload offsets (packet offset - 11).
     */
    fun communityButtons(): List<ButtonRule> = listOf(
        ButtonRule("b1", "Button 1", listOf(BitCondition(S, 17, 0x10, 0x10), BitCondition(S, 18, 0x60, 0x60))),
        ButtonRule("b2", "Button 2", listOf(BitCondition(S, 17, 0x10, 0x10), BitCondition(S, 18, 0x80, 0x80))),
        ButtonRule("b3", "Button 3", listOf(BitCondition(S, 17, 0x10, 0x10), BitCondition(S, 18, 0x04, 0x04))),
        ButtonRule("b4", "Button 4", listOf(BitCondition(S, 17, 0x10, 0x10), BitCondition(S, 18, 0x02, 0x02))),
        ButtonRule("sw_up", "Switch / dial A", listOf(BitCondition(S, 16, 0xFF, 0x00), BitCondition(S, 17, 0xFF, 0x00))),
        ButtonRule("sw_down", "Switch / dial B", listOf(BitCondition(S, 17, 0x20, 0x20))),
    )

    private fun sticks() = listOf(
        AxisBinding(AxisId.LX, AxisPart.FULL, PadAxis.LS_X),
        AxisBinding(AxisId.LY, AxisPart.FULL, PadAxis.LS_Y),
        AxisBinding(AxisId.RX, AxisPart.FULL, PadAxis.RS_X),
        AxisBinding(AxisId.RY, AxisPart.FULL, PadAxis.RS_Y),
    )

    fun profiles(): List<Profile> = listOf(
        Profile(
            id = "gta_sa", name = "GTA San Andreas", packageName = "com.rockstargames.gtasa",
            axisBindings = sticks(),
            buttonBindings = listOf(
                ButtonBinding("b1", PadButton.A),   // sprint / accelerate
                ButtonBinding("b2", PadButton.B),   // attack / brake
                ButtonBinding("b3", PadButton.Y),   // enter / exit vehicle
                ButtonBinding("b4", PadButton.X),   // jump / handbrake
                ButtonBinding("DIAL+", PadButton.R1),
                ButtonBinding("DIAL-", PadButton.L1),
                ButtonBinding("sw_up", PadButton.START),
                ButtonBinding("sw_down", PadButton.SELECT),
            ),
            touch = listOf(
                TouchControl("t1", TouchKind.JOYSTICK, 0.14f, 0.72f, 0.12f, "L"),
                TouchControl("t2", TouchKind.LOOK, 0.62f, 0.45f, 0.18f, "R", 1.0f),
                TouchControl("t3", TouchKind.BUTTON, 0.90f, 0.78f, 0.06f, "b1"),
                TouchControl("t4", TouchKind.BUTTON, 0.80f, 0.86f, 0.06f, "b2"),
                TouchControl("t5", TouchKind.BUTTON, 0.92f, 0.55f, 0.06f, "b3"),
                TouchControl("t6", TouchKind.BUTTON, 0.80f, 0.66f, 0.06f, "b4"),
            ),
        ),
        Profile(
            id = "racing", name = "Racing",
            axisBindings = listOf(
                AxisBinding(AxisId.LX, AxisPart.FULL, PadAxis.LS_X),       // steering
                AxisBinding(AxisId.RY, AxisPart.POSITIVE, PadAxis.R2),     // right stick up = throttle
                AxisBinding(AxisId.RY, AxisPart.NEGATIVE, PadAxis.L2),     // right stick down = brake
                AxisBinding(AxisId.RX, AxisPart.FULL, PadAxis.RS_X),       // look
            ),
            tuning = AxisId.entries.associateWith {
                if (it == AxisId.LX) AxisTuning(deadzone = 0.04f, curve = 1.6f) else AxisTuning(deadzone = 0.05f)
            },
            buttonBindings = listOf(
                ButtonBinding("b1", PadButton.A),
                ButtonBinding("b2", PadButton.B),   // handbrake
                ButtonBinding("b3", PadButton.Y),   // camera
                ButtonBinding("b4", PadButton.X),   // nitro
                ButtonBinding("DIAL+", PadButton.R1),
                ButtonBinding("DIAL-", PadButton.L1),
                ButtonBinding("sw_up", PadButton.START),
            ),
            touch = listOf(
                TouchControl("t1", TouchKind.BUTTON, 0.10f, 0.78f, 0.07f, "LX-"),
                TouchControl("t2", TouchKind.BUTTON, 0.24f, 0.78f, 0.07f, "LX+"),
                TouchControl("t3", TouchKind.BUTTON, 0.90f, 0.75f, 0.08f, "RY+"),
                TouchControl("t4", TouchKind.BUTTON, 0.76f, 0.80f, 0.07f, "RY-"),
                TouchControl("t5", TouchKind.BUTTON, 0.90f, 0.50f, 0.06f, "b4"),
            ),
        ),
        Profile(
            id = "fps", name = "FPS",
            axisBindings = sticks(),
            tuning = AxisId.entries.associateWith {
                if (it == AxisId.RX || it == AxisId.RY) AxisTuning(deadzone = 0.06f, sensitivity = 1.1f, curve = 1.8f)
                else AxisTuning()
            },
            buttonBindings = listOf(
                ButtonBinding("b1", PadButton.A),     // jump
                ButtonBinding("b2", PadButton.B),     // crouch
                ButtonBinding("b3", PadButton.X),     // reload
                ButtonBinding("b4", PadButton.Y),     // switch weapon
                ButtonBinding("DIAL+", PadButton.R2), // fire
                ButtonBinding("DIAL-", PadButton.L2), // aim
                ButtonBinding("sw_up", PadButton.START),
            ),
            touch = listOf(
                TouchControl("t1", TouchKind.JOYSTICK, 0.14f, 0.70f, 0.12f, "L"),
                TouchControl("t2", TouchKind.LOOK, 0.62f, 0.40f, 0.20f, "R", 1.2f),
                TouchControl("t3", TouchKind.BUTTON, 0.88f, 0.62f, 0.07f, "DIAL+"),
                TouchControl("t4", TouchKind.BUTTON, 0.94f, 0.82f, 0.05f, "b1"),
                TouchControl("t5", TouchKind.BUTTON, 0.84f, 0.88f, 0.05f, "b2"),
                TouchControl("t6", TouchKind.BUTTON, 0.74f, 0.88f, 0.05f, "b3"),
                TouchControl("t7", TouchKind.BUTTON, 0.08f, 0.40f, 0.05f, "DIAL-"),
            ),
        ),
    )
}
