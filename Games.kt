package app.padmapper

import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import android.view.KeyEvent as K

object Games {
    /** Jogos conhecidos -> gênero (define o modelo de mapeamento automático). */
    val known: Map<String, Genre> = mapOf(
        "com.tencent.ig" to Genre.SHOOTER, "com.pubg.imobile" to Genre.SHOOTER, "com.pubg.krmobile" to Genre.SHOOTER,
        "com.dts.freefireth" to Genre.SHOOTER, "com.dts.freefiremax" to Genre.SHOOTER,
        "com.activision.callofduty.shooter" to Genre.SHOOTER,
        "com.mobile.legends" to Genre.MOBA, "com.riotgames.league.wildrift" to Genre.MOBA,
        "com.levelinfinite.sgameGlobal" to Genre.MOBA, "com.supercell.brawlstars" to Genre.MOBA,
        "com.miHoYo.GenshinImpact" to Genre.ACTION, "com.HoYoverse.hkrpgoversea" to Genre.ACTION,
        "com.mojang.minecraftpe" to Genre.SANDBOX, "com.roblox.client" to Genre.SANDBOX,
        "com.gameloft.android.ANMP.GloftA9HM" to Genre.RACING, "com.ea.game.nfs14_row" to Genre.RACING
    )

    private val ignored = setOf(
        "com.android.systemui", "android", "com.android.settings", "com.google.android.permissioncontroller",
        "com.android.permissioncontroller", "com.google.android.packageinstaller", "com.android.packageinstaller"
    )

    fun isNoise(pkg: String) = pkg in ignored

    /**
     * Apps que já tratam o controle sozinhos (nuvem/streaming/lojas): mapear tecla->toque quebraria o controle nativo.
     * Só recebem perfil se o usuário adicionar manualmente.
     */
    val nativePad = setOf(
        "com.microsoft.xboxone.smartglass", "com.nvidia.geforcenow", "com.valvesoftware.steamlink",
        "com.limelight", "com.google.android.play.games", "com.antstream.antstream",
        "com.amazon.luna", "com.playstation.remoteplay"
    )

    fun genreOf(pkg: String): Genre {
        known[pkg]?.let { return it }
        val p = pkg.lowercase()
        return when {
            listOf("racing", "asphalt", "drift", "speed", "nfs", "rally", "kart").any { it in p } -> Genre.RACING
            listOf("shoot", "fps", "strike", "warfare", "sniper", "gun", "battleground", "pubg", "fire").any { it in p } -> Genre.SHOOTER
            listOf("moba", "legends", "arena", "wildrift", "brawl").any { it in p } -> Genre.MOBA
            listOf("minecraft", "craft", "roblox", "sandbox").any { it in p } -> Genre.SANDBOX
            listOf("rpg", "genshin", "impact", "hero", "knight", "l2", "lineage", "mmo", "action").any { it in p } -> Genre.ACTION
            else -> Genre.GENERIC
        }
    }

    @Suppress("DEPRECATION")
    fun isGame(pm: PackageManager, pkg: String): Boolean {
        if (pkg in known) return true
        return try {
            val ai = pm.getApplicationInfo(pkg, 0)
            (Build.VERSION.SDK_INT >= 26 && ai.category == ApplicationInfo.CATEGORY_GAME) ||
                (ai.flags and ApplicationInfo.FLAG_IS_GAME) != 0
        } catch (_: Exception) { false }
    }

    fun label(pm: PackageManager, pkg: String): String = try {
        pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
    } catch (_: Exception) { pkg }
}

/**
 * Gera o perfil automático a partir do gênero do jogo. As posições são estimativas por gênero (fração da tela
 * em paisagem): servem como ponto de partida e podem ser ajustadas no editor sobreposto ao jogo.
 */
object AutoMapper {
    private fun b(key: Int, x: Float, y: Float, mode: Mode = Mode.HOLD) = Btn(key, x, y, mode)

    private val joyL = StickCfg(Side.LEFT, Role.JOYSTICK, 0.14f, 0.70f, 0.14f)
    private val camR = StickCfg(Side.RIGHT, Role.CAMERA, 0.70f, 0.42f, 0.28f)

    fun forPackage(pm: PackageManager, pkg: String): Profile = generate(pkg, Games.label(pm, pkg))

