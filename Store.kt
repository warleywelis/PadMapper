package app.padmapper

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

class Store(ctx: Context) {
    private val sp = ctx.applicationContext.getSharedPreferences("padmapper", Context.MODE_PRIVATE)

    var enabled: Boolean
        get() = sp.getBoolean("enabled", true)
        set(v) = sp.edit().putBoolean("enabled", v).apply()

    /** Cria perfil automaticamente ao abrir um jogo desconhecido. */
    var autoMap: Boolean
        get() = sp.getBoolean("autoMap", true)
        set(v) = sp.edit().putBoolean("autoMap", v).apply()

    var bubbleX: Int
        get() = sp.getInt("bx", 24)
        set(v) = sp.edit().putInt("bx", v).apply()
    var bubbleY: Int
        get() = sp.getInt("by", 300)
        set(v) = sp.edit().putInt("by", v).apply()

    fun profile(pkg: String): Profile? =
        sp.getString("p:$pkg", null)?.let { s ->
            try { profileFromJson(JSONObject(s)) } catch (_: Exception) { null }
        }

    fun isDisabled(pkg: String): Boolean = pkg in sp.getStringSet("disabled", emptySet())!!
    fun setDisabled(pkg: String, off: Boolean) {
        val s = HashSet(sp.getStringSet("disabled", emptySet())!!)
        if (off) s.add(pkg) else s.remove(pkg)
        sp.edit().putStringSet("disabled", s).apply()
    }

    fun save(p: Profile) = sp.edit().putString("p:${p.pkg}", p.toJson().toString()).apply()
    fun delete(pkg: String) = sp.edit().remove("p:$pkg").apply()

    fun profiles(): List<Profile> =
        sp.all.keys.filter { it.startsWith("p:") }.mapNotNull { profile(it.removePrefix("p:")) }
            .sortedBy { it.label.lowercase() }

    fun device(descriptor: String): DeviceCfg = DeviceCfg(
        deadzone = sp.getFloat("d:$descriptor:dz", 0.15f),
        swapAB = sp.getBoolean("d:$descriptor:ab", false),
        swapXY = sp.getBoolean("d:$descriptor:xy", false)
    )

    fun saveDevice(descriptor: String, c: DeviceCfg) = sp.edit()
        .putFloat("d:$descriptor:dz", c.deadzone)
        .putBoolean("d:$descriptor:ab", c.swapAB)
        .putBoolean("d:$descriptor:xy", c.swapXY).apply()

    fun exportJson(): String {
        val a = JSONArray()
        profiles().forEach { a.put(it.toJson()) }
        return JSONObject().put("padmapper", 1).put("profiles", a).toString(2)
    }

    /** Retorna quantos perfis foram importados; 0 se o texto for inválido. */
    fun importJson(text: String): Int {
        return try {
            val a = JSONObject(text).getJSONArray("profiles")
            var n = 0
            for (i in 0 until a.length()) { save(profileFromJson(a.getJSONObject(i))); n++ }
            n
        } catch (_: Exception) { 0 }
    }
}
