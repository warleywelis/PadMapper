package app.padmapper

import android.content.Context
import android.view.KeyEvent

fun Context.dp(v: Int): Int = (v * resources.displayMetrics.density + 0.5f).toInt()

object Labels {
    fun key(code: Int, fam: Family): String = when (code) {
        KeyEvent.KEYCODE_BUTTON_A -> if (fam == Family.PLAYSTATION) "✕" else "A"
        KeyEvent.KEYCODE_BUTTON_B -> if (fam == Family.PLAYSTATION) "○" else "B"
        KeyEvent.KEYCODE_BUTTON_X -> if (fam == Family.PLAYSTATION) "□" else "X"
        KeyEvent.KEYCODE_BUTTON_Y -> if (fam == Family.PLAYSTATION) "△" else "Y"
        KeyEvent.KEYCODE_BUTTON_L1 -> if (fam == Family.PLAYSTATION) "L1" else "LB"
        KeyEvent.KEYCODE_BUTTON_R1 -> if (fam == Family.PLAYSTATION) "R1" else "RB"
        KeyEvent.KEYCODE_BUTTON_L2 -> if (fam == Family.PLAYSTATION) "L2" else "LT"
        KeyEvent.KEYCODE_BUTTON_R2 -> if (fam == Family.PLAYSTATION) "R2" else "RT"
        KeyEvent.KEYCODE_BUTTON_THUMBL -> "L3"
        KeyEvent.KEYCODE_BUTTON_THUMBR -> "R3"
        KeyEvent.KEYCODE_BUTTON_START -> "START"
        KeyEvent.KEYCODE_BUTTON_SELECT -> "SEL"
        KeyEvent.KEYCODE_BUTTON_MODE -> "MODE"
        KeyEvent.KEYCODE_DPAD_UP -> "↑"
        KeyEvent.KEYCODE_DPAD_DOWN -> "↓"
        KeyEvent.KEYCODE_DPAD_LEFT -> "←"
        KeyEvent.KEYCODE_DPAD_RIGHT -> "→"
        else -> KeyEvent.keyCodeToString(code).removePrefix("KEYCODE_")
    }
}
