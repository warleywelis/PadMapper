package app.padmapper

import android.view.KeyEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.json.JSONObject

class CoreTest {
    @Test fun deadzoneKillsDrift() {
        val v = Geo.radial(0.10f, -0.05f, 0.15f)
        assertEquals(0f, v.m, 0f)
    }

    @Test fun deadzoneRescalesToFullRange() {
        val v = Geo.radial(1f, 0f, 0.15f)
        assertEquals(1f, v.m, 1e-4f)
        assertEquals(1f, v.x, 1e-4f)
        val mid = Geo.radial(0.575f, 0f, 0.15f)
        assertEquals(0.5f, mid.m, 1e-3f)
    }

    @Test fun diagonalNeverExceedsOne() {
        val v = Geo.radial(1f, 1f, 0.15f)
        assertTrue(v.m <= 1f)
    }

    @Test fun dpadDiagonalIsNormalized() {
        val (x, y) = Geo.dpadVec(1 or 8)   // cima + direita
        assertEquals(0.7071f, x, 1e-3f)
        assertEquals(-0.7071f, y, 1e-3f)
        assertEquals(0f to 0f, Geo.dpadVec(0))
        assertEquals(0f to 0f, Geo.dpadVec(1 or 2))   // cima+baixo se anulam
    }

    @Test fun everyGenreProducesValidProfile() {
        for (g in Genre.values()) {
            val p = AutoMapper.build("x.y", "Teste", g)
            assertTrue(p.buttons.isNotEmpty())
            assertEquals("teclas duplicadas em $g", p.buttons.size, p.buttons.map { it.key }.toSet().size)
            (p.buttons.flatMap { listOf(it.x, it.y) } + p.sticks.flatMap { listOf(it.x, it.y, it.r) })
                .forEach { assertTrue("fora de 0..1 em $g: $it", it in 0f..1f) }
        }
    }

    @Test fun jsonRoundTrip() {
        for (g in Genre.values()) {
            val p = AutoMapper.build("a.b.c", "Jogo", g).copy(dpad = DpadCfg(0.2f, 0.7f, 0.15f))
            val back = profileFromJson(JSONObject(p.toJson().toString()))
            assertEquals(p.buttons, back.buttons)
            assertEquals(p.sticks, back.sticks)
            assertEquals(p.axisBtns, back.axisBtns)
            assertEquals(p.dpad, back.dpad)
            assertEquals(p.genre, back.genre)
        }
    }

    @Test fun genreDetection() {
        assertEquals(Genre.SHOOTER, Games.genreOf("com.tencent.ig"))
        assertEquals(Genre.RACING, Games.genreOf("com.foo.superracing3d"))
        assertEquals(Genre.GENERIC, Games.genreOf("com.foo.puzzlething"))
    }

    @Test fun motionNeededOnlyWhenProfileUsesAxes() {
        val onlyFace = Profile("p", "p", Genre.GENERIC, listOf(Btn(KeyEvent.KEYCODE_BUTTON_A, .5f, .5f)))
        assertTrue(!onlyFace.needsMotion)
        assertNotNull(AutoMapper.build("p", "p", Genre.SHOOTER).takeIf { it.needsMotion })
    }
}
