package app.padmapper

import android.os.Handler
import android.os.Looper
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import kotlin.math.hypot
import kotlin.math.max

/** Traduz botões/eixos do controle em toques usando o perfil ativo. */
class InputEngine(private val touch: TouchEngine, private val screen: () -> IntArray) {
    companion object {
        const val ID_STICK = 1000      // + side
        const val ID_CAM = 1010        // + side*2 + flip
        const val ID_DPAD = 1020
        const val ID_AXB = 1030        // + side*4 + dir
        const val TURBO_TAP_MS = 40L
        const val CAM_TICK = 16L
        const val CAM_SPEED = 1.1f     // alturas de tela por segundo com o analógico no máximo
        private val DPAD = intArrayOf(
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN,
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT
        )
    }

    private class Cam {
        var cfg: StickCfg? = null
        var active = false
        var flip = 0
        var px = 0f
        var py = 0f
        var vx = 0f
        var vy = 0f
        var m = 0f
    }

    private val h = Handler(Looper.getMainLooper())
    var cfg = DeviceCfg()

    private var byKey: Map<Int, Btn> = emptyMap()
    var profile: Profile? = null
        set(v) {
            releaseAll()
            field = v
            byKey = v?.buttons?.associateBy { it.key } ?: emptyMap()
        }

    private val held = HashSet<Int>()
    private val axisPressed = HashSet<Int>()   // teclas virtuais geradas por eixos (gatilho/hat)
    private val toggled = HashSet<Int>()
    private val turbo = HashMap<Int, Runnable>()
    private var dpadMask = 0
    private val cams = arrayOf(Cam(), Cam())
    private var ticking = false

    val active: Boolean get() = profile != null

    // ---------- botões ----------
    private fun portrait(): Boolean { val s = screen(); return s[1] > s[0] }

    fun key(code: Int, pressed: Boolean): Boolean {
        val p = profile ?: return false
        val dp = p.dpad
        if (dp != null && code in DPAD) {
            val bit = 1 shl DPAD.indexOf(code)
            val next = if (pressed) dpadMask or bit else dpadMask and bit.inv()
            if (next == dpadMask) return true
            if (pressed && portrait()) return false
            dpadMask = next
            updateDpad(dp)
            return true
        }
        val b = byKey[code] ?: return false
        if (pressed) {
            if (code in held) return true          // repetição automática: já tratado
            if (portrait()) return false           // perfis assumem paisagem; em retrato o jogo recebe a tecla
            held.add(code)
            press(b)
            return true
        }
        // Soltar só é consumido se o pressionar foi consumido; senão o jogo ficaria com tecla "presa".
        if (!held.remove(code)) return false
        release(b)
        return true
    }

    /** Tecla virtual vinda de eixo: só solta o que ela mesma apertou (não interfere em teclas reais). */
    private fun virtualKey(code: Int, on: Boolean) {
        if (on) {
            if (code !in held && key(code, true)) axisPressed.add(code)
        } else if (axisPressed.remove(code)) {
            key(code, false)
        }
    }

    private fun press(b: Btn) {
        val s = screen()
        val x = b.x * s[0]
        val y = b.y * s[1]
        when (b.mode) {
            Mode.HOLD -> touch.down(b.key, x, y)
            Mode.TOGGLE -> if (toggled.remove(b.key)) touch.up(b.key) else { toggled.add(b.key); touch.down(b.key, x, y) }
            Mode.TURBO -> {
                val r = object : Runnable {
                    override fun run() {
                        val sc = screen()
                        touch.tap(b.key, b.x * sc[0], b.y * sc[1])
                        h.postDelayed(this, max(b.turboMs.toLong(), TURBO_TAP_MS + 20))
                    }
                }
                turbo[b.key] = r
                r.run()
            }
        }
    }

    private fun release(b: Btn) {
        when (b.mode) {
            Mode.HOLD -> touch.up(b.key)
            Mode.TOGGLE -> Unit
            Mode.TURBO -> turbo.remove(b.key)?.let { h.removeCallbacks(it) }
        }
    }

    // ---------- eixos ----------
    private fun rng(d: InputDevice?, axis: Int) = d?.getMotionRange(axis, InputDevice.SOURCE_JOYSTICK) != null

    fun axes(ev: MotionEvent) {
        val p = profile ?: return
        val d = ev.device
        val hasLT = rng(d, MotionEvent.AXIS_LTRIGGER) || rng(d, MotionEvent.AXIS_BRAKE)
        val hasZ = rng(d, MotionEvent.AXIS_Z)
        val rightOnZ = hasZ && (hasLT || !rng(d, MotionEvent.AXIS_RX))
        val rxA = if (rightOnZ) MotionEvent.AXIS_Z else MotionEvent.AXIS_RX
        val ryA = if (rightOnZ) MotionEvent.AXIS_RZ else MotionEvent.AXIS_RY

        // Gatilhos analógicos viram L2/R2 digitais (com histerese) — só se o controle realmente tem eixos de gatilho.
        if (hasLT || (hasZ && !rightOnZ)) {
            val lt: Float
            val rt: Float
            if (hasLT) {
                lt = max(ev.getAxisValue(MotionEvent.AXIS_LTRIGGER), ev.getAxisValue(MotionEvent.AXIS_BRAKE))
                rt = max(ev.getAxisValue(MotionEvent.AXIS_RTRIGGER), ev.getAxisValue(MotionEvent.AXIS_GAS))
            } else {
                lt = ev.getAxisValue(MotionEvent.AXIS_Z)
                rt = ev.getAxisValue(MotionEvent.AXIS_RZ)
            }
            trigger(KeyEvent.KEYCODE_BUTTON_L2, lt)
            trigger(KeyEvent.KEYCODE_BUTTON_R2, rt)
        }

        // D-pad analógico (hat) vira setas — só se o controle tem hat.
        if (rng(d, MotionEvent.AXIS_HAT_X)) {
            val hx = ev.getAxisValue(MotionEvent.AXIS_HAT_X)
            val hy = ev.getAxisValue(MotionEvent.AXIS_HAT_Y)
            virtualKey(KeyEvent.KEYCODE_DPAD_LEFT, hx < -0.5f)
            virtualKey(KeyEvent.KEYCODE_DPAD_RIGHT, hx > 0.5f)
            virtualKey(KeyEvent.KEYCODE_DPAD_UP, hy < -0.5f)
            virtualKey(KeyEvent.KEYCODE_DPAD_DOWN, hy > 0.5f)
        }

        val lx = ev.getAxisValue(MotionEvent.AXIS_X)
        val ly = ev.getAxisValue(MotionEvent.AXIS_Y)
        val rx = ev.getAxisValue(rxA)
        val ry = ev.getAxisValue(ryA)
        for (c in p.sticks) {
            if (c.side == Side.LEFT) applyStick(c, lx, ly) else applyStick(c, rx, ry)
        }
        for (a in p.axisBtns) {
            if (a.side == Side.LEFT) applyAxisBtns(a, lx, ly) else applyAxisBtns(a, rx, ry)
        }
    }

