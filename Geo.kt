package app.padmapper

import kotlin.math.hypot

/** Matemática pura (sem Android) para ser testável na JVM. */
object Geo {
    class Vec(val x: Float, val y: Float, val m: Float)

    /** Zona morta radial com reescala: saída 0 dentro da zona, 0..1 fora, direção unitária preservada. */
    fun radial(x: Float, y: Float, dz: Float): Vec {
        val mag = hypot(x, y)
        val d = dz.coerceIn(0f, 0.9f)
        if (mag <= d || mag == 0f) return Vec(0f, 0f, 0f)
        val m = ((mag - d) / (1f - d)).coerceIn(0f, 1f)
        return Vec(x / mag, y / mag, m)
    }

    /** Vetor do D-pad a partir de uma máscara de bits (1=cima, 2=baixo, 4=esq, 8=dir), diagonais normalizadas. */
    fun dpadVec(mask: Int): Pair<Float, Float> {
        var x = 0f
        var y = 0f
        if (mask and 1 != 0) y -= 1f
        if (mask and 2 != 0) y += 1f
        if (mask and 4 != 0) x -= 1f
        if (mask and 8 != 0) x += 1f
        val m = hypot(x, y)
        return if (m == 0f) 0f to 0f else (x / m) to (y / m)
    }
}
