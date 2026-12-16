package app.padmapper

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.abs
import kotlin.math.hypot

/** Botão flutuante sobre o jogo: toque = editar; segurar = pausar/retomar. Não precisa de permissão extra. */
class Bubble(private val svc: MapperService) {
    private val wm = svc.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private var view: TextView? = null
    private val h = Handler(Looper.getMainLooper())
    private val lp = WindowManager.LayoutParams(
        svc.dp(44), svc.dp(44), WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
        PixelFormat.TRANSLUCENT
    ).apply { gravity = Gravity.TOP or Gravity.START }

    fun show(paused: Boolean) {
        val v = view ?: makeView().also { view = it }
        v.alpha = if (paused) 0.35f else 0.75f
        if (v.parent == null) {
            lp.x = svc.store.bubbleX; lp.y = svc.store.bubbleY
            try { wm.addView(v, lp) } catch (_: Exception) { }
        }
    }

    fun hide() {
        val v = view ?: return
        if (v.parent != null) try { wm.removeView(v) } catch (_: Exception) { }
    }

    private fun makeView(): TextView {
        val v = TextView(svc)
        v.text = "🎮"; v.textSize = 20f; v.gravity = Gravity.CENTER
        v.background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(Color.parseColor("#E61B1F3B")) }
        var sx = 0f; var sy = 0f; var ox = 0; var oy = 0; var moved = false; var longDone = false
        val longRun = Runnable { longDone = true; svc.togglePause() }
        v.setOnTouchListener { _, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    sx = e.rawX; sy = e.rawY; ox = lp.x; oy = lp.y; moved = false; longDone = false
                    h.postDelayed(longRun, 700)
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = e.rawX - sx; val dy = e.rawY - sy
                    if (hypot(dx, dy) > svc.dp(8)) { moved = true; h.removeCallbacks(longRun) }
                    if (moved) {
                        lp.x = ox + dx.toInt(); lp.y = oy + dy.toInt()
                        try { wm.updateViewLayout(v, lp) } catch (_: Exception) { }
                    }
                }
                MotionEvent.ACTION_UP -> {
                    h.removeCallbacks(longRun)
                    if (moved) { svc.store.bubbleX = lp.x; svc.store.bubbleY = lp.y }
                    else if (!longDone) svc.openEditor()
                }
                MotionEvent.ACTION_CANCEL -> h.removeCallbacks(longRun)
            }
            true
        }
        return v
    }
}

/**
 * Editor visual sobre o jogo: arraste marcadores; toque num marcador de analógico para trocar o raio;
 * segure um marcador para apagar. Para criar: aperte um botão do controle e toque onde ele deve clicar.
 */
class Editor(private val svc: MapperService, private val profile: Profile, private val family: Family) {
    private val wm = svc.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val btns = profile.buttons.toMutableList()
    private val sticks = profile.sticks.toMutableList()
    private var armedKey = 0
    private var armedStick: Side? = null
    private var root: FrameLayout? = null
    private lateinit var board: Board
    private lateinit var hint: TextView

    fun show() {
        val r = FrameLayout(svc)
        board = Board()
        r.addView(board, FrameLayout.LayoutParams(-1, -1))

        val bar = LinearLayout(svc)
        bar.orientation = LinearLayout.HORIZONTAL
        bar.setBackgroundColor(Color.parseColor("#E61B1F3B"))
        bar.gravity = Gravity.CENTER_VERTICAL
        bar.setPadding(svc.dp(8), svc.dp(6), svc.dp(8), svc.dp(6))
        hint = TextView(svc).apply { setTextColor(Color.WHITE); textSize = 12f }
        bar.addView(hint, LinearLayout.LayoutParams(0, -2, 1f))
        bar.addView(chip("Joystick E") { armedKey = 0; armedStick = Side.LEFT; updateHint() })
        bar.addView(chip("Câmera D") { armedKey = 0; armedStick = Side.RIGHT; updateHint() })
        bar.addView(chip("Salvar") { close(save = true) })
        bar.addView(chip("Fechar") { close(save = false) })
        r.addView(bar, FrameLayout.LayoutParams(-1, -2, Gravity.TOP))

        val lp = WindowManager.LayoutParams(
            -1, -1, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        )
        if (Build.VERSION.SDK_INT >= 28) {
            lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
        root = r
        updateHint()
        wm.addView(r, lp)
    }

    private fun chip(label: String, onClick: () -> Unit): TextView = TextView(svc).apply {
        text = label; setTextColor(Color.WHITE); textSize = 12f; gravity = Gravity.CENTER
        setPadding(svc.dp(10), svc.dp(6), svc.dp(10), svc.dp(6))
        background = GradientDrawable().apply { cornerRadius = svc.dp(14).toFloat(); setColor(Color.parseColor("#3D5AFE")) }
        layoutParams = LinearLayout.LayoutParams(-2, -2).apply { leftMargin = svc.dp(6) }
        setOnClickListener { onClick() }
    }

    private fun updateHint() {
        hint.text = when {
            armedStick != null -> "Toque na tela para posicionar o analógico"
            armedKey != 0 -> "Botão ${Labels.key(armedKey, family)}: toque na tela para posicionar"
            else -> "Aperte um botão do controle e toque na tela. Arraste p/ mover; segure p/ apagar"
        }
        board.invalidate()
    }

    fun armKey(code: Int) {
        armedKey = code; armedStick = null
        svc.toast("Botão ${Labels.key(code, family)}")
        updateHint()
    }

    fun dismiss() {
        root?.let { try { wm.removeView(it) } catch (_: Exception) { } }
        root = null
    }

    fun close(save: Boolean = false) {
        if (save) {
            svc.store.save(profile.copy(buttons = btns.toList(), sticks = sticks.toList(), auto = false))
        }
        dismiss()
        svc.editorClosed()
    }

    private inner class Board : View(svc) {
        private val dim = Paint().apply { color = Color.parseColor("#88000000") }
        private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#CC3D5AFE") }
        private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; style = Paint.Style.STROKE; strokeWidth = 4f }
        private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textAlign = Paint.Align.CENTER; textSize = svc.dp(12).toFloat() }
        private var selType = 0   // 1 = botão, 2 = analógico
        private var selIdx = -1
        private var moved = false
        private var startX = 0f
        private var startY = 0f
        private val hh = Handler(Looper.getMainLooper())
        private val longRun = Runnable {
            if (selType == 1 && selIdx in btns.indices) btns.removeAt(selIdx)
            else if (selType == 2 && selIdx in sticks.indices) sticks.removeAt(selIdx)
            selType = 0; selIdx = -1; invalidate()
        }
        private val radiusSteps = floatArrayOf(0.12f, 0.17f, 0.22f, 0.28f, 0.35f)
        private val loc = IntArray(2)

