package jp.kooky.hid

import android.bluetooth.BluetoothAdapter
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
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

private class Ui(val p: Theme.Pal, val font: FontFamily, val buzz: () -> Unit) {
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
private fun T(s: String, style: TextStyle, modifier: Modifier = Modifier) {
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
    var tab by remember { mutableIntStateOf(0) }
    // 横向き：上の帯にタブを入れて、各画面を横に並べる
    val wide = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE

    BackHandler(showSettings || showDevices) { showSettings = false; showDevices = false }

    Box(Modifier.fillMaxSize().background(ui.bg).systemBarsPadding()) {
        Column(Modifier.fillMaxSize()) {
            TopBar(ui, wide, tab, { tab = it }, onStatus = { showDevices = true }, onSettings = { showSettings = true })
            if (Hid.status != Hid.Status.CONNECTED) {
                ConnectPanel(ui, askPermission, askDiscoverable, openBtSettings, onPick = { showDevices = true })
            }
            if (tab != 1) ModRow(ui, wide)   // キータブは、キーボードの中に修飾キーがある
            if (!wide) Tabs(ui, tab) { tab = it }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                when (tab) {
                    0 -> PadTab(ui, st, wide)
                    1 -> KeysTab(ui, st, wide)
                    else -> TextTab(ui, st)
                }
            }
        }
        if (showDevices) DevicesSheet(ui, askDiscoverable) { showDevices = false }
        if (showSettings) SettingsScreen(ui, st, update, openReleases) { showSettings = false }
    }
}

