package app.padmapper

import android.view.InputDevice
import android.view.MotionEvent

data class Pad(
    val id: Int, val name: String, val descriptor: String, val vendor: Int, val product: Int,
    val family: Family, val sticks: Boolean, val triggers: Boolean, val hat: Boolean
)

object Controllers {
    fun isPad(d: InputDevice?): Boolean {
        if (d == null || d.isVirtual) return false
        val s = d.sources
        return (s and InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD ||
            (s and InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK
    }

    private fun has(d: InputDevice, axis: Int) = d.getMotionRange(axis, InputDevice.SOURCE_JOYSTICK) != null

    fun familyOf(vendor: Int, name: String): Family {
        val n = name.lowercase()
        return when {
            vendor == 0x054c || "dualsense" in n || "dualshock" in n || "playstation" in n ||
                n.startsWith("wireless controller") || "ps4" in n || "ps5" in n -> Family.PLAYSTATION
            vendor == 0x057e || "nintendo" in n || "switch" in n || "joy-con" in n -> Family.NINTENDO
            vendor == 0x045e || "xbox" in n || "x-box" in n -> Family.XBOX
            else -> Family.GENERIC
        }
    }

    fun describe(d: InputDevice): Pad = Pad(
        id = d.id, name = d.name, descriptor = d.descriptor, vendor = d.vendorId, product = d.productId,
        family = familyOf(d.vendorId, d.name),
        sticks = has(d, MotionEvent.AXIS_X) && has(d, MotionEvent.AXIS_Y),
        triggers = has(d, MotionEvent.AXIS_LTRIGGER) || has(d, MotionEvent.AXIS_BRAKE) || has(d, MotionEvent.AXIS_Z),
        hat = has(d, MotionEvent.AXIS_HAT_X)
    )

    fun all(): List<Pad> = InputDevice.getDeviceIds().toList().mapNotNull { InputDevice.getDevice(it) }
        .filter { isPad(it) }.map { describe(it) }
}
