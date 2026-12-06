package com.arise.rcn1.mapping

import kotlinx.serialization.Serializable

/** Physical analog inputs of the RC-N1 (order matches RcN1Protocol.parseChannels). */
enum class AxisId(val label: String, val short: String) {
    LX("Left stick X", "LX"),
    LY("Left stick Y", "LY"),
    RX("Right stick X", "RX"),
    RY("Right stick Y", "RY"),
    DIAL("Gimbal dial", "DIAL"),
}

/** Gamepad outputs (Android / Xbox layout). Y axes here are "up = positive". */
enum class PadAxis(val label: String) {
    LS_X("Left stick X"), LS_Y("Left stick Y"),
    RS_X("Right stick X"), RS_Y("Right stick Y"),
    L2("L2 trigger"), R2("R2 trigger"),
    DPAD_X("D-pad X"), DPAD_Y("D-pad Y"),
}

enum class PadButton(val label: String, val linuxCode: Int) {
    A("A", 304), B("B", 305), X("X", 307), Y("Y", 308),
    L1("L1", 310), R1("R1", 311), L2("L2", 312), R2("R2", 313),
    SELECT("Select", 314), START("Start", 315), MODE("Mode", 316),
    THUMBL("L3", 317), THUMBR("R3", 318),
    DPAD_UP("D-pad ↑", -1), DPAD_DOWN("D-pad ↓", -1), DPAD_LEFT("D-pad ←", -1), DPAD_RIGHT("D-pad →", -1),
}

enum class AxisPart(val label: String) { FULL("Full range"), POSITIVE("Positive half"), NEGATIVE("Negative half") }

enum class OutputMode(val label: String) {
    GAMEPAD_ROOT("Virtual gamepad (root)"),
    TOUCH("Touch mapping (accessibility)"),
    NONE("Test only"),
}

@Serializable
data class AxisTuning(
    val deadzone: Float = 0.08f,
    val sensitivity: Float = 1.0f,   // output gain
    val curve: Float = 1.0f,         // response exponent (1 = linear, 2 = fine control near center)
    val invert: Boolean = false,
)

@Serializable
data class AxisBinding(val source: AxisId, val part: AxisPart = AxisPart.FULL, val target: PadAxis)

/** [source] is a physical button id (from the hardware button map) or a virtual id such as "LX+". */
@Serializable
data class ButtonBinding(val source: String, val target: PadButton)

enum class TouchKind(val label: String) { BUTTON("Tap / hold"), JOYSTICK("Virtual joystick"), LOOK("Camera drag area") }

/**
 * A touch control placed on top of a game. Positions are fractions of the screen,
 * [radius] is a fraction of the smaller screen dimension.
 * [source]: button id for BUTTON, "L" or "R" (stick) for JOYSTICK / LOOK.
 */
@Serializable
data class TouchControl(
    val id: String,
    val kind: TouchKind,
    val x: Float,
    val y: Float,
    val radius: Float = 0.08f,
    val source: String,
    val lookSpeed: Float = 1.0f,
)

@Serializable
data class Profile(
    val id: String,
    val name: String,
    val packageName: String? = null,
    val output: OutputMode = OutputMode.GAMEPAD_ROOT,
    val tuning: Map<AxisId, AxisTuning> = AxisId.entries.associateWith { AxisTuning() },
    val axisBindings: List<AxisBinding> = emptyList(),
    val buttonBindings: List<ButtonBinding> = emptyList(),
    val touch: List<TouchControl> = emptyList(),
    val virtualThreshold: Float = 0.55f,
) {
    fun tuningFor(a: AxisId) = tuning[a] ?: AxisTuning()
}

// ---------------------------------------------------------------- hardware configuration

/** One bit-test against a reply payload: (payload[offset] & mask) == value. */
@Serializable
data class BitCondition(val cmdId: Int, val offset: Int, val mask: Int, val value: Int)

@Serializable
data class ButtonRule(
    val id: String,
    val label: String,
    val conditions: List<BitCondition>,
    val verified: Boolean = false,
)

@Serializable
data class AxisCalibration(val min: Int = 364, val center: Int = 1024, val max: Int = 1684)

@Serializable
data class HardwareConfig(
    val buttons: List<ButtonRule> = Defaults.communityButtons(),
    val calibration: Map<AxisId, AxisCalibration> = AxisId.entries.associateWith { AxisCalibration() },
    val autoReconnect: Boolean = true,
    val pollStateEvery: Int = 2,
    val touchFrameMs: Int = 20,
    val activeProfileId: String = "gta_sa",
    val autoSwitchByApp: Boolean = true,
    val lastSender: Int = 0x0a,
) {
    fun cal(a: AxisId) = calibration[a] ?: AxisCalibration()
}

/** Virtual button ids generated from analog inputs crossing the profile threshold. */
object VirtualButtons {
    fun all(): List<String> = AxisId.entries.flatMap { listOf("${it.short}+", "${it.short}-") }
    fun label(id: String): String {
        val axis = AxisId.entries.firstOrNull { id.startsWith(it.short) && id.length == it.short.length + 1 } ?: return id
        val pos = id.endsWith("+")
        return when (axis) {
            AxisId.LX, AxisId.RX -> "${axis.short.first()} stick ${if (pos) "right" else "left"}"
            AxisId.LY, AxisId.RY -> "${axis.short.first()} stick ${if (pos) "up" else "down"}"
            AxisId.DIAL -> "Dial ${if (pos) "right" else "left"}"
        }
    }
}
