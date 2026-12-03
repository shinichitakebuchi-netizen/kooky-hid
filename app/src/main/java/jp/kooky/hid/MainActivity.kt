package jp.kooky.hid

import android.bluetooth.BluetoothAdapter
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.net.Uri
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import kotlinx.coroutines.delay
import kotlin.math.abs

private const val RELEASES_URL = "https://github.com/shinichitakebuchi-netizen/kooky-hid/releases/latest"

class MainActivity : ComponentActivity() {

    private val permLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { Hid.start(this) }

    private val discoverLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { Hid.start(this) }

    private val btReceiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) { Hid.onBluetoothChanged(this@MainActivity) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        registerReceiver(btReceiver, IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED), Context.RECEIVER_EXPORTED)
        val prefs = Settings.prefs(this)

        setContent {
            var st by remember { mutableStateOf(Settings.load(prefs)) }
            val update: (Settings) -> Unit = { n ->
                val tpChanged = n.trackpadHid != st.trackpadHid
                st = n; n.save(prefs)
                if (tpChanged && Hid.hasPermission(this)) Hid.setTrackpad(n.trackpadHid, this)
            }
            var tick by remember { mutableIntStateOf(0) }
            LaunchedEffect(Unit) { while (true) { delay(60_000); tick++ } }   // 移ろい用
            val light = remember(st.theme, tick) { Theme.isLight(st.theme) }
            val p = Ios.pal(light)
            SideEffect {
                // 縦横はアプリの中のボタンで決める（端末の自動回転がオフでも横にできる）
                // 横向き専用（左右どちらに倒しても正しい向きになる）
                val want = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                if (requestedOrientation != want) requestedOrientation = want
                val c = WindowCompat.getInsetsController(window, window.decorView)
                c.isAppearanceLightStatusBars = light
                c.isAppearanceLightNavigationBars = light
            }
            App(
                st = st, update = update, p = p, font = FontFamily.Default,
                askPermission = { requestPerms() },
                askDiscoverable = { askDiscoverable() },
                openBtSettings = { startActivity(Intent(android.provider.Settings.ACTION_BLUETOOTH_SETTINGS)) },
                openReleases = { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(RELEASES_URL))) },
            )
        }

        Hid.initTrackpad(Settings.load(prefs).trackpadHid)
        if (Hid.hasPermission(this)) Hid.start(this) else requestPerms()
    }

    // 音量ボタン（鍵を開いている間だけ）
    //  クリック：＋＝左クリック、−＝右クリック（押している間はボタンを押したまま＝ドラッグもできる）
    //  ⏎：＋＝⏎（押している間は iPad 側で連続入力）
    // 長押しを割り当てたボタン：押したときは待って、0.5秒より前に離したら「短く押す」、0.5秒たったら「長押し」
    private val volHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private val volLongFired = HashMap<Int, Boolean>()
    private val volLongRun = HashMap<Int, Runnable>()
    private val VOL_LONG_MS = 500L

    private fun runAct(a: Int, down: Boolean, first: Boolean): Boolean {
        when (a) {
            VolAct.NONE -> return false
            VolAct.CLICK -> if (first) Keys.volPress(1)
            VolAct.RCLICK -> if (first) Keys.volPress(2)
            VolAct.PAD -> if (first) Keys.fullPad = !Keys.fullPad
            else -> {
                val k = VolAct.key(a)
                if (k != 0) { if (first) Keys.down(k) else if (!down) Keys.up(k) }
                else if (first) { val sc = VolAct.shortcut(a); if (sc != null) Keys.combo(sc.first, sc.second) }
            }
        }
        return true
    }

    /** 短く押したとき（押して離す）。「使わない」ならふつうに音量を変える */
    private fun tapAct(a: Int, up: Boolean) {
        if (a == VolAct.NONE) {
            val am = getSystemService(android.media.AudioManager::class.java)
            am?.adjustStreamVolume(android.media.AudioManager.STREAM_MUSIC,
                if (up) android.media.AudioManager.ADJUST_RAISE else android.media.AudioManager.ADJUST_LOWER,
                android.media.AudioManager.FLAG_SHOW_UI)
            return
        }
        runAct(a, true, true); runAct(a, false, false)
    }

    private fun volAction(keyCode: Int, down: Boolean, repeat: Int): Boolean {
        val up = keyCode == android.view.KeyEvent.KEYCODE_VOLUME_UP
        val dn = keyCode == android.view.KeyEvent.KEYCODE_VOLUME_DOWN
        if (!up && !dn) return false
        val st = Settings.load(Settings.prefs(this))
        val a = if (up) st.volUp else st.volDn
        val la = if (up) st.volUpLong else st.volDnLong
        val first = down && repeat == 0
        if (la == 0) return runAct(a, down, first)   // 長押しなし：今まで通り押した瞬間に動く
        if (first) {
            volLongFired[keyCode] = false
            val r = Runnable { volLongFired[keyCode] = true; runAct(la, true, true) }
            volLongRun[keyCode] = r
            volHandler.postDelayed(r, VOL_LONG_MS)
        } else if (!down) {
            volLongRun.remove(keyCode)?.let { volHandler.removeCallbacks(it) }
            if (volLongFired[keyCode] == true) runAct(la, false, false)   // 長押しの動きを離す（⏎ などの押しっぱなしを終える）
            else tapAct(a, up)
            volLongFired[keyCode] = false
        }
        return true
    }

    override fun onKeyDown(keyCode: Int, event: android.view.KeyEvent): Boolean =
        volAction(keyCode, true, event.repeatCount) || super.onKeyDown(keyCode, event)

    override fun onKeyUp(keyCode: Int, event: android.view.KeyEvent): Boolean =
        volAction(keyCode, false, 0) || super.onKeyUp(keyCode, event)

    override fun onResume() {
        super.onResume()
        if (Hid.hasPermission(this)) Hid.start(this)
    }

    override fun onDestroy() {
        try { unregisterReceiver(btReceiver) } catch (_: Exception) {}
        if (isFinishing) { Keys.releaseAll(); Hid.stop() }
        super.onDestroy()
    }

    private fun requestPerms() {
        permLauncher.launch(
            arrayOf(
                android.Manifest.permission.BLUETOOTH_CONNECT,
                android.Manifest.permission.BLUETOOTH_ADVERTISE,
            )
        )
    }

    private fun askDiscoverable() {
        val i = Intent(BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE)
            .putExtra(BluetoothAdapter.EXTRA_DISCOVERABLE_DURATION, 120)
        try { discoverLauncher.launch(i) } catch (_: Exception) {}
    }
}