    /** Perfil calibrado para o jogo (se existir) ou o modelo do gênero. */
    fun generate(pkg: String, label: String): Profile = specific(pkg, label) ?: build(pkg, label, Games.genreOf(pkg))

    /** Free Fire / Free Fire MAX: posições medidas em capturas reais da HUD (2576x1159, paisagem). */
    private fun specific(pkg: String, label: String): Profile? {
        if (pkg != "com.dts.freefireth" && pkg != "com.dts.freefiremax") return null
        return Profile(
            pkg, label, Genre.SHOOTER,
            buttons = listOf(
                b(K.KEYCODE_BUTTON_R2, 0.837f, 0.729f),   // atirar
                b(K.KEYCODE_BUTTON_R1, 0.837f, 0.729f),   // atirar (alternativo)
                b(K.KEYCODE_BUTTON_A, 0.930f, 0.693f),    // pular
                b(K.KEYCODE_BUTTON_B, 0.908f, 0.891f),    // agachar
                b(K.KEYCODE_BUTTON_X, 0.830f, 0.117f),    // recarregar
                b(K.KEYCODE_BUTTON_Y, 0.730f, 0.490f),    // usar / pular do avião / pousar
                b(K.KEYCODE_BUTTON_L1, 0.082f, 0.645f),   // kit médico
                b(K.KEYCODE_BUTTON_L2, 0.617f, 0.626f),   // item de arremesso / habilidade
                b(K.KEYCODE_BUTTON_THUMBL, 0.175f, 0.431f), // correr
                b(K.KEYCODE_BUTTON_THUMBR, 0.934f, 0.211f), // punhos
                b(K.KEYCODE_DPAD_UP, 0.833f, 0.211f),     // arma 1
                b(K.KEYCODE_DPAD_RIGHT, 0.883f, 0.211f),  // arma 2
                b(K.KEYCODE_DPAD_DOWN, 0.817f, 0.925f),   // deitar
                b(K.KEYCODE_DPAD_LEFT, 0.082f, 0.539f),   // mochila
                b(K.KEYCODE_BUTTON_START, 0.944f, 0.021f), // configurações
                b(K.KEYCODE_BUTTON_SELECT, 0.102f, 0.134f) // mapa
            ),
            sticks = listOf(
                StickCfg(Side.LEFT, Role.JOYSTICK, 0.175f, 0.751f, 0.11f),
                StickCfg(Side.RIGHT, Role.CAMERA, 0.55f, 0.38f, 0.22f)
            )
        )
    }

