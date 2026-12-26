package app.padmapper

import android.accessibilityservice.AccessibilityService
import android.hardware.display.DisplayManager
import android.hardware.input.InputManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.DisplayMetrics
import android.view.Display
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.accessibility.AccessibilityEvent
import android.view.inputmethod.InputMethodManager
import android.widget.Toast

class MapperService : AccessibilityService() {
    companion object {
        @Volatile var instance: MapperService? = null
        @Volatile var lastInput: String = ""
        @Volatile var lastWindow: String = ""
    }

    lateinit var store: Store
        private set
    private lateinit var touch: TouchEngine
    private lateinit var engine: InputEngine
    private val h = Handler(Looper.getMainLooper())
    private var bubble: Bubble? = null
    private var editor: Editor? = null
    private var im: InputManager? = null
    private var launcherPkgs: Set<String> = emptySet()
    private var imePkgs: Set<String> = emptySet()
    private var lastAxisLog = 0L

    var currentPkg: String? = null
        private set
    var currentProfile: Profile? = null
        private set
    var paused = false
        private set
    var pads: List<Pad> = emptyList()
        private set

    private val deviceListener = object : InputManager.InputDeviceListener {
        override fun onInputDeviceAdded(deviceId: Int) = refreshPads()
        override fun onInputDeviceRemoved(deviceId: Int) = refreshPads()
        override fun onInputDeviceChanged(deviceId: Int) = refreshPads()
    }