// ───────────────────────── 画面 ─────────────────────────

internal class Ui(val c: IosPal, val font: FontFamily, val buzz: () -> Unit) {
    // 前からの名前（ほかの画面で使っている）を、Apple風の色に対応させる
    val bg = c.grouped
    val text = c.ink
    val sub = c.ink3
    val line = c.sep
    val accent = c.tint
    val area = c.fill
    val raised = c.card
    val ok = c.green
    fun style(size: Int, color: Color = text, bold: Boolean = false) =
        TextStyle(color = color, fontSize = size.sp, fontFamily = font,
            fontWeight = if (bold) FontWeight.SemiBold else FontWeight.Normal, letterSpacing = (-0.2).sp)
}

@Composable
internal fun T(s: String, style: TextStyle, modifier: Modifier = Modifier) {
    androidx.compose.foundation.text.BasicText(s, modifier, style = style)
}

@Composable
private fun App(
    st: Settings, update: (Settings) -> Unit, p: IosPal, font: FontFamily,
    askPermission: () -> Unit, askDiscoverable: () -> Unit, openBtSettings: () -> Unit, openReleases: () -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    val vib by rememberUpdatedState(st.vibrate)
    val ui = Ui(p, font) { if (vib) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) }

    var showSettings by remember { mutableStateOf(false) }
    var showDevices by remember { mutableStateOf(false) }
    var showIpad by remember { mutableStateOf(false) }   // iPadの操作ボタンの帯
    // 「操作」タブはなくして、キーボードだけにした（タブの値は 1＝キー で固定）
    var tab by remember { mutableIntStateOf(1) }
    // 横向き：上の帯にタブを入れて、各画面を横に並べる
    val wide = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    Keys.jis = st.jis

    BackHandler(showSettings || showDevices) { showSettings = false; showDevices = false }

    Box(Modifier.fillMaxSize().background(ui.c.nav).systemBarsPadding()) {
        Column(Modifier.fillMaxSize().background(ui.c.kb)) {
            TopBar(ui, wide, tab, { tab = it }, showTyped = true, onStatus = { showDevices = true }, onSettings = { showSettings = true },
                onRotate = { update(st.copy(landscape = !st.landscape)) }, ipadOpen = showIpad, onIpad = { showIpad = !showIpad })
            if (Hid.status != Hid.Status.CONNECTED) {
                ConnectPanel(ui, askPermission, askDiscoverable, openBtSettings, onPick = { showDevices = true })
            }
            Box(Modifier.weight(1f).fillMaxWidth().background(ui.c.kb)) {
                when (tab) {
                    0 -> PadTab(ui, st, wide)
                    else -> KeysTab(ui, st, update, wide)
                }
            }
        }
        if (showDevices) DevicesSheet(ui, askDiscoverable) { showDevices = false }
        if (showSettings) SettingsScreen(ui, st, update, openReleases,
            startTest = { showSettings = false; tab = 1; KeyCalib.start() }) { showSettings = false }
    }
}