    fun build(pkg: String, label: String, genre: Genre): Profile = when (genre) {
        Genre.SHOOTER -> Profile(
            pkg, label, genre,
            buttons = listOf(
                b(K.KEYCODE_BUTTON_R2, 0.85f, 0.58f), b(K.KEYCODE_BUTTON_L2, 0.80f, 0.38f),
                b(K.KEYCODE_BUTTON_R1, 0.12f, 0.55f), b(K.KEYCODE_BUTTON_L1, 0.28f, 0.30f),
                b(K.KEYCODE_BUTTON_A, 0.93f, 0.72f), b(K.KEYCODE_BUTTON_B, 0.95f, 0.88f),
                b(K.KEYCODE_BUTTON_X, 0.78f, 0.84f), b(K.KEYCODE_BUTTON_Y, 0.64f, 0.86f),
                b(K.KEYCODE_BUTTON_THUMBL, 0.16f, 0.52f, Mode.TOGGLE), b(K.KEYCODE_BUTTON_THUMBR, 0.96f, 0.50f),
                b(K.KEYCODE_BUTTON_START, 0.50f, 0.05f), b(K.KEYCODE_BUTTON_SELECT, 0.10f, 0.10f),
                b(K.KEYCODE_DPAD_LEFT, 0.40f, 0.92f), b(K.KEYCODE_DPAD_UP, 0.46f, 0.92f),
                b(K.KEYCODE_DPAD_DOWN, 0.54f, 0.92f), b(K.KEYCODE_DPAD_RIGHT, 0.60f, 0.92f)
            ),
            sticks = listOf(joyL, camR)
        )
        Genre.MOBA -> Profile(
            pkg, label, genre,
            buttons = listOf(
                b(K.KEYCODE_BUTTON_A, 0.92f, 0.82f), b(K.KEYCODE_BUTTON_X, 0.78f, 0.88f),
                b(K.KEYCODE_BUTTON_Y, 0.82f, 0.68f), b(K.KEYCODE_BUTTON_B, 0.95f, 0.56f),
                b(K.KEYCODE_BUTTON_R1, 0.60f, 0.90f), b(K.KEYCODE_BUTTON_L1, 0.68f, 0.90f),
                b(K.KEYCODE_BUTTON_L2, 0.74f, 0.92f), b(K.KEYCODE_BUTTON_R2, 0.90f, 0.40f),
                b(K.KEYCODE_BUTTON_START, 0.50f, 0.05f), b(K.KEYCODE_BUTTON_SELECT, 0.10f, 0.10f)
            ),
            sticks = listOf(joyL)
        )
        Genre.RACING -> Profile(
            pkg, label, genre,
            buttons = listOf(
                b(K.KEYCODE_BUTTON_R2, 0.90f, 0.70f), b(K.KEYCODE_BUTTON_L2, 0.80f, 0.84f),
                b(K.KEYCODE_BUTTON_A, 0.94f, 0.50f), b(K.KEYCODE_BUTTON_X, 0.72f, 0.84f),
                b(K.KEYCODE_BUTTON_Y, 0.50f, 0.10f), b(K.KEYCODE_BUTTON_START, 0.50f, 0.05f)
            ),
            axisBtns = listOf(AxisBtns(Side.LEFT, left = Pt(0.08f, 0.78f), right = Pt(0.24f, 0.78f)))
        )
        Genre.ACTION -> Profile(
            pkg, label, genre,
            buttons = listOf(
                b(K.KEYCODE_BUTTON_A, 0.92f, 0.82f), b(K.KEYCODE_BUTTON_X, 0.82f, 0.72f),
                b(K.KEYCODE_BUTTON_Y, 0.88f, 0.60f), b(K.KEYCODE_BUTTON_B, 0.95f, 0.70f),
                b(K.KEYCODE_BUTTON_R1, 0.78f, 0.88f), b(K.KEYCODE_BUTTON_L1, 0.70f, 0.90f),
                b(K.KEYCODE_BUTTON_R2, 0.74f, 0.55f), b(K.KEYCODE_BUTTON_L2, 0.60f, 0.90f),
                b(K.KEYCODE_BUTTON_START, 0.04f, 0.08f), b(K.KEYCODE_BUTTON_SELECT, 0.12f, 0.10f)
            ),
            sticks = listOf(joyL, camR.copy(x = 0.68f, y = 0.45f, r = 0.30f))
        )
        Genre.SANDBOX -> Profile(
            pkg, label, genre,
            buttons = listOf(
                b(K.KEYCODE_BUTTON_A, 0.90f, 0.72f), b(K.KEYCODE_BUTTON_B, 0.93f, 0.88f),
                b(K.KEYCODE_BUTTON_R2, 0.62f, 0.45f), b(K.KEYCODE_BUTTON_L2, 0.62f, 0.45f),
                b(K.KEYCODE_BUTTON_X, 0.50f, 0.93f), b(K.KEYCODE_BUTTON_START, 0.50f, 0.05f),
                b(K.KEYCODE_DPAD_LEFT, 0.44f, 0.95f), b(K.KEYCODE_DPAD_RIGHT, 0.56f, 0.95f)
            ),
            sticks = listOf(joyL.copy(x = 0.12f), camR.copy(x = 0.62f, y = 0.45f, r = 0.35f))
        )
        Genre.GENERIC -> Profile(
            pkg, label, genre,
            buttons = listOf(
                b(K.KEYCODE_BUTTON_A, 0.88f, 0.82f), b(K.KEYCODE_BUTTON_B, 0.95f, 0.70f),
                b(K.KEYCODE_BUTTON_X, 0.81f, 0.70f), b(K.KEYCODE_BUTTON_Y, 0.88f, 0.58f),
                b(K.KEYCODE_BUTTON_R1, 0.90f, 0.40f), b(K.KEYCODE_BUTTON_L1, 0.80f, 0.40f),
                b(K.KEYCODE_BUTTON_R2, 0.94f, 0.30f), b(K.KEYCODE_BUTTON_L2, 0.86f, 0.30f),
                b(K.KEYCODE_BUTTON_START, 0.50f, 0.06f), b(K.KEYCODE_BUTTON_SELECT, 0.40f, 0.06f)
            ),
            sticks = listOf(joyL, camR)
        )
    }
}
