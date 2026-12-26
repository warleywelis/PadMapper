package app.padmapper

import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {
    private lateinit var store: Store
    private lateinit var box: LinearLayout
    private lateinit var tvService: TextView
    private lateinit var tvGame: TextView
    private lateinit var tvInput: TextView
    private lateinit var padsBox: LinearLayout
    private lateinit var profilesBox: LinearLayout
    private val h = Handler(Looper.getMainLooper())
    private var lastPadSig = ""
    private val tick = object : Runnable {
        override fun run() { refreshLive(); h.postDelayed(this, 700) }
    }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        store = Store(this)
        AutoMapper.migrate(this)
        val sv = ScrollView(this)
        box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(24), dp(16), dp(32))
        }
        sv.addView(box)
        sv.setBackgroundColor(Color.parseColor("#12142A"))
        setContentView(sv)
        build()
    }

    override fun onResume() { super.onResume(); build(); h.post(tick) }
    override fun onPause() { super.onPause(); h.removeCallbacks(tick) }

    // ---------- helpers de UI ----------
    private fun tv(text: String, size: Float = 14f, color: Int = Color.WHITE, bold: Boolean = false) = TextView(this).apply {
        this.text = text; textSize = size; setTextColor(color)
        if (bold) setTypeface(typeface, android.graphics.Typeface.BOLD)
        setPadding(0, dp(4), 0, dp(4))
    }

    private fun btn(text: String, onClick: () -> Unit) = Button(this).apply {
        this.text = text; isAllCaps = false; setOnClickListener { onClick() }
    }

    private fun section(t: String) = tv(t, 17f, Color.parseColor("#8FA2FF"), true).also {
        (it.layoutParams ?: LinearLayout.LayoutParams(-1, -2)).also { _ -> }
        it.setPadding(0, dp(18), 0, dp(4))
    }

    private fun serviceEnabled(): Boolean {
        val cn = ComponentName(this, MapperService::class.java)
        val s = Settings.Secure.getString(contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return false
        return s.split(':').any { it.equals(cn.flattenToString(), true) || it.equals(cn.flattenToShortString(), true) }
    }

    // ---------- tela ----------
    private fun build() {
        box.removeAllViews()
        box.addView(tv("PadMapper", 26f, Color.WHITE, true))
        box.addView(tv("Controle Bluetooth → toques, com perfil automático por jogo.", 13f, Color.parseColor("#B0B6D8")))

        tvService = tv("")
        box.addView(tvService)
        box.addView(btn("Abrir configurações de acessibilidade") {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        })

        box.addView(Switch(this).apply {
            text = "Mapeamento ativo"; setTextColor(Color.WHITE); isChecked = store.enabled
            setOnCheckedChangeListener { _, v -> store.enabled = v; MapperService.instance?.reload() }
        })
        box.addView(Switch(this).apply {
            text = "Criar perfil automático ao abrir um jogo"; setTextColor(Color.WHITE); isChecked = store.autoMap
            setOnCheckedChangeListener { _, v -> store.autoMap = v }
        })

        box.addView(section("Jogo em primeiro plano"))
        tvGame = tv("")
        box.addView(tvGame)
        tvInput = tv("", 12f, Color.parseColor("#B0B6D8"))
        box.addView(tvInput)
        box.addView(tv("Dica: com o jogo aberto, toque no botão 🎮 flutuante para editar o mapeamento; segure-o para pausar.", 12f, Color.parseColor("#B0B6D8")))

        box.addView(section("Controles conectados"))
        padsBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        box.addView(padsBox)
        lastPadSig = ""

        box.addView(section("Perfis salvos"))
        profilesBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        box.addView(profilesBox)
        box.addView(btn("Adicionar jogo da lista de apps") { pickApp() })

        box.addView(section("Backup / compartilhar"))
        box.addView(btn("Copiar perfis (JSON)") {
            (getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager)
                .setPrimaryClip(ClipData.newPlainText("padmapper", store.exportJson()))
            toast("Perfis copiados")
        })
        box.addView(btn("Colar perfis da área de transferência") {
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            val t = cm.primaryClip?.getItemAt(0)?.coerceToText(this)?.toString().orEmpty()
            val n = store.importJson(t)
            toast(if (n > 0) "$n perfil(is) importado(s)" else "Texto inválido")
            MapperService.instance?.reload(); renderProfiles()
        })

        box.addView(section("Como usar"))
        box.addView(tv(
            "1) Ative o PadMapper em Acessibilidade.\n" +
            "2) Conecte o controle por Bluetooth.\n" +
            "3) Abra o jogo: o perfil é criado sozinho pelo gênero do jogo.\n" +
            "4) Ajuste com o botão 🎮: aperte um botão do controle e toque onde ele deve clicar.\n\n" +
            "Analógicos exigem Android 14 ou superior; em versões anteriores só os botões (e a cruz, se enviada como tecla) funcionam. " +
            "Jogos em retrato não são suportados: os perfis assumem tela em paisagem.", 12f, Color.parseColor("#B0B6D8")))

        refreshLive(); renderProfiles()
    }

    private fun refreshLive() {
        val ok = serviceEnabled()
        tvService.text = if (ok) "● Serviço de acessibilidade: ATIVO" else "○ Serviço desativado — ative em Acessibilidade → PadMapper"
        tvService.setTextColor(if (ok) Color.parseColor("#69F0AE") else Color.parseColor("#FF8A80"))
        val s = MapperService.instance
        val p = s?.currentProfile
        tvGame.text = when {
            s == null -> "—"
            p == null -> "Nenhum jogo detectado (ou jogo sem perfil)."
            else -> "${p.label}  •  ${p.genre.name.lowercase()}  •  " + (if (p.auto) "perfil automático" else "perfil editado") +
                (if (s.paused) "  •  PAUSADO" else "")
        }
        tvInput.text = "Última entrada: " + MapperService.lastInput.ifEmpty { "—" } +
            "\nJanela: " + MapperService.lastWindow.ifEmpty { "—" } +
            "\nToques: ok ${TouchEngine.okCount} • cancelados ${TouchEngine.cancelCount} • recusados ${TouchEngine.rejectCount}"

        val pads = s?.pads ?: Controllers.all()
        val sig = pads.joinToString("|") { "${it.id}${it.name}" }
        if (sig != lastPadSig) { lastPadSig = sig; renderPads(pads) }
    }

    private fun renderPads(pads: List<Pad>) {
        padsBox.removeAllViews()
        if (pads.isEmpty()) { padsBox.addView(tv("Nenhum controle detectado.", 13f, Color.parseColor("#B0B6D8"))); return }
        for (p in pads) {
            val c = store.device(p.descriptor)
            padsBox.addView(tv("${p.name}  (${p.family.name.lowercase()})", 14f, Color.WHITE, true))
            padsBox.addView(tv("analógicos: ${if (p.sticks) "sim" else "não"} • gatilhos: ${if (p.triggers) "sim" else "não"} • cruz: ${if (p.hat) "sim" else "não"}", 12f, Color.parseColor("#B0B6D8")))
            padsBox.addView(Switch(this).apply {
                text = "Trocar A↔B"; setTextColor(Color.WHITE); isChecked = c.swapAB
                setOnCheckedChangeListener { _, v -> store.saveDevice(p.descriptor, store.device(p.descriptor).copy(swapAB = v)) }
            })
            padsBox.addView(Switch(this).apply {
                text = "Trocar X↔Y"; setTextColor(Color.WHITE); isChecked = c.swapXY
                setOnCheckedChangeListener { _, v -> store.saveDevice(p.descriptor, store.device(p.descriptor).copy(swapXY = v)) }
            })
            val dz = (c.deadzone * 100).toInt()
            val lbl = tv("Zona morta (anti-drift): $dz%", 12f)
            padsBox.addView(lbl)
            padsBox.addView(android.widget.SeekBar(this).apply {
                max = 40; progress = dz.coerceIn(0, 40)
                setOnSeekBarChangeListener(object : android.widget.SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(sb: android.widget.SeekBar?, v: Int, user: Boolean) {
                        lbl.text = "Zona morta (anti-drift): $v%"
                        if (user) store.saveDevice(p.descriptor, store.device(p.descriptor).copy(deadzone = v / 100f))
                    }
                    override fun onStartTrackingTouch(sb: android.widget.SeekBar?) {}
                    override fun onStopTrackingTouch(sb: android.widget.SeekBar?) {}
                })
            })
        }
    }

    private fun renderProfiles() {
        profilesBox.removeAllViews()
        val list = store.profiles()
        if (list.isEmpty()) { profilesBox.addView(tv("Nenhum perfil ainda.", 13f, Color.parseColor("#B0B6D8"))); return }
        for (p in list) {
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            row.addView(tv("${p.label}\n${p.pkg}${if (p.auto) "  • auto" else ""}", 12f), LinearLayout.LayoutParams(0, -2, 1f))
            row.addView(Switch(this).apply {
                isChecked = !store.isDisabled(p.pkg)
                setOnCheckedChangeListener { _, on -> store.setDisabled(p.pkg, !on); MapperService.instance?.reload() }
            })
            row.addView(btn("Regerar") {
                store.save(AutoMapper.generate(p.pkg, p.label))
                MapperService.instance?.reload(); renderProfiles(); toast("Perfil automático recriado")
            })
            row.addView(btn("Apagar") {
                store.delete(p.pkg); MapperService.instance?.reload(); renderProfiles()
            })
            profilesBox.addView(row)
        }
    }

    private fun pickApp() {
        val pm = packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val apps = pm.queryIntentActivities(intent, 0)
            .map { it.activityInfo.packageName to it.loadLabel(pm).toString() }
            .filter { it.first != packageName }.distinctBy { it.first }
            .sortedWith(compareByDescending<Pair<String, String>> { Games.isGame(pm, it.first) }.thenBy { it.second.lowercase() })
        AlertDialog.Builder(this)
            .setTitle("Escolha o jogo")
            .setItems(apps.map { it.second }.toTypedArray()) { _, i ->
                val (pkg, label) = apps[i]
                store.save(AutoMapper.generate(pkg, label))
                MapperService.instance?.reload(); renderProfiles(); toast("Perfil criado: $label")
            }.show()
    }

    private fun toast(m: String) = Toast.makeText(this, m, Toast.LENGTH_SHORT).show()
    private fun dp(v: Int) = (v * resources.displayMetrics.density + 0.5f).toInt()
}