@Composable
private fun TopBar(ui: Ui, wide: Boolean, tab: Int, onTab: (Int) -> Unit, showTyped: Boolean, onStatus: () -> Unit, onSettings: () -> Unit, onRotate: () -> Unit,
                   ipadOpen: Boolean = false, onIpad: () -> Unit = {}) {
    // ネイビーのナビゲーションバー（高さは固定。打った文字が出てもキーボードの大きさが変わらない）
    Row(
        Modifier.fillMaxWidth().background(ui.c.nav).height(if (wide) 48.dp else 56.dp).padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val connected = Hid.status == Hid.Status.CONNECTED
        if (connected) {
            // 接続中：緑の点（タップで接続先）
            // 接続ボタン：押している間はトラックパッドモード、さっとタップで接続先
            val padOn = Keys.fullPad
            val onStatusNow by rememberUpdatedState(onStatus)
            val onIpadNow by rememberUpdatedState(onIpad)
            Row(
                Modifier.height(38.dp).clip(RoundedCornerShape(10.dp))
                    .background(if (padOn) ui.c.tint else ui.c.navFill)
                    .pointerInput(Unit) {
                        // タップ：接続先（トラックパッド中なら戻る）。トラックパッドの切り替えは音量ボタンに割り当てる
                        detectTapGestures(
                            onTap = { ui.buzz(); if (Keys.fullPad) Keys.fullPad = false else onStatusNow() },
                        )
                    }
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(9.dp).clip(CircleShape).background(if (padOn) Color.White else ui.c.green))
            }
            Spacer(Modifier.width(8.dp))
            if (tab == 1) {
                ShortcutRow(ui, short = true)
                Spacer(Modifier.width(8.dp))
            }
            val typed = Keys.typed
            if (showTyped) Row(
                Modifier.weight(1f).height(34.dp).shadow(1.dp, RoundedCornerShape(8.dp)).clip(RoundedCornerShape(8.dp))
                    .background(ui.c.navFill).padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (typed.isEmpty()) {
                    Spacer(Modifier.weight(1f))
                } else {
                    // 新しい文字が右端に来るように、後ろから切り出す
                    val shown = if (Keys.kana) Romaji.toKana(typed) else typed
                    T(shown.takeLast(if (wide) 50 else 20) + "▏", ui.style(16, ui.c.onNav), Modifier.weight(1f))
                    Box(
                        Modifier.size(20.dp).clip(CircleShape).background(ui.c.ink4)
                            .clickable { Keys.clearTyped() },
                        contentAlignment = Alignment.Center,
                    ) { T("×", ui.style(13, ui.c.navFill, true)) }
                }
            }
        } else {
            T("Duo", ui.style(21, ui.c.onNav, true))
            Spacer(Modifier.width(12.dp))
            Row(
                Modifier.weight(1f).clip(RoundedCornerShape(999.dp)).clickable { onStatus() }
                    .padding(horizontal = 6.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(8.dp).clip(CircleShape).background(ui.c.onNav.copy(alpha = 0.4f)))
                Spacer(Modifier.width(8.dp))
                T("未接続", ui.style(15, ui.c.onNav.copy(alpha = 0.8f)))
            }
        }
        Spacer(Modifier.width(4.dp))
        // iPadの操作（ホーム・アプリ切り替えなど）の帯を開く
        // 数字（テンキー）の面との切り替え
        if (connected) T(if (Keys.numMode) "ABC" else "123", ui.style(17, ui.c.tint),
            Modifier.clip(RoundedCornerShape(8.dp)).clickable { ui.buzz(); Keys.numMode = !Keys.numMode }
                .padding(horizontal = 10.dp, vertical = 8.dp))
        // iOS のツールバーと同じ、青い文字だけのボタン
        T("設定", ui.style(17, ui.c.tint),
            Modifier.clip(RoundedCornerShape(8.dp)).clickable { onSettings() }.padding(horizontal = 10.dp, vertical = 8.dp))
    }
}

/**
 * iPadの操作ボタン（iPadのキーボードショートカットを送る）。
 *  ホーム ⌘H／アプリ切替 ⌘Tab／検索 ⌘Space／Dock ⌘⌥D／スクショ ⌘⇧3／スクショ＋編集 ⌘⇧4／ウインドウを閉じる ⌘W
 *  「⌘長押し」は押している間だけ ⌘ を押しっぱなしにする（今のアプリのショートカット一覧が出る）
 */
@Composable
private fun IpadBar(ui: Ui, close: () -> Unit) {
    val cmd = HidKeys.CMD
    val items = listOf(
        "ホーム" to (cmd to HidKeys.letter('h')),
        "アプリ切替" to (cmd to HidKeys.TAB),
        "検索" to (cmd to HidKeys.SPACE),
        "Dock" to ((cmd or HidKeys.ALT) to HidKeys.letter('d')),
        "スクショ" to ((cmd or HidKeys.SHIFT) to 0x20),        // 3
        "スクショ＋編集" to ((cmd or HidKeys.SHIFT) to 0x21),   // 4
        "閉じる" to (cmd to HidKeys.letter('w')),
    )
    Row(
        Modifier.fillMaxWidth().background(ui.c.nav).horizontalScroll(rememberScrollState())
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        items.forEach { (label, k) ->
            Box(
                Modifier.padding(horizontal = 3.dp).height(36.dp).shadow(1.dp, RoundedCornerShape(8.dp))
                    .clip(RoundedCornerShape(8.dp)).background(ui.c.navFill)
                    .clickable { ui.buzz(); Keys.combo(k.first, k.second); close() }
                    .padding(horizontal = 14.dp),
                contentAlignment = Alignment.Center,
            ) { T(label, ui.style(15, ui.c.onNav)) }
        }
        // ⌘ を押している間だけ押しっぱなし → iPadにショートカットの一覧が出る
        HoldBox(ui, "⌘長押しで一覧", Modifier.padding(horizontal = 3.dp).height(42.dp).width(130.dp), 14,
            onDown = { Hid.keyboard(HidKeys.CMD, emptyList()) }, onUp = { Hid.keyboard(0, emptyList()) })
    }
}

@Composable
private fun ConnectPanel(
    ui: Ui, askPermission: () -> Unit, askDiscoverable: () -> Unit, openBtSettings: () -> Unit, onPick: () -> Unit,
) {
    Column(
        Modifier.fillMaxWidth().padding(12.dp).clip(RoundedCornerShape(14.dp)).background(ui.c.card).padding(16.dp)
    ) {
        if (Hid.message.isNotEmpty()) T(Hid.message, ui.style(15, ui.c.ink, true))
        Spacer(Modifier.height(10.dp))
        when (Hid.status) {
            Hid.Status.NO_PERMISSION -> Btn(ui, "許可する", Modifier.fillMaxWidth(), askPermission)
            Hid.Status.BT_OFF -> Btn(ui, "Bluetoothの設定を開く", Modifier.fillMaxWidth(), openBtSettings)
            Hid.Status.READY, Hid.Status.CONNECTING -> {
                T(
                    "はじめて：①「見つけてもらう」→ ② iPadの 設定＞Bluetooth で、このGalaxyをタップ\n" +
                        "2回目から：「接続先」からiPadを選ぶ",
                    ui.style(13, ui.sub),
                )
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Btn(ui, "見つけてもらう", Modifier.weight(1f), askDiscoverable)
                    Btn(ui, "接続先", Modifier.weight(1f), onPick)
                }
            }
            else -> {}
        }
    }
}