    // ---------- ciclo de vida ----------
    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        store = Store(this)
        AutoMapper.migrate(this)
        touch = TouchEngine(this) { screen() }
        engine = InputEngine(touch) { screen() }
        bubble = Bubble(this)
        im = getSystemService(InputManager::class.java)
        im?.registerInputDeviceListener(deviceListener, h)
        cacheSystemPackages()
        refreshPads()
        toast("PadMapper ativo")
    }

    override fun onInterrupt() { engine.releaseAll() }

    override fun onUnbind(intent: android.content.Intent?): Boolean {
        engine.profile = null
        editor?.dismiss()
        editor = null
        bubble?.hide()
        applyMotionSources(false)
        im?.unregisterInputDeviceListener(deviceListener)
        instance = null
        return super.onUnbind(intent)
    }

    private fun cacheSystemPackages() {
        val pm = packageManager
        val home = android.content.Intent(android.content.Intent.ACTION_MAIN)
            .addCategory(android.content.Intent.CATEGORY_HOME)
        launcherPkgs = pm.queryIntentActivities(home, 0).map { it.activityInfo.packageName }.toSet()
        imePkgs = (getSystemService(InputMethodManager::class.java)?.enabledInputMethodList ?: emptyList())
            .map { it.packageName }.toSet()
    }

    // ---------- detecção de jogo em primeiro plano ----------
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null || event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = event.packageName?.toString() ?: return
        lastWindow = pkg + " " + (event.className ?: "")
        if (pkg == packageName || pkg in imePkgs || Games.isNoise(pkg)) return
        // Diálogos/popups/janelas flutuantes têm className do framework; só atividades reais trocam o "jogo atual".
        val cn = event.className?.toString().orEmpty()
        if (cn.startsWith("android.") || cn.startsWith("androidx.") || cn.startsWith("com.android.internal")) return
        setForeground(pkg)
    }

    private fun setForeground(pkg: String) {
        if (pkg == currentPkg) return
        if (pkg in launcherPkgs) { currentPkg = null; applyProfile(null); return }
        val saved = store.profile(pkg)
        if (saved == null && pkg in Games.nativePad) { currentPkg = null; applyProfile(null); return }
        val isGame = saved != null || Games.isGame(packageManager, pkg)
        if (!isGame) {
            // Sobreposições do sistema (Game Turbo/MIUI/Xiaomi) não tiram o jogo do primeiro plano.
            if (pkg.startsWith("com.miui.") || pkg.startsWith("com.xiaomi.")) return
            currentPkg = null; applyProfile(null); return
        }
        currentPkg = pkg
        var p = saved
        if (p == null && store.autoMap) {
            p = AutoMapper.forPackage(packageManager, pkg)
            store.save(p)
            toast("Mapeamento automático criado: ${p.label}")
        }
        applyProfile(p)
    }

    /** Reaplica o perfil salvo do jogo atual (após editar, importar, ligar/desligar). */
    fun reload() {
        val pkg = currentPkg
        applyProfile(if (pkg != null) store.profile(pkg) else null)
    }

    private fun applyProfile(p: Profile?) {
        currentProfile = p
        val off = p != null && store.isDisabled(p.pkg)
        engine.profile = if (p != null && store.enabled && !paused && !off) p else null
        updateMotionAndBubble()
    }

    // ---------- controles conectados ----------
    private fun refreshPads() {
        pads = Controllers.all()
        cfgCache.clear()
        updateMotionAndBubble()
    }

    private val cfgCache = HashMap<Int, Pair<Long, DeviceCfg>>()

    /** Config por controle com cache de 1 s (evita ler preferências a cada evento de eixo). */
    private fun padCfg(deviceId: Int): DeviceCfg {
        val now = System.currentTimeMillis()
        cfgCache[deviceId]?.let { if (now - it.first < 1000) return it.second }
        val d = InputDevice.getDevice(deviceId) ?: return DeviceCfg()
        val c = store.device(d.descriptor)
        cfgCache[deviceId] = now to c
        return c
    }

    private fun updateMotionAndBubble() {
        val mapping = engine.profile
        applyMotionSources(mapping != null && mapping.needsMotion && pads.isNotEmpty())
        if (currentProfile != null && store.enabled) bubble?.show(paused || engine.profile == null) else bubble?.hide()
    }

    /** Android 14+: recebe os analógicos pelo serviço (eles deixam de ir ao jogo enquanto mapeamos). */
    private fun applyMotionSources(on: Boolean) {
        if (Build.VERSION.SDK_INT < 34) return
        val info = serviceInfo ?: return
        val wanted = if (on) InputDevice.SOURCE_JOYSTICK else 0
        if (info.motionEventSources == wanted) return
        info.motionEventSources = wanted
        serviceInfo = info
    }

    // ---------- entrada ----------
    private fun isPadSource(ev: KeyEvent): Boolean {
        val s = ev.source
        val gp = (s and InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD ||
            (s and InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK
        if (gp) return true
        return (s and InputDevice.SOURCE_DPAD) == InputDevice.SOURCE_DPAD &&
            Controllers.isPad(InputDevice.getDevice(ev.deviceId))
    }

    private fun remap(code: Int, c: DeviceCfg): Int = when {
        c.swapAB && code == KeyEvent.KEYCODE_BUTTON_A -> KeyEvent.KEYCODE_BUTTON_B
        c.swapAB && code == KeyEvent.KEYCODE_BUTTON_B -> KeyEvent.KEYCODE_BUTTON_A
        c.swapXY && code == KeyEvent.KEYCODE_BUTTON_X -> KeyEvent.KEYCODE_BUTTON_Y
        c.swapXY && code == KeyEvent.KEYCODE_BUTTON_Y -> KeyEvent.KEYCODE_BUTTON_X
        else -> code
    }

    override fun onKeyEvent(event: KeyEvent): Boolean {
        if (!isPadSource(event)) return false
        val action = event.action
        if (action != KeyEvent.ACTION_DOWN && action != KeyEvent.ACTION_UP) return false
        val cfg = padCfg(event.deviceId)
        val code = remap(event.keyCode, cfg)
        lastInput = "Botão ${Labels.key(code, Family.XBOX)} (${event.keyCode}) " +
            (if (action == KeyEvent.ACTION_DOWN) "pressionado" else "solto")
        editor?.let { ed ->                       // modo aprender: o botão vira o "armado" do editor
            if (action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) ed.armKey(code)
            return true
        }
        if (!engine.active) return false
        engine.cfg = cfg
        return engine.key(code, action == KeyEvent.ACTION_DOWN)
    }

    override fun onMotionEvent(event: MotionEvent) {
        if ((event.source and InputDevice.SOURCE_JOYSTICK) != InputDevice.SOURCE_JOYSTICK) return
        val now = System.currentTimeMillis()
        if (now - lastAxisLog > 250) {
            lastAxisLog = now
            lastInput = "Analógicos E(%.2f, %.2f) D(%.2f, %.2f)".format(
                event.getAxisValue(MotionEvent.AXIS_X), event.getAxisValue(MotionEvent.AXIS_Y),
                event.getAxisValue(MotionEvent.AXIS_Z), event.getAxisValue(MotionEvent.AXIS_RZ)
            )
        }
        if (editor != null || !engine.active) return
        engine.cfg = padCfg(event.deviceId)
        engine.axes(event)
    }

    // ---------- interface ----------
    fun togglePause() {
        paused = !paused
        toast(if (paused) "Mapeamento pausado" else "Mapeamento retomado")
        reload()
    }

    fun openEditor() {
        val p = currentProfile ?: return
        if (editor != null) return
        engine.profile = null                       // solta tudo enquanto edita
        applyMotionSources(false)
        val fam = pads.firstOrNull()?.family ?: Family.GENERIC
        editor = Editor(this, p, fam).also { it.show() }
    }

    fun editorClosed() {
        editor = null
        reload()
    }

    fun toast(msg: String) = h.post { Toast.makeText(applicationContext, msg, Toast.LENGTH_SHORT).show() }

    @Suppress("DEPRECATION")
    fun screen(): IntArray {
        val d = getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY)
        val m = DisplayMetrics()
        d.getRealMetrics(m)
        return intArrayOf(m.widthPixels, m.heightPixels)
    }
}