        private fun scr(): IntArray = svc.screen()
        private fun fx(rawX: Float): Float { getLocationOnScreen(loc); return ((rawX + loc[0]) / scr()[0]).coerceIn(0.01f, 0.99f) }
        private fun fy(rawY: Float): Float { getLocationOnScreen(loc); return ((rawY + loc[1]) / scr()[1]).coerceIn(0.01f, 0.99f) }
        private fun px(f: Float): Float { getLocationOnScreen(loc); return f * scr()[0] - loc[0] }
        private fun py(f: Float): Float { getLocationOnScreen(loc); return f * scr()[1] - loc[1] }

        override fun onDraw(c: Canvas) {
            c.drawPaint(dim)
            val s = scr()
            for (st in sticks) {
                val x = px(st.x); val y = py(st.y); val r = st.r * s[1]
                c.drawCircle(x, y, r, stroke)
                c.drawCircle(x, y, svc.dp(10).toFloat(), fill)
                c.drawText((if (st.side == Side.LEFT) "E " else "D ") + (if (st.role == Role.JOYSTICK) "joystick" else "câmera"), x, y - r - 8f, text)
            }
            val rb = svc.dp(24).toFloat()
            for (b in btns) {
                val x = px(b.x); val y = py(b.y)
                c.drawCircle(x, y, rb, fill); c.drawCircle(x, y, rb, stroke)
                c.drawText(Labels.key(b.key, family), x, y + text.textSize / 3f, text)
            }
        }

        private fun hit(x: Float, y: Float) {
            selType = 0; selIdx = -1
            val rb = svc.dp(28)
            btns.forEachIndexed { i, b -> if (hypot(px(b.x) - x, py(b.y) - y) <= rb) { selType = 1; selIdx = i } }
            if (selType == 0) sticks.forEachIndexed { i, st ->
                if (hypot(px(st.x) - x, py(st.y) - y) <= scr()[1] * st.r) { selType = 2; selIdx = i }
            }
        }

        override fun onTouchEvent(e: MotionEvent): Boolean {
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    startX = e.x; startY = e.y; moved = false
                    hit(e.x, e.y)
                    if (selType != 0) hh.postDelayed(longRun, 800)
                }
                MotionEvent.ACTION_MOVE -> {
                    if (abs(e.x - startX) + abs(e.y - startY) > svc.dp(8)) { moved = true; hh.removeCallbacks(longRun) }
                    if (moved && selType == 1 && selIdx in btns.indices) btns[selIdx] = btns[selIdx].copy(x = fx(e.x), y = fy(e.y))
                    if (moved && selType == 2 && selIdx in sticks.indices) sticks[selIdx] = sticks[selIdx].copy(x = fx(e.x), y = fy(e.y))
                    invalidate()
                }
                MotionEvent.ACTION_UP -> {
                    hh.removeCallbacks(longRun)
                    if (selType == 0 && !moved) place(e.x, e.y)
                    else if (!moved && selType == 2 && selIdx in sticks.indices) {
                        val cur = sticks[selIdx]
                        val next = radiusSteps.firstOrNull { it > cur.r + 0.005f } ?: radiusSteps.first()
                        sticks[selIdx] = cur.copy(r = next)
                    }
                    selType = 0; selIdx = -1; invalidate()
                }
                MotionEvent.ACTION_CANCEL -> hh.removeCallbacks(longRun)
            }
            return true
        }

        private fun place(x: Float, y: Float) {
            val side = armedStick
            if (side != null) {
                val role = if (side == Side.LEFT) Role.JOYSTICK else Role.CAMERA
                sticks.removeAll { it.side == side }
                sticks.add(StickCfg(side, role, fx(x), fy(y), if (role == Role.JOYSTICK) 0.14f else 0.28f))
                armedStick = null
            } else if (armedKey != 0) {
                val old = btns.firstOrNull { it.key == armedKey }
                btns.removeAll { it.key == armedKey }
                btns.add(Btn(armedKey, fx(x), fy(y), old?.mode ?: Mode.HOLD, old?.turboMs ?: 90))
                armedKey = 0
            }
            updateHint()
        }
    }
}