@Composable
internal fun Btn(ui: Ui, label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    // iOS の塗りボタン（ティントのネイビー）
    Box(
        modifier.height(44.dp).clip(RoundedCornerShape(12.dp)).background(ui.c.tint)
            .clickable { onClick() }.padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center,
    ) { T(label, ui.style(16, Color.White, true)) }
}

// ── 修飾キー ──
@Composable
private fun ModRow(ui: Ui, wide: Boolean) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = if (wide) 2.dp else 6.dp)) {
        listOf(
            HidKeys.CMD to "⌘ cmd", HidKeys.CTRL to "⌃ ctrl", HidKeys.ALT to "⌥ opt", HidKeys.SHIFT to "⇧ shift",
        ).forEach { (m, label) ->
            val s = Keys.mods[m] ?: Keys.OFF
            Box(
                Modifier.weight(1f).height(if (wide) 38.dp else 46.dp).padding(3.dp).clip(RoundedCornerShape(8.dp))
                    .background(if (s == Keys.OFF) ui.raised else ui.accent)
                    .then(if (s == Keys.LOCK) Modifier.border(2.dp, ui.text, RoundedCornerShape(8.dp)) else Modifier)
                    .clickable { ui.buzz(); Keys.tapMod(m) },
                contentAlignment = Alignment.Center,
            ) {
                T(
                    label + if (s == Keys.LOCK) " 固定" else "",
                    ui.style(14, if (s == Keys.OFF) ui.text else ui.bg, s != Keys.OFF),
                )
            }
        }
    }
}

@Composable
private fun Tabs(ui: Ui, tab: Int, onTab: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
        listOf("操作", "キー").forEachIndexed { i, name ->
            Column(
                Modifier.weight(1f).clickable { onTab(i) }.padding(top = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                T(name, ui.style(15, if (tab == i) ui.accent else ui.sub, tab == i))
                Spacer(Modifier.height(6.dp))
                Box(Modifier.fillMaxWidth().height(2.dp).background(if (tab == i) ui.accent else Color.Transparent))
            }
        }
    }
}

/** 押している間ずっと「押しっぱなし」を送るキー（長押しの連打はiPad側がやる） */
@Composable
private fun RowScope.Key(
    ui: Ui, label: String, code: Int, weight: Float = 1f, height: Int = 48, size: Int = 16, fill: Boolean = false,
) {
    val m = if (fill) Modifier.weight(weight).fillMaxHeight() else Modifier.weight(weight).height(height.dp)
    HoldBox(ui, label, m, size, onDown = { Keys.down(code) }, onUp = { Keys.up(code) })
}

@Composable
private fun HoldBox(
    ui: Ui, label: String, modifier: Modifier, size: Int = 16,
    onDown: () -> Unit, onUp: () -> Unit,
) {
    var pressed by remember { mutableStateOf(false) }
    val down by rememberUpdatedState(onDown)
    val up by rememberUpdatedState(onUp)
    Box(
        modifier.padding(3.dp).clip(RoundedCornerShape(8.dp))
            .background(if (pressed) ui.accent else ui.raised)
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    pressed = true; ui.buzz(); down()
                    waitForUpOrCancellation()
                    pressed = false; up()
                }
            },
        contentAlignment = Alignment.Center,
    ) { T(label, ui.style(size, if (pressed) ui.bg else ui.text)) }
}

// ── 操作タブ：トラックパッド＋矢印など ──
@Composable
private fun PadTab(ui: Ui, st: Settings, wide: Boolean) {
    if (wide) {
        // 横向き：左にトラックパッド、右にショートカットと矢印
        Row(Modifier.fillMaxSize().padding(horizontal = 6.dp, vertical = 2.dp)) {
            Column(Modifier.weight(1f).fillMaxHeight()) {
                Trackpad(ui, st, Modifier.weight(1f).fillMaxWidth().padding(3.dp))
                ClickRow(ui, 38)
            }
            Column(Modifier.weight(1f).fillMaxHeight()) {
                ShortcutRow(ui)
                NavRows(ui, fill = true, rowModifier = { Modifier.fillMaxWidth().weight(1f) })
            }
        }
    } else {
        Column(Modifier.fillMaxSize().padding(horizontal = 6.dp)) {
            Trackpad(ui, st, Modifier.weight(1f).fillMaxWidth().padding(3.dp))
            ClickRow(ui, 44)
            ShortcutRow(ui)
            NavRows(ui, fill = false, rowModifier = { Modifier.fillMaxWidth() })
            Spacer(Modifier.height(4.dp))
        }
    }
}

@Composable
private fun ClickRow(ui: Ui, h: Int) {
    Row(Modifier.fillMaxWidth()) {
        HoldBox(ui, "クリック", Modifier.weight(2f).height(h.dp), 14, { Keys.buttonDown(1) }, { Keys.buttonUp(1) })
        HoldBox(ui, "右クリック", Modifier.weight(1f).height(h.dp), 14, { Keys.buttonDown(2) }, { Keys.buttonUp(2) })
    }
}

/** 矢印などの2段。rowModifier は Column の中で呼ぶ（weight を使えるように） */
@Composable
private fun androidx.compose.foundation.layout.ColumnScope.NavRows(
    ui: Ui, fill: Boolean, rowModifier: androidx.compose.foundation.layout.ColumnScope.() -> Modifier,
) {
    Row(rowModifier()) {
        Key(ui, "esc", HidKeys.ESC, size = 14, fill = fill)
        Key(ui, "tab", HidKeys.TAB, size = 14, fill = fill)
        Key(ui, "↑", HidKeys.UP, size = 20, fill = fill)
        Key(ui, "del", HidKeys.DELETE, size = 14, fill = fill)
        Key(ui, "⌫", HidKeys.BACKSPACE, size = 18, fill = fill)
    }
    Row(rowModifier()) {
        Key(ui, "F2", HidKeys.F2, size = 14, fill = fill)
        Key(ui, "←", HidKeys.LEFT, size = 20, fill = fill)
        Key(ui, "↓", HidKeys.DOWN, size = 20, fill = fill)
        Key(ui, "→", HidKeys.RIGHT, size = 20, fill = fill)
        Key(ui, "⏎", HidKeys.ENTER, size = 18, fill = fill)
    }
}

