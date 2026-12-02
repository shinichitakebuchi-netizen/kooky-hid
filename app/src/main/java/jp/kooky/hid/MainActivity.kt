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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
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
            val update: (Settings) -> Unit = { n -> st = n; n.save(prefs) }
            var tick by remember { mutableIntStateOf(0) }
            LaunchedEffect(Unit) { while (true) { delay(60_000); tick++ } }   // 移ろい用
            val light = remember(st.theme, tick) { Theme.isLight(st.theme) }
            val p = Theme.palette(light, st.accent)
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
                st = st, update = update, p = p, font = AppFonts.family(st.font),
                askPermission = { requestPerms() },
                askDiscoverable = { askDiscoverable() },
                openBtSettings = { startActivity(Intent(android.provider.Settings.ACTION_BLUETOOTH_SETTINGS)) },
                openReleases = { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(RELEASES_URL))) },
            )
        }

        if (Hid.hasPermission(this)) Hid.start(this) else requestPerms()
    }

    // 音量＋ボタン → ⏎（設定でオンのとき。鍵を開いている間だけ。押している間は iPad 側で連続入力になる）
    override fun onKeyDown(keyCode: Int, event: android.view.KeyEvent): Boolean {
        if (keyCode == android.view.KeyEvent.KEYCODE_VOLUME_UP && Settings.load(Settings.prefs(this)).volEnter) {
            if (event.repeatCount == 0) Keys.down(HidKeys.ENTER)
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onKeyUp(keyCode: Int, event: android.view.KeyEvent): Boolean {
        if (keyCode == android.view.KeyEvent.KEYCODE_VOLUME_UP && Settings.load(Settings.prefs(this)).volEnter) {
            Keys.up(HidKeys.ENTER)
            return true
        }
        return super.onKeyUp(keyCode, event)
    }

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

internal class Ui(val p: Theme.Pal, val font: FontFamily, val buzz: () -> Unit) {
    val bg = Color(p.bg)
    val text = Color(p.text)
    val sub = Color(p.sub)
    val line = Color(p.line)
    val accent = Color(p.accent)
    val area = Color(p.area)
    val raised = Color(p.raised)
    val ok = Color(p.ok)
    fun style(size: Int, color: Color = text, bold: Boolean = false) =
        TextStyle(color = color, fontSize = size.sp, fontFamily = font, fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal)
}

@Composable
internal fun T(s: String, style: TextStyle, modifier: Modifier = Modifier) {
    androidx.compose.foundation.text.BasicText(s, modifier, style = style)
}

@Composable
private fun App(
    st: Settings, update: (Settings) -> Unit, p: Theme.Pal, font: FontFamily,
    askPermission: () -> Unit, askDiscoverable: () -> Unit, openBtSettings: () -> Unit, openReleases: () -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    val vib by rememberUpdatedState(st.vibrate)
    val ui = Ui(p, font) { if (vib) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) }

    var showSettings by remember { mutableStateOf(false) }
    var showDevices by remember { mutableStateOf(false) }
    // 「操作」タブはなくして、キーボードだけにした（タブの値は 1＝キー で固定）
    var tab by remember { mutableIntStateOf(1) }
    // 横向き：上の帯にタブを入れて、各画面を横に並べる
    val wide = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    Keys.jis = st.jis

    BackHandler(showSettings || showDevices) { showSettings = false; showDevices = false }

    Box(Modifier.fillMaxSize().background(ui.bg).systemBarsPadding()) {
        Column(Modifier.fillMaxSize()) {
            TopBar(ui, wide, tab, { tab = it }, showTyped = true, onStatus = { showDevices = true }, onSettings = { showSettings = true },
                onRotate = { update(st.copy(landscape = !st.landscape)) })
            if (Hid.status != Hid.Status.CONNECTED) {
                ConnectPanel(ui, askPermission, askDiscoverable, openBtSettings, onPick = { showDevices = true })
            }
            Box(Modifier.weight(1f).fillMaxWidth()) {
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
private fun TopBar(ui: Ui, wide: Boolean, tab: Int, onTab: (Int) -> Unit, showTyped: Boolean, onStatus: () -> Unit, onSettings: () -> Unit, onRotate: () -> Unit) {
    // 高さは固定（打った文字が出ても、下のキーボードの大きさが変わらないように）
    Row(
        Modifier.fillMaxWidth().height(if (wide) 44.dp else 56.dp).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val connected = Hid.status == Hid.Status.CONNECTED
        if (connected) {
            // 接続中：緑の点（タップで接続先）＋ 打った文字
            Box(
                Modifier.size(28.dp).clip(CircleShape).clickable { onStatus() },
                contentAlignment = Alignment.Center,
            ) { Box(Modifier.size(10.dp).clip(CircleShape).background(ui.ok)) }
            Spacer(Modifier.width(6.dp))
            val typed = Keys.typed
            // キータブでは、上の帯にショートカット（すべて選択・コピーなど）も並べる
            // 分けたときは、打った文字は真ん中のすき間に出すので、上の帯はショートカットだけにする
            if (tab == 1) {
                ShortcutRow(ui, short = true)
                Spacer(Modifier.width(6.dp))
            }
            if (showTyped) Row(
                Modifier.weight(1f).clip(RoundedCornerShape(8.dp)).background(ui.area)
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (typed.isEmpty()) {
                    Spacer(Modifier.weight(1f))
                } else {
                    // 新しい文字が右端に来るように、後ろから切り出す
                    val shown = if (Keys.kana) Romaji.toKana(typed) else typed
                    T(shown.takeLast(if (wide) 50 else 20) + "▏", ui.style(16), Modifier.weight(1f))
                    T("×", ui.style(16, ui.sub), Modifier.clip(CircleShape).clickable { Keys.clearTyped() }.padding(horizontal = 6.dp))
                }
            }
        } else {
            T("鍵", ui.style(24, ui.accent))
            Spacer(Modifier.width(14.dp))
            Row(
                Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).clickable { onStatus() }
                    .padding(horizontal = 6.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(8.dp).clip(CircleShape).background(ui.line))
                Spacer(Modifier.width(8.dp))
                T("未接続", ui.style(14, ui.sub))
            }
        }
        T("設定", ui.style(15, ui.sub), Modifier.clip(RoundedCornerShape(8.dp)).clickable { onSettings() }.padding(8.dp))
    }
    Box(Modifier.fillMaxWidth().height(1.dp).background(ui.line.copy(alpha = 0.5f)))
}

@Composable
private fun ConnectPanel(
    ui: Ui, askPermission: () -> Unit, askDiscoverable: () -> Unit, openBtSettings: () -> Unit, onPick: () -> Unit,
) {
    Column(Modifier.fillMaxWidth().background(ui.area).padding(16.dp)) {
        if (Hid.message.isNotEmpty()) T(Hid.message, ui.style(14))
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
    Box(
        modifier.clip(RoundedCornerShape(10.dp)).border(1.dp, ui.accent, RoundedCornerShape(10.dp))
            .clickable { onClick() }.padding(vertical = 11.dp),
        contentAlignment = Alignment.Center,
    ) { T(label, ui.style(15, ui.accent)) }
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
        "貼り付け" to (HidKeys.CMD to HidKeys.letter('v')),
        "切り取り" to (HidKeys.CMD to HidKeys.letter('x')),
        "取り消し" to (HidKeys.CMD to HidKeys.letter('z')),
        "やり直し" to ((HidKeys.CMD or HidKeys.SHIFT) to HidKeys.letter('z')),
        "検索" to (HidKeys.CMD to HidKeys.letter('f')),
        "太字" to (HidKeys.CMD to HidKeys.letter('b')),
        "入力切替" to (HidKeys.CTRL to HidKeys.SPACE),
        "アプリ切替" to (HidKeys.CMD to HidKeys.TAB),
    )
    // 上の帯では「すべて選択・コピー・貼り付け」の3つだけ
    val items = if (short) all.take(3) else all
    Row((if (short) Modifier else Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())).padding(vertical = 2.dp)) {
        items.forEach { (label, k) ->
            Box(
                Modifier.padding(3.dp).clip(RoundedCornerShape(16.dp)).border(1.dp, ui.line, RoundedCornerShape(16.dp))
                    .clickable { ui.buzz(); Keys.combo(k.first, k.second) }
                    .padding(horizontal = 14.dp, vertical = 9.dp),
            ) { T(label, ui.style(14)) }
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
                .clip(RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp)).background(ui.bg)
                .pointerInput(Unit) { detectTapGestures { } }.padding(18.dp)
        ) {
            T("接続先", ui.style(18, ui.accent))
            Spacer(Modifier.height(4.dp))
            T("ペアリング済みの端末からiPadを選んでください。出てこないときは「見つけてもらう」を押して、iPadの 設定＞Bluetooth からこのGalaxyをタップします。",
                ui.style(12, ui.sub))
            Spacer(Modifier.height(10.dp))
            Column(Modifier.height(260.dp).verticalScroll(rememberScrollState())) {
                if (list.isEmpty()) T("ペアリング済みの端末がありません", ui.style(14, ui.sub))
                list.forEach { d ->
                    Row(
                        Modifier.fillMaxWidth().clickable { Hid.connectTo(d.address); close() }.padding(vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        T(d.name, ui.style(16), Modifier.weight(1f))
                        if (Hid.hostName == d.name) T("接続中", ui.style(13, ui.ok))
                    }
                    Box(Modifier.fillMaxWidth().height(1.dp).background(ui.line.copy(alpha = 0.4f)))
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

// ── 設定 ──
@Composable
private fun SettingsScreen(ui: Ui, st: Settings, update: (Settings) -> Unit, openReleases: () -> Unit, startTest: () -> Unit, close: () -> Unit) {
  // 下の画面のキーに触れないよう、タップをここで受け止める
  Box(Modifier.fillMaxSize().background(ui.bg).pointerInput(Unit) { detectTapGestures { } }) {
    // 横向き専用：左右2列に分けて、スクロールを少なくする
    Column(Modifier.fillMaxSize().padding(horizontal = 18.dp, vertical = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            T("設定", ui.style(22, ui.accent), Modifier.weight(1f))
            T("閉じる", ui.style(15, ui.sub), Modifier.clip(RoundedCornerShape(8.dp)).clickable { close() }.padding(8.dp))
        }
        Row(Modifier.fillMaxSize()) {
            // ── 左の列：キーボード ──
            Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(end = 12.dp)) {
                Section(ui, "キーボード")
                ToggleRow(ui, "左右に分ける（親指打ち）", st.split) { update(st.copy(split = it)) }
                SliderRow(ui, "真ん中のすき間（キー何個分）", st.splitGap, 0.5f..8f) { update(st.copy(splitGap = it)) }
                ToggleRow(ui, "音量＋ボタンを ⏎ にする", st.volEnter) { update(st.copy(volEnter = it)) }
                Label(ui, "iPad側のキーボード配列")
                Row {
                    Choice(ui, "US", !st.jis) { update(st.copy(jis = false)) }
                    Choice(ui, "JIS", st.jis) { update(st.copy(jis = true)) }
                }
                Note(ui, "iPadが鍵をどちらの配列として受け取っているかに合わせます（記号の並びが変わります）。")

                Section(ui, "なぞってポインタ（フュージョン）")
                ToggleRow(ui, "文字の段をなぞるとポインタ", st.fusion) { update(st.copy(fusion = it)) }
                SliderRow(ui, "なぞったと判定する距離（大きいほど出にくい）", st.padSlop, 6f..40f) { update(st.copy(padSlop = it)) }
                SliderRow(ui, "打ったあとポインタにしない時間（秒）", st.padGuard, 0f..1.5f) { update(st.copy(padGuard = it)) }

                Section(ui, "押す位置の調整（精度テスト）")
                Note(ui, "お手本の文を打つと、押す位置のずれを左手・右手それぞれ調べて、判定位置を自動で合わせます。テスト中はiPadに送りません。")
                T("今の調整：左手 左右${signed(st.lDx)}・上下${signed(st.lDy)}dp ／ 右手 左右${signed(st.rDx)}・上下${signed(st.rDy)}dp",
                    ui.style(13, ui.sub), Modifier.padding(vertical = 6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Btn(ui, "精度テスト", Modifier.weight(1f), startTest)
                    Btn(ui, "初期に戻す", Modifier.weight(1f)) { update(st.copy(lDx = 0, lDy = 0, rDx = 0, rDy = 0)) }
                }
                Spacer(Modifier.height(30.dp))
            }
            Box(Modifier.width(1.dp).fillMaxHeight().background(ui.line.copy(alpha = 0.4f)))
            // ── 右の列：ポインタ・画面・アプリ ──
            Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(start = 12.dp)) {
                Section(ui, "ポインタ・スクロール")
                SliderRow(ui, "ポインタの速さ", st.pointerSpeed, 0.5f..4f) { update(st.copy(pointerSpeed = it)) }
                SliderRow(ui, "スクロールの速さ", st.scrollSpeed, 0.3f..3f) { update(st.copy(scrollSpeed = it)) }
                ToggleRow(ui, "スクロールの向きを逆にする", st.scrollInvert) { update(st.copy(scrollInvert = it)) }

                Section(ui, "画面")
                Label(ui, "色")
                Row { Theme.order.forEach { m -> Choice(ui, Theme.names[m], st.theme == m) { update(st.copy(theme = m)) } } }
                Label(ui, "差し色")
                AccentPicker(ui, st.accent) { update(st.copy(accent = it)) }
                Label(ui, "文字")
                Row { AppFonts.order.take(2).forEach { f -> Choice(ui, AppFonts.names[f], st.font == f) { update(st.copy(font = f)) } } }
                Row { AppFonts.order.drop(2).forEach { f -> Choice(ui, AppFonts.names[f], st.font == f) { update(st.copy(font = f)) } } }
                ToggleRow(ui, "振動", st.vibrate) { update(st.copy(vibrate = it)) }

                Section(ui, "接続・アプリ")
                Btn(ui, "前回の接続先を忘れる", Modifier.fillMaxWidth()) { Hid.forgetHost() }
                Spacer(Modifier.height(8.dp))
                Btn(ui, "UPDATE（最新版を開く）", Modifier.fillMaxWidth(), openReleases)
                T("バージョン ${BuildConfigLite.versionName(ui)}", ui.style(13, ui.sub), Modifier.padding(top = 8.dp))
                Note(ui, "フォント Kaisei Tokumin・Yuji Syuku は SIL Open Font License 1.1 で使っています。")
                Spacer(Modifier.height(30.dp))
            }
        }
    }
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
    Spacer(Modifier.height(22.dp))
    T(title, ui.style(15, ui.accent, true))
    Spacer(Modifier.height(6.dp))
    Box(Modifier.fillMaxWidth().height(1.dp).background(ui.line.copy(alpha = 0.5f)))
    Spacer(Modifier.height(8.dp))
}

@Composable
private fun Note(ui: Ui, t: String) { T(t, ui.style(12, ui.sub), Modifier.padding(bottom = 6.dp)) }

@Composable
private fun Label(ui: Ui, t: String) { T(t, ui.style(14), Modifier.padding(top = 10.dp, bottom = 4.dp)) }

@Composable
private fun Choice(ui: Ui, text: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.clip(RoundedCornerShape(8.dp)).clickable { onClick() }.padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(16.dp).clip(CircleShape).border(1.5.dp, if (selected) ui.accent else ui.line, CircleShape),
            contentAlignment = Alignment.Center,
        ) { if (selected) Box(Modifier.size(8.dp).clip(CircleShape).background(ui.accent)) }
        Spacer(Modifier.width(8.dp))
        T(text, ui.style(14))
    }
}

@Composable
private fun ToggleRow(ui: Ui, label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable { onChange(!checked) }.padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        T(label, ui.style(14), Modifier.weight(1f))
        Box(
            Modifier.width(44.dp).height(24.dp).clip(RoundedCornerShape(12.dp))
                .background(if (checked) ui.accent else ui.raised).padding(3.dp),
            contentAlignment = if (checked) Alignment.CenterEnd else Alignment.CenterStart,
        ) { Box(Modifier.size(18.dp).clip(CircleShape).background(ui.bg)) }
    }
}

@Composable
private fun SliderRow(ui: Ui, label: String, value: Float, range: ClosedFloatingPointRange<Float>, onChange: (Float) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Row {
            T(label, ui.style(14), Modifier.weight(1f))
            T(String.format("%.1f", value), ui.style(13, ui.sub))
        }
        Slider(
            value = value, onValueChange = onChange, valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = ui.accent, activeTrackColor = ui.accent, inactiveTrackColor = ui.raised,
            ),
        )
    }
}

@Composable
private fun AccentPicker(ui: Ui, current: Int, onPick: (Int) -> Unit) {
    Column {
        Theme.PICK.chunked(6).forEachIndexed { row, colors ->
            Row {
                colors.forEachIndexed { col, c ->
                    val i = row * 6 + col
                    Box(
                        Modifier.padding(4.dp).size(36.dp).clip(CircleShape).background(Color(c))
                            .then(if (i == current) Modifier.border(2.dp, ui.text, CircleShape) else Modifier)
                            .clickable { onPick(i) }
                    )
                }
            }
        }
        T(Theme.PICK_NAMES.getOrElse(current) { "" }, ui.style(12, ui.sub), Modifier.padding(start = 4.dp, top = 2.dp))
    }
}

internal fun signed(v: Int) = if (v > 0) "+$v" else "$v"
