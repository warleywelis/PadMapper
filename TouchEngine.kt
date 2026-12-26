package app.padmapper

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.os.Handler
import android.os.Looper

/**
 * Injeta toques multitoque via dispatchGesture. Cada dedo é um "stroke" contínuo (willContinue) renovado em
 * segmentos curtos; todos os dedos ativos vão no MESMO gesto, pois um gesto novo cancela o anterior.
 */
class TouchEngine(private val svc: AccessibilityService, private val screen: () -> IntArray) {
    private class P(var x: Float, var y: Float, var tx: Float, var ty: Float) {
        val hx = x   // ponto de origem: recomeço limpo se a cadeia de toques for cancelada
        val hy = y
        var stroke: GestureDescription.StrokeDescription? = null
        var releasing = false
    }

    private val ptrs = LinkedHashMap<Int, P>()
    private val h = Handler(Looper.getMainLooper())
    private var inFlight = false
    private var scheduled = false
    private var cancelStreak = 0

    companion object {
        const val SEG_MOVING = 24L
        const val SEG_IDLE = 60L
        const val TAP_MS = 45L

        // Diagnóstico mostrado na tela inicial do app.
        @Volatile var okCount = 0
        @Volatile var cancelCount = 0
        @Volatile var rejectCount = 0
    }

    fun isDown(id: Int): Boolean = ptrs[id]?.let { !it.releasing } ?: false

    fun down(id: Int, x: Float, y: Float) {
        val p = ptrs[id]
        if (p == null) {
            if (ptrs.size >= GestureDescription.getMaxStrokeCount()) return
            ptrs[id] = P(x, y, x, y)
        } else {
            p.tx = x; p.ty = y; p.releasing = false
        }
        kick()
    }

    fun move(id: Int, x: Float, y: Float) {
        val p = ptrs[id] ?: return
        if (p.releasing) return
        p.tx = x; p.ty = y
        kick()
    }

    fun up(id: Int) {
        val p = ptrs[id] ?: return
        p.releasing = true
        kick()
    }

    fun tap(id: Int, x: Float, y: Float) {
        down(id, x, y)
        h.postDelayed({ up(id) }, TAP_MS)
    }

    fun releaseAll() {
        ptrs.values.forEach { it.releasing = true }
        if (ptrs.isNotEmpty()) kick()
    }

    private fun kick() {
        if (inFlight || scheduled) return
        scheduled = true
        h.post { scheduled = false; dispatch() }
    }

    private fun dispatch() {
        if (inFlight || ptrs.isEmpty()) return
        val s = screen()
        val w = s[0].toFloat()
        val hh = s[1].toFloat()

        var moving = false
        var quickTap = false
        for (p in ptrs.values) {
            val tx = p.tx.coerceIn(1f, w - 1f)
            val ty = p.ty.coerceIn(1f, hh - 1f)
            if (p.stroke == null || p.releasing || tx != p.x || ty != p.y) moving = true
            if (p.stroke == null && p.releasing) quickTap = true
        }
        val dur = when {
            quickTap -> TAP_MS
            moving -> SEG_MOVING
            else -> SEG_IDLE
        }

        val b = GestureDescription.Builder()
        val iter = ptrs.entries.iterator()
        var added = 0
        while (iter.hasNext()) {
            val e = iter.next()
            val p = e.value
            val tx = p.tx.coerceIn(1f, w - 1f)
            val ty = p.ty.coerceIn(1f, hh - 1f)
            val sx = p.x.coerceIn(1f, w - 1f)
            val sy = p.y.coerceIn(1f, hh - 1f)
            val path = Path().apply {
                moveTo(sx, sy)
                if (tx != sx || ty != sy) lineTo(tx, ty)
            }
            val keep = !p.releasing
            val st = try {
                p.stroke?.continueStroke(path, 0, dur, keep)
                    ?: GestureDescription.StrokeDescription(path, 0, dur, keep)
            } catch (_: Exception) {
                try { GestureDescription.StrokeDescription(path, 0, dur, keep) } catch (_: Exception) { null }
            }
            if (st == null) { iter.remove(); continue }
            b.addStroke(st)
            added++
            p.x = tx; p.y = ty
            p.stroke = st
            if (p.releasing) iter.remove()   // o traço final já está neste gesto
        }
        if (added == 0) return

        val ok = svc.dispatchGesture(b.build(), callback, h)
        if (ok) {
            inFlight = true
        } else {
            rejectCount++
            ptrs.clear()   // sistema recusou: evita laço infinito
        }
    }

    private val callback = object : AccessibilityService.GestureResultCallback() {
        override fun onCompleted(gestureDescription: GestureDescription?) {
            inFlight = false
            cancelStreak = 0
            okCount++
            if (ptrs.isNotEmpty()) dispatch()
        }

        override fun onCancelled(gestureDescription: GestureDescription?) {
            inFlight = false
            cancelStreak++
            cancelCount++
            // Cadeia quebrada: recomeça cada dedo da ORIGEM (ex.: centro do joystick), não da posição atual,
            // senão o joystick do jogo é "re-centrado" no deslocamento e o personagem não anda.
            ptrs.values.forEach { it.stroke = null; it.x = it.hx; it.y = it.hy }
            if (cancelStreak > 25) { ptrs.clear(); cancelStreak = 0; return }
            if (ptrs.isNotEmpty()) h.postDelayed({ dispatch() }, 80)
        }
    }
}