@Composable
private fun ShortcutRow(ui: Ui, short: Boolean = false) {
    val all = listOf(
        "すべて選択" to (HidKeys.CMD to HidKeys.letter('a')),
        "コピー" to (HidKeys.CMD to HidKeys.letter('c')),
        "ペースト" to (HidKeys.CMD to HidKeys.letter('v')),
        "カット" to (HidKeys.CMD to HidKeys.letter('x')),
        "取り消す" to (HidKeys.CMD to HidKeys.letter('z')),
        "やり直す" to ((HidKeys.CMD or HidKeys.SHIFT) to HidKeys.letter('z')),
        "検索" to (HidKeys.CMD to HidKeys.letter('f')),
        "太字" to (HidKeys.CMD to HidKeys.letter('b')),
        "入力切替" to (HidKeys.CTRL to HidKeys.SPACE),
        "アプリ切替" to (HidKeys.CMD to HidKeys.TAB),
    )
    // 上の帯：「すべて選択・コピー・ペースト」が見えていて、横にスライドすると iPad の操作（ホーム・アプリ切替など）
    val cmd = HidKeys.CMD
    val ipad = listOf(
        "ホーム" to (cmd to HidKeys.letter('h')),
        "アプリ切替" to (cmd to HidKeys.TAB),
        "検索" to (cmd to HidKeys.SPACE),
        "Dock" to ((cmd or HidKeys.ALT) to HidKeys.letter('d')),
        "スクリーンショット" to ((cmd or HidKeys.SHIFT) to 0x20),
        "スクリーンショットを編集" to ((cmd or HidKeys.SHIFT) to 0x21),
        "閉じる" to (cmd to HidKeys.letter('w')),
    )
    val items = if (short) all.take(3) + ipad else all
    // 見える幅は「ペースト」の右端まで（ホームなどは横にスライドしたときだけ出る）
    var visW by remember { mutableIntStateOf(0) }
    val dens = androidx.compose.ui.platform.LocalDensity.current.density
    Row((if (short) (if (visW > 0) Modifier.width((visW / dens).dp) else Modifier.widthIn(max = 260.dp))
            .clip(RoundedCornerShape(8.dp)).horizontalScroll(rememberScrollState())
        else Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())).padding(vertical = 2.dp)) {
        items.forEachIndexed { idx, (label, k) ->
            // 上の帯では iPhone のキーと同じ白い角丸ボタン
            Box(
                Modifier
                    .then(if (short && idx == 2 && visW == 0) Modifier.onGloballyPositioned {
                        visW = (it.positionInParent().x + it.size.width + 3 * dens).toInt()
                    } else Modifier)
                    .padding(horizontal = 3.dp).height(34.dp).shadow(1.dp, RoundedCornerShape(8.dp))
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (short) ui.c.navFill else ui.c.card)
                    .clickable { ui.buzz(); Keys.combo(k.first, k.second) }
                    .padding(horizontal = 14.dp),
                contentAlignment = Alignment.Center,
            ) { T(label, ui.style(15, if (short) ui.c.onNav else ui.c.ink)) }
        }
    }
}