    private fun trigger(code: Int, v: Float) {
        val on = if (code in axisPressed) v > 0.35f else v > 0.55f
        virtualKey(code, on)
    }

    private fun applyStick(c: StickCfg, rawX: Float, rawY: Float) {
        val v = Geo.radial(rawX, rawY, cfg.deadzone)
        when (c.role) {
            Role.JOYSTICK -> {
                val id = ID_STICK + c.side.ordinal
                if (v.m == 0f) {
                    if (touch.isDown(id)) touch.up(id)
                } else {
                    val s = screen()
                    val cx = c.x * s[0]
                    val cy = c.y * s[1]
                    val rad = c.r * s[1] * c.sens.coerceIn(0.3f, 1.5f)
                    if (!touch.isDown(id)) touch.down(id, cx, cy)
                    touch.move(id, cx + v.x * v.m * rad, cy + v.y * v.m * rad)
                }
            }
            Role.CAMERA -> {
                val cam = cams[c.side.ordinal]
                cam.cfg = c; cam.vx = v.x; cam.vy = v.y; cam.m = v.m
                startTicking()
            }
        }
    }

    private fun applyAxisBtns(a: AxisBtns, rawX: Float, rawY: Float) {
        val base = ID_AXB + a.side.ordinal * 4
        val s = screen()
        fun set(dir: Int, pt: Pt?, on: Boolean) {
            if (pt == null) return
            val id = base + dir
            if (on && !touch.isDown(id)) touch.down(id, pt.x * s[0], pt.y * s[1])
            else if (!on && touch.isDown(id)) touch.up(id)
        }
        val v = Geo.radial(rawX, rawY, cfg.deadzone)
        val th = a.threshold
        set(0, a.left, v.m > 0f && v.x * v.m < -th)
        set(1, a.right, v.m > 0f && v.x * v.m > th)
        set(2, a.up, v.m > 0f && v.y * v.m < -th)
        set(3, a.down, v.m > 0f && v.y * v.m > th)
    }

    private fun updateDpad(d: DpadCfg) {
        val (vx, vy) = Geo.dpadVec(dpadMask)
        if (vx == 0f && vy == 0f) {
            if (touch.isDown(ID_DPAD)) touch.up(ID_DPAD)
            return
        }
        val s = screen()
        val cx = d.x * s[0]
        val cy = d.y * s[1]
        val rad = d.r * s[1]
        if (!touch.isDown(ID_DPAD)) touch.down(ID_DPAD, cx, cy)
        touch.move(ID_DPAD, cx + vx * rad, cy + vy * rad)
    }

    // ---------- câmera (analógico direito -> arrastar com recentralização automática) ----------
    private val tickRun = object : Runnable {
        override fun run() {
            ticking = tick()
            if (ticking) h.postDelayed(this, CAM_TICK)
        }
    }

    private fun startTicking() {
        if (!ticking) { ticking = true; h.post(tickRun) }
    }

    private fun tick(): Boolean {
        val s = screen()
        val w = s[0].toFloat()
        val hh = s[1].toFloat()
        var keep = false
        for (i in cams.indices) {
            val c = cams[i]
            val cfg = c.cfg ?: continue
            val id = ID_CAM + i * 2 + c.flip
            if (c.m == 0f) {
                if (c.active) { touch.up(id); c.active = false }
                continue
            }
            keep = true
            val cx = cfg.x * w
            val cy = cfg.y * hh
            val rad = cfg.r * hh
            if (!c.active) {
                c.active = true; c.px = cx; c.py = cy
                touch.down(id, cx, cy)
            } else {
                val step = cfg.sens.coerceIn(0.3f, 2.5f) * hh * CAM_SPEED * (CAM_TICK / 1000f)
                c.px += c.vx * c.m * step
                c.py += c.vy * c.m * step
                if (hypot(c.px - cx, c.py - cy) > rad) {
                    touch.up(id)               // levanta e recomeça do centro no próximo quadro
                    c.flip = c.flip xor 1
                    c.active = false
                } else {
                    touch.move(id, c.px, c.py)
                }
            }
        }
        return keep
    }

    fun releaseAll() {
        turbo.values.forEach { h.removeCallbacks(it) }
        turbo.clear()
        held.clear(); toggled.clear(); axisPressed.clear(); dpadMask = 0
        cams.forEach { it.active = false; it.m = 0f }
        touch.releaseAll()
    }
}
