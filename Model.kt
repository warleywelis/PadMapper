package app.padmapper

import android.view.KeyEvent
import org.json.JSONArray
import org.json.JSONObject

enum class Mode { HOLD, TOGGLE, TURBO }
enum class Role { JOYSTICK, CAMERA }
enum class Side { LEFT, RIGHT }
enum class Genre { SHOOTER, MOBA, RACING, ACTION, SANDBOX, GENERIC }
enum class Family { XBOX, PLAYSTATION, NINTENDO, GENERIC }

/** Todas as coordenadas são frações (0..1) da tela atual em paisagem, assim o perfil serve para qualquer resolução. */
data class Pt(val x: Float, val y: Float)
data class Btn(val key: Int, val x: Float, val y: Float, val mode: Mode = Mode.HOLD, val turboMs: Int = 90)
data class StickCfg(val side: Side, val role: Role, val x: Float, val y: Float, val r: Float, val sens: Float = 1f)
data class AxisBtns(
    val side: Side,
    val left: Pt? = null, val right: Pt? = null, val up: Pt? = null, val down: Pt? = null,
    val threshold: Float = 0.5f
)
data class DpadCfg(val x: Float, val y: Float, val r: Float)
data class DeviceCfg(val deadzone: Float = 0.15f, val swapAB: Boolean = false, val swapXY: Boolean = false)

data class Profile(
    val pkg: String,
    val label: String,
    val genre: Genre,
    val buttons: List<Btn>,
    val sticks: List<StickCfg> = emptyList(),
    val axisBtns: List<AxisBtns> = emptyList(),
    val dpad: DpadCfg? = null,
    val auto: Boolean = true
) {
    /** Só pede os eventos analógicos (que o Android consome) se o perfil realmente precisa deles. */
    val needsMotion: Boolean
        get() = sticks.isNotEmpty() || axisBtns.isNotEmpty() || dpad != null || buttons.any { it.key in MOTION_KEYS }

    companion object {
        val MOTION_KEYS = setOf(
            KeyEvent.KEYCODE_BUTTON_L2, KeyEvent.KEYCODE_BUTTON_R2,
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN,
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT
        )
    }
}

// ---------- JSON ----------
private inline fun <reified T : Enum<T>> JSONObject.enumOr(key: String, def: T): T =
    try { enumValueOf<T>(optString(key)) } catch (_: Exception) { def }

private fun Pt.toJson() = JSONObject().put("x", x.toDouble()).put("y", y.toDouble())
private fun JSONObject.pt(key: String): Pt? =
    optJSONObject(key)?.let { Pt(it.optDouble("x", 0.5).toFloat(), it.optDouble("y", 0.5).toFloat()) }

fun Profile.toJson(): JSONObject {
    val o = JSONObject()
    o.put("pkg", pkg).put("label", label).put("genre", genre.name).put("auto", auto)
    val bs = JSONArray()
    buttons.forEach {
        bs.put(JSONObject().put("k", it.key).put("x", it.x.toDouble()).put("y", it.y.toDouble())
            .put("m", it.mode.name).put("t", it.turboMs))
    }
    o.put("buttons", bs)
    val ss = JSONArray()
    sticks.forEach {
        ss.put(JSONObject().put("s", it.side.name).put("role", it.role.name).put("x", it.x.toDouble())
            .put("y", it.y.toDouble()).put("r", it.r.toDouble()).put("sens", it.sens.toDouble()))
    }
    o.put("sticks", ss)
    val ab = JSONArray()
    axisBtns.forEach {
        val j = JSONObject().put("s", it.side.name).put("th", it.threshold.toDouble())
        it.left?.let { p -> j.put("l", p.toJson()) }
        it.right?.let { p -> j.put("r", p.toJson()) }
        it.up?.let { p -> j.put("u", p.toJson()) }
        it.down?.let { p -> j.put("d", p.toJson()) }
        ab.put(j)
    }
    o.put("axisBtns", ab)
    dpad?.let { o.put("dpad", JSONObject().put("x", it.x.toDouble()).put("y", it.y.toDouble()).put("r", it.r.toDouble())) }
    return o
}

fun profileFromJson(o: JSONObject): Profile {
    val buttons = ArrayList<Btn>()
    o.optJSONArray("buttons")?.let { a ->
        for (i in 0 until a.length()) {
            val j = a.getJSONObject(i)
            buttons.add(Btn(j.getInt("k"), j.optDouble("x", 0.5).toFloat(), j.optDouble("y", 0.5).toFloat(),
                j.enumOr("m", Mode.HOLD), j.optInt("t", 90)))
        }
    }
    val sticks = ArrayList<StickCfg>()
    o.optJSONArray("sticks")?.let { a ->
        for (i in 0 until a.length()) {
            val j = a.getJSONObject(i)
            sticks.add(StickCfg(j.enumOr("s", Side.LEFT), j.enumOr("role", Role.JOYSTICK),
                j.optDouble("x", 0.15).toFloat(), j.optDouble("y", 0.7).toFloat(),
                j.optDouble("r", 0.15).toFloat(), j.optDouble("sens", 1.0).toFloat()))
        }
    }
    val axisBtns = ArrayList<AxisBtns>()
    o.optJSONArray("axisBtns")?.let { a ->
        for (i in 0 until a.length()) {
            val j = a.getJSONObject(i)
            axisBtns.add(AxisBtns(j.enumOr("s", Side.LEFT), j.pt("l"), j.pt("r"), j.pt("u"), j.pt("d"),
                j.optDouble("th", 0.5).toFloat()))
        }
    }
    val dpad = o.optJSONObject("dpad")?.let {
        DpadCfg(it.optDouble("x", 0.15).toFloat(), it.optDouble("y", 0.7).toFloat(), it.optDouble("r", 0.15).toFloat())
    }
    return Profile(
        pkg = o.getString("pkg"), label = o.optString("label", o.getString("pkg")),
        genre = o.enumOr("genre", Genre.GENERIC), buttons = buttons, sticks = sticks,
        axisBtns = axisBtns, dpad = dpad, auto = o.optBoolean("auto", false)
    )
}