@Composable
private fun Trackpad(ui: Ui, st: Settings, modifier: Modifier) {
    val dens = LocalDensity.current.density
    val speed by rememberUpdatedState(st.pointerSpeed)
    val scrollSpeed by rememberUpdatedState(st.scrollSpeed)
    val invert by rememberUpdatedState(st.scrollInvert)
    Box(
        modifier.clip(RoundedCornerShape(14.dp)).background(ui.area)
            .border(1.dp, ui.line.copy(alpha = 0.6f), RoundedCornerShape(14.dp))
            .pointerInput(Unit) {
                val slop = 10f * dens
                awaitEachGesture {
                    val first = awaitFirstDown(requireUnconsumed = false)
                    val t0 = first.uptimeMillis
                    var tEnd = t0
                    var moved = 0f
                    var maxFingers = 1
                    var accX = 0f; var accY = 0f; var accS = 0f
                    while (true) {
                        val ev = awaitPointerEvent()
                        val downs = ev.changes.filter { it.pressed }
                        ev.changes.forEach { tEnd = maxOf(tEnd, it.uptimeMillis) }
                        if (downs.isEmpty()) break
                        if (downs.size > maxFingers) maxFingers = downs.size
                        if (downs.size >= 2) {
                            // 2本指：スクロール
                            val dy = downs.map { it.position.y - it.previousPosition.y }.average().toFloat()
                            moved += abs(dy)
                            accS += dy / dens * scrollSpeed
                            val stepDp = 12f
                            val steps = (accS / stepDp).toInt()
                            if (steps != 0) {
                                accS -= steps * stepDp
                                Keys.scroll(if (invert) steps else -steps)
                            }
                        } else if (maxFingers == 1) {
                            // 1本指：ポインタを動かす
                            val c = downs[0]
                            val dx = c.position.x - c.previousPosition.x
                            val dy = c.position.y - c.previousPosition.y
                            moved += abs(dx) + abs(dy)
                            accX += dx / dens * speed
                            accY += dy / dens * speed
                            val ix = accX.toInt(); val iy = accY.toInt()
                            accX -= ix; accY -= iy
                            Keys.move(ix, iy)
                        }
                        ev.changes.forEach { it.consume() }
                    }
                    if (moved < slop && tEnd - t0 < 300) {
                        ui.buzz()
                        Keys.click(if (maxFingers >= 2) 2 else 1)   // 1本指タップ＝クリック、2本指タップ＝右クリック
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        T("トラックパッド\n1本指：動かす・タップでクリック\n2本指：スクロール・タップで右クリック\nドラッグ：下の「クリック」を押しながら動かす",
            ui.style(12, ui.sub.copy(alpha = 0.6f)))
    }
}

// ── キータブ：キーボード ──
// ── 接続先 ──
@Composable
private fun DevicesSheet(ui: Ui, askDiscoverable: () -> Unit, close: () -> Unit) {
    val list = remember { Hid.pairedDevices() }
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.5f)).clickable { close() }) {
        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                .clip(RoundedCornerShape(topStart = 14.dp, topEnd = 14.dp)).background(ui.c.grouped)
                .pointerInput(Unit) { detectTapGestures { } }.padding(18.dp)
        ) {
            T("接続先", ui.style(20, ui.c.ink, true))
            Spacer(Modifier.height(4.dp))
            T("ペアリング済みの端末からiPadを選んでください。出てこないときは「見つけてもらう」を押して、iPadの 設定＞Bluetooth からこのGalaxyをタップします。",
                ui.style(12, ui.sub))
            Spacer(Modifier.height(10.dp))
            Column(Modifier.height(200.dp).clip(RoundedCornerShape(14.dp)).background(ui.c.card)
                .verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
                if (list.isEmpty()) T("ペアリング済みの端末がありません", ui.style(14, ui.sub))
                list.forEach { d ->
                    Row(
                        Modifier.fillMaxWidth().clickable { Hid.connectTo(d.address); close() }.padding(vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        T(d.name, ui.style(16), Modifier.weight(1f))
                        if (Hid.hostName == d.name) T("接続中", ui.style(13, ui.ok))
                    }
                    Box(Modifier.fillMaxWidth().height(0.5.dp).background(ui.c.sep))
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Btn(ui, "見つけてもらう", Modifier.weight(1f)) { askDiscoverable(); close() }
                if (Hid.connected) Btn(ui, "切断", Modifier.weight(1f)) { Keys.releaseAll(); Hid.disconnect(); close() }
            }
        }
    }
}

/** 音量ボタンに割り当てられる動き */
internal object VolAct {
    const val NONE = 0; const val CLICK = 1; const val RCLICK = 2; const val PAD = 15
    val names = listOf(
        "使わない（ふつうの音量）", "クリック", "右クリック", "⏎ エンター", "⌫ 削除", "スペース", "tab", "esc",
        "かな／英数の切り替え", "コピー（⌘C）", "ペースト（⌘V）", "取り消す（⌘Z）", "↑", "↓", "ホーム画面（⌘H）",
        "トラックパッドの切り替え",
    )
    fun key(a: Int): Int = when (a) {
        3 -> HidKeys.ENTER; 4 -> HidKeys.BACKSPACE; 5 -> HidKeys.SPACE; 6 -> HidKeys.TAB; 7 -> HidKeys.ESC
        12 -> HidKeys.UP; 13 -> HidKeys.DOWN; else -> 0
    }
    fun shortcut(a: Int): Pair<Int, Int>? = when (a) {
        8 -> HidKeys.CTRL to HidKeys.SPACE
        9 -> HidKeys.CMD to HidKeys.letter('c')
        10 -> HidKeys.CMD to HidKeys.letter('v')
        11 -> HidKeys.CMD to HidKeys.letter('z')
        14 -> HidKeys.CMD to HidKeys.letter('h')
        else -> null
    }
    fun name(a: Int) = names.getOrElse(a) { names[0] }
    fun longName(a: Int) = if (a == 0) "なし" else name(a)
}

// ── 設定（iOS の設定アプリと同じ、グループ分けしたカードの形。横向きなので左右2列） ──
@Composable
private fun SettingsScreen(ui: Ui, st: Settings, update: (Settings) -> Unit, openReleases: () -> Unit, startTest: () -> Unit, close: () -> Unit) {
  // スライダーや選択肢は、触って変わってしまわないよう、行をタップして開く別のページで変える
  var page by remember { mutableStateOf("") }
  if (page.isNotEmpty()) { SettingsPage(ui, st, update, page) { page = "" }; return }
  // 下の画面のキーに触れないよう、タップをここで受け止める
  Box(Modifier.fillMaxSize().background(ui.c.grouped).pointerInput(Unit) { detectTapGestures { } }) {
    Column(Modifier.fillMaxSize()) {
        // ナビゲーションバー
        Row(
            Modifier.fillMaxWidth().height(52.dp).padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            T("設定", ui.style(30, ui.c.ink, true), Modifier.weight(1f))
            T("完了", ui.style(17, ui.c.tint, true),
                Modifier.clip(RoundedCornerShape(8.dp)).clickable { close() }.padding(horizontal = 8.dp, vertical = 6.dp))
        }
        Box(Modifier.fillMaxWidth().height(0.5.dp).background(ui.c.sep))
        Row(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
            // ── 左の列：キーボード ──
            Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(end = 8.dp)) {
                Section(ui, "キーボード")
                Group(ui) {
                    ToggleRow(ui, "左右に分ける（親指打ち）", st.split) { update(st.copy(split = it)) }
                    if (st.split) { Sep(ui); ToggleRow(ui, "分割も40%配列にする", st.split40) { update(st.copy(split40 = it)) } }
                    Sep(ui)
                    NavRow(ui, "真ん中のすき間", String.format("%.1f", st.splitGap)) { page = "gap" }
                    Sep(ui)
                    NavRow(ui, "音量＋ボタン", VolAct.name(st.volUp)) { page = "volUp" }
                    Sep(ui)
                    NavRow(ui, "音量−ボタン", VolAct.name(st.volDn)) { page = "volDn" }
                    Sep(ui)
                    NavRow(ui, "音量＋の長押し", VolAct.longName(st.volUpLong)) { page = "volUpLong" }
                    Sep(ui)
                    NavRow(ui, "音量−の長押し", VolAct.longName(st.volDnLong)) { page = "volDnLong" }
                    Sep(ui)
                    SegRow(ui, "iPad側の配列", listOf("US", "JIS"), if (st.jis) 1 else 0) { update(st.copy(jis = it == 1)) }
                }
                Foot(ui, "音量ボタンには、クリックやエンター、トラックパッド（押している間）などを割り当てられます。配列は、iPadがDuoをどちらの配列として受け取っているかに合わせます。左上の緑の点のボタンを長押しすると、iPadの操作（ホーム・アプリ切替など）が開きます。音量ボタンに「トラックパッドの切り替え」を割り当てると、キーボード全体がトラックパッドになります。")

                Section(ui, "なぞってポインタ")
                Group(ui) {
                    ToggleRow(ui, "文字の段と真ん中をなぞるとポインタ", st.fusion) { update(st.copy(fusion = it)) }
                    Sep(ui)
                    NavRow(ui, "なぞる判定", "距離 ${String.format("%.0f", st.padSlop)}・${String.format("%.1f", st.padGuard)}秒") { page = "slop" }
                }
                Foot(ui, "真ん中の空白や文字の段をなぞるとポインタ。なぞっている間は、左右の端にクリックのボタンが出ます。")

                Spacer(Modifier.height(30.dp))
            }
            // ── 右の列：ポインタ・画面・アプリ ──
            Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(start = 8.dp)) {
                Section(ui, "ポインタ・スクロール")
                Group(ui) {
                    NavRow(ui, "ポインタの速さ", String.format("%.1f", st.pointerSpeed)) { page = "pointer" }
                    Sep(ui)
                    NavRow(ui, "スクロールの速さ", String.format("%.1f", st.scrollSpeed)) { page = "pointer" }
                    Sep(ui)
                    ToggleRow(ui, "スクロールの向きを逆にする", st.scrollInvert) { update(st.copy(scrollInvert = it)) }
                }

                Section(ui, "画面")
                Group(ui) {
                    val modes = listOf(Theme.LIGHT, Theme.DARK, Theme.SHIFT)
                    SegRow(ui, "表示", listOf("ライト", "ダーク", "自動"), modes.indexOf(st.theme).coerceAtLeast(0)) {
                        update(st.copy(theme = modes[it]))
                    }
                    Sep(ui)
                    ToggleRow(ui, "振動", st.vibrate) { update(st.copy(vibrate = it)) }
                }
                Foot(ui, "「自動」は日の出・日の入りでライトとダークを切り替えます。")

                Section(ui, "接続・アプリ")
                Group(ui) {
                    LinkRow(ui, "前回の接続先を忘れる") { Hid.forgetHost() }
                    Sep(ui)
                    LinkRow(ui, "アップデート（最新版を開く）", openReleases)
                    Sep(ui)
                    ValueRow(ui, "バージョン", BuildConfigLite.versionName(ui))
                }
                Spacer(Modifier.height(30.dp))
            }
        }
    }
  }
}