@Composable
private fun TopBar(ui: Ui, wide: Boolean, tab: Int, onTab: (Int) -> Unit, onStatus: () -> Unit, onSettings: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = if (wide) 2.dp else 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        T("鍵", ui.style(24, ui.accent))
        Spacer(Modifier.width(14.dp))
        val connected = Hid.status == Hid.Status.CONNECTED
        Row(
            Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).clickable { onStatus() }
                .padding(horizontal = 6.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(8.dp).clip(CircleShape).background(if (connected) ui.ok else ui.line))
            Spacer(Modifier.width(8.dp))
            T(if (connected) "${Hid.hostName} に接続中" else "未接続", ui.style(14, if (connected) ui.text else ui.sub))
        }
        if (wide) Box(Modifier.width(300.dp)) { Tabs(ui, tab, onTab) }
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
private fun Btn(ui: Ui, label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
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
        listOf("操作", "キー", "文字").forEachIndexed { i, name ->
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
private fun ShortcutRow(ui: Ui) {
    val items = listOf(
        "コピー" to (HidKeys.CMD to HidKeys.letter('c')),
        "貼り付け" to (HidKeys.CMD to HidKeys.letter('v')),
        "切り取り" to (HidKeys.CMD to HidKeys.letter('x')),
        "取り消し" to (HidKeys.CMD to HidKeys.letter('z')),
        "やり直し" to ((HidKeys.CMD or HidKeys.SHIFT) to HidKeys.letter('z')),
        "すべて選択" to (HidKeys.CMD to HidKeys.letter('a')),
        "検索" to (HidKeys.CMD to HidKeys.letter('f')),
        "太字" to (HidKeys.CMD to HidKeys.letter('b')),
        "入力切替" to (HidKeys.CTRL to HidKeys.SPACE),
        "アプリ切替" to (HidKeys.CMD to HidKeys.TAB),
    )
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = 2.dp)) {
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
@Composable
private fun KeysTab(ui: Ui, st: Settings, wide: Boolean) {
    val shift = (Keys.mods[HidKeys.SHIFT] ?: Keys.OFF) != Keys.OFF
    val rows = remember(st.jis) { KeyLayout.rows(st.jis) }
    Column(
        Modifier.fillMaxSize().padding(horizontal = 2.dp, vertical = if (wide) 2.dp else 6.dp),
        verticalArrangement = Arrangement.Bottom,
    ) {
        rows.forEachIndexed { i, row ->
            val top = i == 0
            val rm = when {
                wide -> Modifier.fillMaxWidth().weight(if (top) 0.8f else 1f)
                top -> Modifier.fillMaxWidth().height(36.dp)
                else -> Modifier.fillMaxWidth().height(48.dp)
            }
            Row(rm) {
                row.forEach { k -> LayoutKey(ui, k, shift) }
            }
        }
        if (!wide) Spacer(Modifier.height(4.dp))
    }
}

@Composable
private fun RowScope.LayoutKey(ui: Ui, k: KeyLayout.Def, shift: Boolean) {
    val m = Modifier.weight(k.w).fillMaxHeight()
    when (k.kind) {
        KeyLayout.MOD -> {
            val s = Keys.mods[k.code] ?: Keys.OFF
            Box(
                m.padding(2.dp).clip(RoundedCornerShape(6.dp))
                    .background(if (s == Keys.OFF) ui.area else ui.accent)
                    .then(if (s == Keys.LOCK) Modifier.border(2.dp, ui.text, RoundedCornerShape(6.dp)) else Modifier)
                    .clickable { ui.buzz(); Keys.tapMod(k.code) },
                contentAlignment = Alignment.Center,
            ) { T(k.label, ui.style(12, if (s == Keys.OFF) ui.text else ui.bg, s != Keys.OFF)) }
        }
        KeyLayout.ARROWS -> {
            // 矢印：← と → の間に ↑↓ を上下に重ねる（一般的な逆T字）
            Row(m) {
                HoldBox(ui, "←", Modifier.weight(1f).fillMaxHeight(), 14, { Keys.down(HidKeys.LEFT) }, { Keys.up(HidKeys.LEFT) })
                Column(Modifier.weight(1f).fillMaxHeight()) {
                    HoldBox(ui, "↑", Modifier.fillMaxWidth().weight(1f), 11, { Keys.down(HidKeys.UP) }, { Keys.up(HidKeys.UP) })
                    HoldBox(ui, "↓", Modifier.fillMaxWidth().weight(1f), 11, { Keys.down(HidKeys.DOWN) }, { Keys.up(HidKeys.DOWN) })
                }
                HoldBox(ui, "→", Modifier.weight(1f).fillMaxHeight(), 14, { Keys.down(HidKeys.RIGHT) }, { Keys.up(HidKeys.RIGHT) })
            }
        }
        else -> {
            val label = if (shift && k.shifted.isNotEmpty()) k.shifted else k.label
            HoldBox(ui, label, m, if (label.length > 1) 11 else 15, { Keys.down(k.code) }, { Keys.up(k.code) })
        }
    }
}

// ── 文字タブ：Galaxyのキーボードで打って送る ──
@Composable
private fun TextTab(ui: Ui, st: Settings) {
    var text by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    Column(Modifier.fillMaxSize().imePadding().padding(12.dp)) {
        T("Galaxyのキーボードで打って、まとめてiPadに送ります。英数字・記号・改行だけ送れます（日本語はiPad側の日本語入力で、「キー」タブから打ってください）。",
            ui.style(12, ui.sub))
        Spacer(Modifier.height(8.dp))
        Box(
            Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(ui.area).padding(12.dp)
        ) {
            BasicTextField(
                value = text, onValueChange = { text = it },
                textStyle = ui.style(16), cursorBrush = SolidColor(ui.accent),
                modifier = Modifier.fillMaxSize(),
            )
        }
        if (note.isNotEmpty()) { Spacer(Modifier.height(6.dp)); T(note, ui.style(12, ui.sub)) }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Btn(ui, "消す", Modifier.weight(1f)) { text = ""; note = "" }
            Btn(ui, "送る", Modifier.weight(2f)) {
                if (!Hid.connected) { note = "iPadにつながっていません"; return@Btn }
                val skipped = Hid.typeText(text, st.jis)
                note = if (skipped > 0) "送れない文字が${skipped}文字ありました（日本語など）" else "送りました"
                text = ""
            }
        }
    }
}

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
private fun SettingsScreen(ui: Ui, st: Settings, update: (Settings) -> Unit, openReleases: () -> Unit, close: () -> Unit) {
  // 下の画面のキーに触れないよう、タップをここで受け止める
  Box(Modifier.fillMaxSize().background(ui.bg).pointerInput(Unit) { detectTapGestures { } }) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(18.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            T("設定", ui.style(22, ui.accent), Modifier.weight(1f))
            T("閉じる", ui.style(15, ui.sub), Modifier.clip(RoundedCornerShape(8.dp)).clickable { close() }.padding(8.dp))
        }

        Section(ui, "iPad側のキーボード配列")
        Note(ui, "iPadの 設定＞一般＞キーボード＞ハードウェアキーボード の配列に合わせてください。「文字」タブで送る記号に関係します。")
        Row {
            Choice(ui, "US", !st.jis) { update(st.copy(jis = false)) }
            Choice(ui, "JIS", st.jis) { update(st.copy(jis = true)) }
        }

        Section(ui, "トラックパッド")
        SliderRow(ui, "ポインタの速さ", st.pointerSpeed, 0.5f..4f) { update(st.copy(pointerSpeed = it)) }
        SliderRow(ui, "スクロールの速さ", st.scrollSpeed, 0.3f..3f) { update(st.copy(scrollSpeed = it)) }
        ToggleRow(ui, "スクロールの向きを逆にする", st.scrollInvert) { update(st.copy(scrollInvert = it)) }

        Section(ui, "画面")
        Label(ui, "色")
        Row { Theme.order.forEach { m -> Choice(ui, Theme.names[m], st.theme == m) { update(st.copy(theme = m)) } } }
        Label(ui, "差し色")
        AccentPicker(ui, st.accent) { update(st.copy(accent = it)) }
        Label(ui, "文字")
        Column { AppFonts.order.forEach { f -> Choice(ui, AppFonts.names[f], st.font == f) { update(st.copy(font = f)) } } }
        ToggleRow(ui, "振動", st.vibrate) { update(st.copy(vibrate = it)) }

        Section(ui, "接続")
        Btn(ui, "前回の接続先を忘れる", Modifier.fillMaxWidth()) { Hid.forgetHost() }

        Section(ui, "アプリ")
        T("バージョン ${BuildConfigLite.versionName(ui)}", ui.style(13, ui.sub))
        Spacer(Modifier.height(8.dp))
        Btn(ui, "UPDATE（最新版を開く）", Modifier.fillMaxWidth(), openReleases)
        Spacer(Modifier.height(10.dp))
        Note(ui, "フォント Kaisei Tokumin・Yuji Syuku は SIL Open Font License 1.1 で使っています。")
        Spacer(Modifier.height(40.dp))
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