/** 設定の中の別のページ（スライダー・選択肢） */
@Composable
private fun SettingsPage(ui: Ui, st: Settings, update: (Settings) -> Unit, page: String, back: () -> Unit) {
    val title = when (page) {
        "gap" -> "真ん中のすき間"; "volUp" -> "音量＋ボタン"; "volDn" -> "音量−ボタン"
        "volUpLong" -> "音量＋の長押し"; "volDnLong" -> "音量−の長押し"
        "slop" -> "なぞる判定"; else -> "ポインタ・スクロールの速さ"
    }
    Box(Modifier.fillMaxSize().background(ui.c.grouped).pointerInput(Unit) { detectTapGestures { } }) {
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth().height(52.dp).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                T("‹ 設定", ui.style(17, ui.c.tint),
                    Modifier.clip(RoundedCornerShape(8.dp)).clickable { back() }.padding(horizontal = 8.dp, vertical = 6.dp))
                T(title, ui.style(17, ui.c.ink, true), Modifier.padding(start = 16.dp))
            }
            Box(Modifier.fillMaxWidth().height(0.5.dp).background(ui.c.sep))
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 80.dp)) {
                when (page) {
                    "gap" -> {
                        Section(ui, "分割のとき")
                        Group(ui) { SliderRow(ui, "真ん中のすき間（キー何個分か）", st.splitGap, 0.5f..8f) { update(st.copy(splitGap = it)) } }
                    }
                    "volUp", "volDn", "volUpLong", "volDnLong" -> {
                        val long = page.endsWith("Long")
                        Section(ui, if (long) "0.5秒押し続けたときの動き" else "押したときの動き")
                        Group(ui) {
                            val cur = when (page) { "volUp" -> st.volUp; "volDn" -> st.volDn; "volUpLong" -> st.volUpLong; else -> st.volDnLong }
                            VolAct.names.forEachIndexed { i, n0 ->
                                val n = if (long && i == 0) "なし" else n0
                                if (i > 0) Sep(ui)
                                Row(
                                    Modifier.fillMaxWidth().heightIn(min = 46.dp)
                                        .clickable { update(when (page) {
                                            "volUp" -> st.copy(volUp = i); "volDn" -> st.copy(volDn = i)
                                            "volUpLong" -> st.copy(volUpLong = i); else -> st.copy(volDnLong = i) }) }
                                        .padding(end = 16.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    T(n, ui.style(16), Modifier.weight(1f))
                                    if (i == cur) T("✓", ui.style(17, ui.c.tint, true))
                                }
                            }
                        }
                        Foot(ui, if (long) "長押しを割り当てると、短く押したときの動きは指を離したときに送ります。" else "⏎・⌫・スペース・矢印は、押している間 iPad 側で連続入力になります。")
                    }
                    "slop" -> {
                        Section(ui, "なぞってポインタ")
                        Group(ui) {
                            SliderRow(ui, "なぞったと判定する距離", st.padSlop, 6f..40f) { update(st.copy(padSlop = it)) }
                            Sep(ui)
                            SliderRow(ui, "打ったあとポインタにしない時間（秒）", st.padGuard, 0f..1.5f) { update(st.copy(padGuard = it)) }
                        }
                        Foot(ui, "距離を大きくするほど、速く打ったときにポインタが出にくくなります。")
                    }
                    else -> {
                        Section(ui, "ポインタ・スクロール")
                        Group(ui) {
                            SliderRow(ui, "ポインタの速さ", st.pointerSpeed, 0.5f..4f) { update(st.copy(pointerSpeed = it)) }
                            Sep(ui)
                            SliderRow(ui, "スクロールの速さ", st.scrollSpeed, 0.3f..3f) { update(st.copy(scrollSpeed = it)) }
                        }
                    }
                }
                Spacer(Modifier.height(30.dp))
            }
        }
    }
}

@Composable
private fun NavRow(ui: Ui, label: String, value: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 46.dp).clickable { onClick() }.padding(end = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        T(label, ui.style(16), Modifier.weight(1f))
        T(value, ui.style(16, ui.c.ink4))
        Spacer(Modifier.width(8.dp))
        T("›", ui.style(20, ui.c.ink4))
    }
}

/** バージョン名（BuildConfig を使わずに取る） */
private object BuildConfigLite {
    @Composable
    fun versionName(@Suppress("UNUSED_PARAMETER") ui: Ui): String {
        val ctx = androidx.compose.ui.platform.LocalContext.current
        return try { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: "" } catch (_: Exception) { "" }
    }
}

@Composable
private fun Section(ui: Ui, title: String) {
    // iOS のグループの見出し（小さい灰色の文字）
    T(title, ui.style(13, ui.c.ink3), Modifier.padding(start = 16.dp, top = 22.dp, bottom = 7.dp))
}

@Composable
private fun Group(ui: Ui, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(ui.c.card).padding(start = 16.dp)) {
        content()
    }
}

@Composable
private fun Sep(ui: Ui) { Box(Modifier.fillMaxWidth().height(0.5.dp).background(ui.c.sep)) }

@Composable
private fun Foot(ui: Ui, t: String) { T(t, ui.style(13, ui.c.ink3), Modifier.padding(start = 16.dp, end = 16.dp, top = 7.dp)) }

@Composable
private fun Note(ui: Ui, t: String) { T(t, ui.style(12, ui.sub), Modifier.padding(bottom = 6.dp)) }

@Composable
private fun ValueRow(ui: Ui, label: String, value: String) {
    Row(Modifier.fillMaxWidth().heightIn(min = 46.dp).padding(end = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        T(label, ui.style(16), Modifier.weight(1f))
        T(value, ui.style(16, ui.c.ink4))
    }
}

@Composable
private fun LinkRow(ui: Ui, label: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 46.dp).clickable { onClick() }.padding(end = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) { T(label, ui.style(16, ui.c.tint)) }
}

@Composable
private fun ToggleRow(ui: Ui, label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    // iOS のスイッチ（オンは緑）
    Row(
        Modifier.fillMaxWidth().heightIn(min = 46.dp).clickable { onChange(!checked) }.padding(end = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        T(label, ui.style(16), Modifier.weight(1f))
        Box(
            Modifier.width(51.dp).height(31.dp).clip(RoundedCornerShape(16.dp))
                .background(if (checked) ui.c.green else ui.c.fill).padding(2.dp),
            contentAlignment = if (checked) Alignment.CenterEnd else Alignment.CenterStart,
        ) { Box(Modifier.size(27.dp).shadow(2.dp, CircleShape).clip(CircleShape).background(Color.White)) }
    }
}

@Composable
private fun SliderRow(ui: Ui, label: String, value: Float, range: ClosedFloatingPointRange<Float>, onChange: (Float) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(top = 10.dp, end = 16.dp)) {
        Row {
            T(label, ui.style(16), Modifier.weight(1f))
            T(String.format("%.1f", value), ui.style(16, ui.c.ink4))
        }
        Slider(
            value = value, onValueChange = onChange, valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = Color.White, activeTrackColor = ui.c.tint, inactiveTrackColor = ui.c.fill,
            ),
        )
    }
}

@Composable
private fun SegRow(ui: Ui, label: String, options: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    // iOS のセグメントコントロール
    Row(Modifier.fillMaxWidth().heightIn(min = 50.dp).padding(end = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        T(label, ui.style(16), Modifier.weight(1f))
        Row(Modifier.clip(RoundedCornerShape(9.dp)).background(ui.c.fill).padding(2.dp)) {
            options.forEachIndexed { i, o ->
                val on = i == selected
                Box(
                    Modifier.height(30.dp).widthIn(min = 56.dp)
                        .then(if (on) Modifier.shadow(2.dp, RoundedCornerShape(7.dp)) else Modifier)
                        .clip(RoundedCornerShape(7.dp)).background(if (on) ui.c.card else Color.Transparent)
                        .clickable { onSelect(i) }.padding(horizontal = 12.dp),
                    contentAlignment = Alignment.Center,
                ) { T(o, ui.style(14, ui.c.ink, on)) }
            }
        }
    }
}

internal fun signed(v: Int) = if (v > 0) "+$v" else "$v"
