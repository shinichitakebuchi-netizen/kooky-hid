package jp.kooky.hid

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import kotlinx.coroutines.delay
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material.icons.rounded.SaveAlt
import androidx.compose.material.icons.rounded.Undo
import androidx.compose.material.icons.rounded.Redo
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.VerticalAlignTop
import androidx.compose.material.icons.rounded.VerticalAlignBottom
import androidx.compose.material.icons.rounded.FirstPage
import androidx.compose.material.icons.rounded.LastPage
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerId
import android.os.SystemClock
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt

/** 画面上のキー1つの場所（px、キーボードの左上が原点） */
internal class KRect(
    val code: Int, val label: String, val shifted: String, val kind: Int,
    val sh: Boolean,
    val x: Float, val y: Float, val w: Float, val h: Float,
    val zone: Boolean = false,   // なぞるとトラックパッドになる範囲（文字の3段）
    val fnCode: Int = 0,         // fn のときに送るキー
    val fnLabel: String = "",
    val mod: Int = 0,            // ショートカットのときに一緒に押す修飾キー
    val lPart: Int = 0,          // L字の ⏎：1＝上の横長の部分、2＝下に伸ばした部分
) {
    val cx get() = x + w / 2
    val cy get() = y + h / 2
    fun contains(px: Float, py: Float) = px >= x && px < x + w && py >= y && py < y + h
}

/**
 * 精度テスト（綴と同じ考え方）。
 *  お手本の文を打ってもらい、押した場所とお手本のキーの中心のずれを、左手側・右手側それぞれで調べる。
 *  ずれの平均を「判定位置の補正」にする。テスト中は iPad に送らない。
 */
internal object KeyCalib {
    val SENTENCES = listOf(
        "ashita no yotei wo oshirasemasu",
        "ima kara mukaimasu",
        "wakaranai koto wa itsudemo kiite ne",
        "shiryou wo kakunin shite kudasai",
        "the quick brown fox jumps over the lazy dog",
        "kyou mo yoroshiku onegaishimasu",
    )

    var running by mutableStateOf(false)
        private set
    var idx by mutableIntStateOf(0)
        private set
    var typed by mutableStateOf("")
        private set
    var result by mutableStateOf<Result?>(null)
    var backup: Settings? = null

    // ずれ（dp）、キーの大きさ（dp）、左手側か、正しく打てたか
    private class Ev(val ox: Float, val oy: Float, val kw: Float, val kh: Float, val left: Boolean, val ok: Boolean)
    private val events = ArrayList<Ev>()

    val target: String get() = SENTENCES.getOrElse(idx) { "" }

    fun start() {
        events.clear(); idx = 0; typed = ""; result = null; backup = null; running = true
    }

    fun stop() { running = false }

    fun next(st: Settings, update: (Settings) -> Unit) {
        idx++
        typed = ""
        if (idx >= SENTENCES.size) finish(st, update)
    }

    fun onKey(code: Int, rawX: Float, rawY: Float, rects: List<KRect>, density: Float, half: Float,
              st: Settings, update: (Settings) -> Unit) {
        if (code == HidKeys.BACKSPACE) { typed = typed.dropLast(1); return }
        val ch = when (code) {
            HidKeys.SPACE -> ' '
            in 0x04..0x1D -> 'a' + (code - 0x04)
            else -> return
        }
        val exp = target.getOrNull(typed.length)
        if (exp != null) {
            val ec = if (exp == ' ') HidKeys.SPACE else HidKeys.letter(exp)
            val k = rects.filter { it.kind == KeyLayout.KEY && it.code == ec }
                .minByOrNull { hypot(it.cx - rawX, it.cy - rawY) }
            if (k != null) {
                events.add(
                    Ev((rawX - k.cx) / density, (rawY - k.cy) / density, k.w / density, k.h / density,
                        k.cx < half, exp == ch)
                )
            }
        }
        typed += ch
        if (typed == target) next(st, update)
    }

    class Result(
        val total: Int, val ok: Int, val lines: List<String>, val changed: Boolean,
    ) {
        val accuracy: Int get() = if (total == 0) 0 else (ok * 100f / total).roundToInt()
    }

    private fun finish(st: Settings, update: (Settings) -> Unit) {
        running = false
        val total = events.size
        val ok = events.count { it.ok }
        val lines = ArrayList<String>()
        var ns = st
        for (left in listOf(true, false)) {
            val name = if (left) "左手側" else "右手側"
            // お手本のキーから遠すぎる打鍵（キー1.6個分以上）は、狙い外れではないので除く
            val xs = events.filter { it.left == left && abs(it.ox) < it.kw * 1.6f && abs(it.oy) < it.kh * 1.6f }
            if (xs.size < 10) { lines.add("$name：打った数が少ないので、今回は変えない"); continue }
            val mx = xs.map { it.ox }.average().toFloat()
            val my = xs.map { it.oy }.average().toFloat()
            val nx = mx.roundToInt().coerceIn(-15, 15)
            val ny = my.roundToInt().coerceIn(-15, 15)
            val (cx, cy) = if (left) st.lDx to st.lDy else st.rDx to st.rDy
            if (abs(mx - cx) >= 1.5f || abs(my - cy) >= 1.5f) {
                ns = if (left) ns.copy(lDx = nx, lDy = ny) else ns.copy(rDx = nx, rDy = ny)
                lines.add("$name：キーの中心から平均で${side(mx, my)}に約${max(abs(mx), abs(my)).roundToInt()}dpずれていたので、" +
                    "左右 ${signed(cx)}→${signed(nx)}dp・上下 ${signed(cy)}→${signed(ny)}dp に")
            } else lines.add("$name：今の調整で合っているので、そのまま")
        }
        val changed = ns != st
        if (changed) { backup = st; update(ns) }
        result = Result(total, ok, lines, changed)
    }

    private fun side(x: Float, y: Float): String {
        val h = when { x > 1.5f -> "右"; x < -1.5f -> "左"; else -> "" }
        val v = when { y > 1.5f -> "下"; y < -1.5f -> "上"; else -> "" }
        return (h + v).ifEmpty { "中心" }
    }
}

// ───────────────────────── キータブ ─────────────────────────

@Composable
internal fun KeysTab(ui: Ui, st: Settings, update: (Settings) -> Unit, wide: Boolean) {
    Column(Modifier.fillMaxSize()) {
        if (KeyCalib.running) CalibPanel(ui, st, update, wide)
        Box(Modifier.weight(1f).fillMaxWidth()) {
            KeyboardArea(ui, st, update, wide)
            KeyCalib.result?.let { r -> CalibResult(ui, r, update) }
        }
    }
}

@Composable
private fun CalibPanel(ui: Ui, st: Settings, update: (Settings) -> Unit, wide: Boolean) {
    val target = KeyCalib.target
    val typed = KeyCalib.typed
    Column(
        Modifier.fillMaxWidth().background(ui.area).padding(horizontal = 14.dp, vertical = if (wide) 4.dp else 10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            T("精度テスト ${KeyCalib.idx + 1} / ${KeyCalib.SENTENCES.size}（iPadには送りません）", ui.style(12, ui.sub), Modifier.weight(1f))
            T("次の文へ", ui.style(13, ui.accent),
                Modifier.clip(RoundedCornerShape(8.dp)).pointerInput(Unit) { detectTapGestures { KeyCalib.next(st, update) } }.padding(6.dp))
            T("やめる", ui.style(13, ui.sub),
                Modifier.clip(RoundedCornerShape(8.dp)).pointerInput(Unit) { detectTapGestures { KeyCalib.stop() } }.padding(6.dp))
        }
        // お手本：打てたところは差し色、まだのところは薄く
        val ok = typed.length <= target.length && target.startsWith(typed)
        val shown = buildAnnotatedString {
            withStyle(SpanStyle(color = if (ok) ui.accent else ui.text)) { append(target.take(typed.length)) }
            withStyle(SpanStyle(color = ui.sub)) { append(target.drop(typed.length)) }
        }
        androidx.compose.foundation.text.BasicText(shown, style = ui.style(if (wide) 16 else 18))
        T(typed + "▏", ui.style(if (wide) 14 else 16, if (ok) ui.text else ui.accent))
    }
}

@Composable
private fun CalibResult(ui: Ui, r: KeyCalib.Result, update: (Settings) -> Unit) {
    Box(
        Modifier.fillMaxSize().background(ui.bg).pointerInput(Unit) { detectTapGestures { } }
    ) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(18.dp)) {
            T("正確さ ${r.accuracy}%", ui.style(24, ui.accent))
            T("${r.total}文字のうち ${r.ok}文字が正しく打てました（⌫ で直したものも、ミスとして数えています）。",
                ui.style(12, ui.sub), Modifier.padding(vertical = 6.dp))
            T("自動で調整したこと", ui.style(14, ui.text), Modifier.padding(top = 8.dp, bottom = 4.dp))
            r.lines.forEach { T("・$it", ui.style(13), Modifier.padding(vertical = 3.dp)) }
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (r.changed) Btn(ui, "元に戻す", Modifier.weight(1f)) {
                    KeyCalib.backup?.let { update(it) }
                    KeyCalib.result = null
                }
                Btn(ui, "もう一度", Modifier.weight(1f)) { KeyCalib.start() }
                Btn(ui, "閉じる", Modifier.weight(1f)) { KeyCalib.result = null }
            }
            T("調整したあとにもう一度テストすると、さらに細かく合わせられます。", ui.style(12, ui.sub), Modifier.padding(top = 10.dp))
        }
    }
}

/**
 * キーボード本体。キーの場所を自分で計算して、触れた場所（補正つき）からキーを決める。
 * フュージョン（モキボ Fusion Keyboard を参考）：文字の3段は、なぞるとトラックパッド、タップするとキー。
 *  ・触れて動かさずに離す → キーを打つ
 *  ・触れたまま少し動かす → トラックパッド（1本指でポインタ、2本指でスクロール）
 *  ・触れたまま動かさずに待つ → キーの長押し（⌫ などの連続入力）
 *  一番下の段の真ん中の「●」はクリック（押しながら別の指でなぞるとドラッグ）。
 */
private const val PENDING = 0
private const val HELD = 1
private const val PAD = 2
private const val NOW = 3       // すぐ反応するキー（文字の3段以外）
private const val AP_WAIT = 4   // 矢印パッド：触れたところ（タップか、なぞるか、長押しか待つ）
private const val AP_SWIPE = 5  // 矢印パッド：なぞっている
private const val BTN = 6       // ポインタ操作中に出るクリックボタン
private const val FWAIT = 7     // トラックパッドモード：触れたところ（タップ＝クリック、長押し＝押したまま）
private const val FHELD = 8     // トラックパッドモード：長押しでボタンを押したまま（なぞるとドラッグ）
private const val FULL_LONG_MS = 500L
private const val HOLD_MS = 380L
private const val CLICK_SHOW_MS = 1500L
private const val CLEAR_MS = 600L   // ⌫ をこれ以上押し続けると、上の帯のひらがなを全部消す

private class Touch(val i: Int, val sx: Float, val sy: Float, val t0: Long, var mode: Int, val code: Int) {
    var r: KRect? = null   // 触れたキー（記号の面に切り替わっても、離すときに同じキーとして扱う）
    var noPad = false   // 速く打っている途中なので、動いてもトラックパッドにしない
    var drag = false    // 真ん中のパッド：タップしてすぐもう一度触れた → 押したままドラッグ
    var cleared = false // ⌫ の長押しで、上の帯のひらがなを消した
    var slot = -1 // トラックパッドとしてつないだとき：iPad に送る指の番号（0〜4）
    var cx = 0f   // 今の指の位置
    var cy = 0f
    var ax = 0f   // 矢印パッドでなぞった量（まだ矢印にしていない分）
    var ay = 0f
}

/** 矢印パッドの中のどこを押したか → 矢印のキー（fn のときは home / pg↑ / pg↓ / end） */
private fun padDir(r: KRect, x: Float, y: Float): Int {
    val dx = x - r.cx; val dy = y - r.cy
    return arrowCode(if (abs(dx) > abs(dy)) (if (dx < 0) HidKeys.LEFT else HidKeys.RIGHT)
    else (if (dy < 0) HidKeys.UP else HidKeys.DOWN))
}

private fun arrowCode(dir: Int): Int = if (Keys.fn == Keys.OFF) dir else when (dir) {
    HidKeys.LEFT -> HidKeys.HOME
    HidKeys.RIGHT -> HidKeys.END
    HidKeys.UP -> HidKeys.PAGE_UP
    else -> HidKeys.PAGE_DOWN
}

@Composable
private fun KeyboardArea(ui: Ui, st: Settings, update: (Settings) -> Unit, wide: Boolean) {
    val dens = LocalDensity.current.density
    val shift = (Keys.mods[HidKeys.SHIFT] ?: Keys.OFF) != Keys.OFF
    val pressed = remember { mutableStateListOf<Int>() }
    var padActive by remember { mutableStateOf(false) }
    // ポインタを動かしている間（と離してから少しの間）は、左右の端にクリックボタンを出す
    var showClick by remember { mutableStateOf(false) }
    var btnHeld by remember { mutableIntStateOf(0) }
    LaunchedEffect(padActive, btnHeld) {
        if (padActive || btnHeld > 0) showClick = true
        else { delay(CLICK_SHOW_MS); showClick = false }
    }
    val showClickNow by rememberUpdatedState(showClick)
    // トラックパッドモードの間は、何も変わらない報告を送り続けて Bluetooth を起こしておく（1回目のクリックが長押しにならないように）
    LaunchedEffect(Keys.fullPad) {
        while (Keys.fullPad) { Hid.keepAlive(); delay(100) }
    }
    var layer by remember { mutableStateOf(0) }   // 0 ふつう・1 記号・2 fn（一体型）
    var symLock by remember { mutableStateOf(false) }   // 記号の面を固定中（ダブルタップ）
    var symOneShot by remember { mutableStateOf(false) } // 記号キーを1回タップ → 次の1文字だけ記号
    val stNow by rememberUpdatedState(st)
    val updateNow by rememberUpdatedState(update)

    BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal = 2.dp, vertical = if (wide) 2.dp else 6.dp)) {
        val W = constraints.maxWidth.toFloat()
        val H = constraints.maxHeight.toFloat()
        val num = Keys.numMode
        val rows = if (num) KeyLayout.numRows(st.jis) else KeyLayout.rows(st.jis, layer, st.split, st.split40)
        val rowH: List<Float> = if (wide) {
            val ws = rows.indices.map { if (it == 0 && rows.size > 4) 0.85f else 1f }
            ws.map { it / ws.sum() * H }
        } else rows.indices.map { (if (it == 0) 44f else 50f) * dens }
        val top0 = if (wide) 0f else max(0f, H - rowH.sum())   // 縦向きは下にそろえる
        val rects = remember(st.jis, layer, W, H, wide, st.split, st.split40, st.splitGap, num) { buildRects(rows, rowH, top0, W, st.splitGap, num) }
        val half = W / 2
        // クリックボタンの場所：左右の端。上が左クリック、下が右クリック
        val btnW = 76f * dens
        // トラックパッドモードの右クリック（右下）
        val rcW = 120f * dens
        val rcH = 80f * dens
        fun clickBtnAt(x: Float, y: Float): Int {
            if (x >= btnW && x <= W - btnW) return 0
            return when {
                y >= H * 0.05f && y < H * 0.58f -> 1
                y >= H * 0.61f && y < H * 0.97f -> 2
                else -> 0
            }
        }
        val rectsNow by rememberUpdatedState(rects)
        val zoneTop = rects.filter { it.zone }.minOfOrNull { it.y } ?: 0f
        val zoneBottom = rects.filter { it.zone }.maxOfOrNull { it.y + it.h } ?: 0f

        fun press(r: KRect, code: Int, x: Float, y: Float) {
            when {
                r.kind == KeyLayout.MOD -> Keys.holdPress(r.code)
                r.kind == KeyLayout.FN -> Keys.holdPress(Keys.FN_KEY)
                r.kind == KeyLayout.CLICK -> Keys.buttonDown(1)
                r.kind == KeyLayout.LAYER -> { val l = if (r.code == KeyLayout.L_FN) 2 else 1; if (layer != l) symLock = false; layer = l }   // 押している間は記号（離したときの動きは下で決める）
                r.kind == KeyLayout.SHORT -> { if (!KeyCalib.running) Keys.combo(r.mod, r.code) }
                r.kind == KeyLayout.SYM -> {
                    if (!KeyCalib.running) {
                        val sOn = (Keys.mods[HidKeys.SHIFT] ?: Keys.OFF) != Keys.OFF
                        Keys.recordLabel(if (sOn && r.shifted.isNotEmpty()) r.shifted else r.label)
                        Keys.combo(if (r.sh) HidKeys.SHIFT else 0, r.code)
                    }
                }
                KeyCalib.running -> KeyCalib.onKey(code, x, y, rectsNow, dens, half, stNow, updateNow)
                else -> Keys.down(code)
            }
        }

        fun release(r: KRect, code: Int) {
            when {
                r.kind == KeyLayout.CLICK -> Keys.buttonUp(1)
                r.kind == KeyLayout.MOD -> Keys.holdRelease(r.code)
                r.kind == KeyLayout.FN -> Keys.holdRelease(Keys.FN_KEY)
                r.kind == KeyLayout.KEY && !KeyCalib.running -> Keys.up(code)
            }
        }

        Box(
            // rects が変わっても（記号の面への切り替えなど）、押している指の追跡は続ける
            Modifier.fillMaxSize().pointerInput(st.fusion, W) {
                val fusion = st.fusion
                // 画面の作り直しなどで途中で止まっても、押しっぱなしが iPad に残らないように必ず全部離す
                try { awaitPointerEventScope {
                    val ts = HashMap<PointerId, Touch>()
                    var accX = 0f; var accY = 0f; var accS = 0f; var accH = 0f
                    var lastKey = 0L   // 最後にキーを打った時刻（速く打っている間はトラックパッドにしない）
                    var lastPadTap = 0L   // 真ん中のパッドを最後にタップした時刻（すぐ触れ直すとドラッグ）
                    var lastLayerTap = 0L
                    var lastLayerCode = 0
                    val lifted = ArrayList<Touch>()   // この回に離した指（トラックパッドとして送るとき、指を離したことを伝える）
                    fun giveSlot(t: Touch, x: Float, y: Float) {
                        t.cx = x; t.cy = y
                        if (!Hid.trackpadMode || t.slot >= 0) return
                        val used = ts.values.map { it.slot }.toSet()
                        t.slot = (0..4).firstOrNull { it !in used } ?: -1
                    } // 記号キーを最後にタップした時刻（すぐもう一度で固定）
                    var layerUsed = false // 記号キーを押している間に、ほかのキーを打った
                    while (true) {
                        val deadline = (ts.values.filter { it.mode == PENDING || it.mode == AP_WAIT }.map { it.t0 + HOLD_MS } +
                            ts.values.filter { it.mode == FWAIT }.map { it.t0 + FULL_LONG_MS } +
                            ts.values.filter { it.code == HidKeys.BACKSPACE && !it.cleared && (it.mode == HELD || it.mode == NOW || it.mode == PENDING) }.map { it.t0 + CLEAR_MS }).minOrNull()
                        val ev = if (deadline != null) {
                            val wait = max(1L, deadline - SystemClock.uptimeMillis())
                            withTimeoutOrNull(wait) { awaitPointerEvent() }
                        } else awaitPointerEvent()

                        // 動かさずに待った → キーの長押し
                        val now = SystemClock.uptimeMillis()
                        for (t in ts.values) if (t.mode == PENDING && now - t.t0 >= HOLD_MS) {
                            t.mode = HELD
                            press(t.r!!, t.code, t.sx, t.sy)
                        }
                        // ⌫ を長押し → 上の帯のひらがなを全部消す（iPad 側は押しっぱなしで消え続ける）
                        for (t in ts.values) if (t.code == HidKeys.BACKSPACE && !t.cleared && now - t.t0 >= CLEAR_MS &&
                            (t.mode == HELD || t.mode == NOW)) {
                            t.cleared = true
                            Keys.clearTyped()
                            ui.buzz()
                        }
                        for (t in ts.values) if (t.mode == FWAIT && now - t.t0 >= FULL_LONG_MS) {
                            t.mode = FHELD          // トラックパッドモードで長押し → ボタンを押したまま
                            Keys.buttonDown(1)
                            ui.buzz()
                        }
                        for (t in ts.values) if (t.mode == AP_WAIT && now - t.t0 >= HOLD_MS) {
                            t.mode = HELD          // 矢印パッドの長押し：押しっぱなし（iPadが連続で動かす）
                            Keys.down(t.code)
                        }
                        if (ev == null) continue

                        val slop = stNow.padSlop * dens
                        for (c in ev.changes) {
                            if (c.pressed && !c.previousPressed) {
                                val p: Offset = c.position
                                if ((showClickNow || Keys.fullPad) && !KeyCalib.running) {
                                    val b = clickBtnAt(p.x, p.y)
                                    if (b != 0) {
                                        ui.buzz()
                                        Keys.buttonDown(b)   // 押している間は押しっぱなし（反対の指でなぞるとドラッグ）
                                        ts[c.id] = Touch(-1, p.x, p.y, now, BTN, b)
                                        btnHeld++
                                        c.consume()
                                        continue
                                    }
                                }
                                // トラックパッド（固定）：どこをなぞってもポインタ。タップではクリックしない（クリックは左右のボタン）
                                if (Keys.fullPad && !KeyCalib.running) {
                                    ts[c.id] = Touch(-1, p.x, p.y, now, PAD, 0).also { giveSlot(it, p.x, p.y) }
                                    c.consume()
                                    continue
                                }
                                val left = p.x < half
                                // 押す位置の調整（精度テスト）はなくしたので、触れた場所そのままで判定する
                                val qx = p.x
                                val qy = p.y
                                val rs = rectsNow
                                val i = rs.indexOfFirst { it.contains(qx, qy) }
                                if (i >= 0) {
                                    val r = rs[i]
                                    if (r.kind != KeyLayout.LAYER && ts.values.any { it.r?.kind == KeyLayout.LAYER }) layerUsed = true
                                    if (r.kind == KeyLayout.LAYER) layerUsed = false
                                    // fn のときは F1〜F12・del・home などに変わる
                                    val code = if (Keys.fn != Keys.OFF && r.fnCode != 0) r.fnCode else r.code
                                    if (r.kind != KeyLayout.PADAREA) ui.buzz()
                                    pressed.add(i)
                                    if (r.kind == KeyLayout.PADAREA && !fusion) {
                                        pressed.remove(i)   // 「なぞってポインタ」がオフなら、真ん中の空白は何もしない
                                    } else if (r.kind == KeyLayout.PADAREA) {
                                        pressed.remove(i)
                                        val t = Touch(i, p.x, p.y, now, PAD, 0).also { it.r = r; giveSlot(it, p.x, p.y) }
                                        ts[c.id] = t
                                        padActive = true
                                    } else if (r.kind == KeyLayout.ARROWPAD) {
                                        ts[c.id] = Touch(i, p.x, p.y, now, AP_WAIT, padDir(r, qx, qy)).also { it.r = r }
                                    } else if (fusion && r.zone && !KeyCalib.running) {
                                        val t = Touch(i, p.x, p.y, now, PENDING, code).also { it.r = r }
                                        // 直前にキーを打ったばかり、またはほかの指がキーに触れている → 打っている途中とみなす
                                        t.noPad = now - lastKey < (stNow.padGuard * 1000).toLong() ||
                                            ts.values.any { it.mode == PENDING || it.mode == HELD }
                                        ts[c.id] = t
                                    } else {
                                        ts[c.id] = Touch(i, p.x, p.y, now, NOW, code).also { it.r = r }
                                        press(r, code, p.x, p.y)
                                        if (r.kind == KeyLayout.KEY) lastKey = now
                                    }
                                }
                                c.consume()
                            } else if (c.pressed) {
                                val t = ts[c.id] ?: continue
                                // 矢印パッド：なぞった分だけ矢印を送る（⇧ を固定していれば範囲選択になる）
                                if (t.mode == AP_WAIT &&
                                    hypot(c.position.x - t.sx, c.position.y - t.sy) > slop) t.mode = AP_SWIPE
                                if (t.mode == AP_SWIPE) {
                                    t.ax += c.position.x - c.previousPosition.x
                                    t.ay += c.position.y - c.previousPosition.y
                                    val step = 22f * dens
                                    while (abs(t.ax) >= step) {
                                        val code = arrowCode(if (t.ax < 0) HidKeys.LEFT else HidKeys.RIGHT)
                                        Keys.down(code); Keys.up(code)
                                        t.ax -= if (t.ax < 0) -step else step
                                    }
                                    while (abs(t.ay) >= step) {
                                        val code = arrowCode(if (t.ay < 0) HidKeys.UP else HidKeys.DOWN)
                                        Keys.down(code); Keys.up(code)
                                        t.ay -= if (t.ay < 0) -step else step
                                    }
                                    c.consume()
                                    continue
                                }
                                if (t.mode == FWAIT && hypot(c.position.x - t.sx, c.position.y - t.sy) > slop) {
                                    t.mode = PAD
                                    giveSlot(t, c.position.x, c.position.y)
                                    padActive = true
                                }
                                if (t.mode == FHELD) {
                                    // 押したままなぞる → ドラッグ
                                    accX += (c.position.x - c.previousPosition.x) / dens * stNow.pointerSpeed
                                    accY += (c.position.y - c.previousPosition.y) / dens * stNow.pointerSpeed
                                    val ix = accX.toInt(); val iy = accY.toInt()
                                    accX -= ix; accY -= iy
                                    Keys.move(ix, iy)
                                    c.consume()
                                    continue
                                }
                                if (t.mode == PENDING && !t.noPad &&
                                    hypot(c.position.x - t.sx, c.position.y - t.sy) > slop) {
                                    t.mode = PAD
                                    giveSlot(t, c.position.x, c.position.y)
                                    pressed.remove(t.i)
                                    padActive = true
                                }
                                if (t.mode == PAD && Hid.trackpadMode) {
                                    // トラックパッドとしてつないでいるとき：指の位置をそのまま送る（スクロールやジェスチャーは iPad が判断）
                                    t.cx = c.position.x; t.cy = c.position.y
                                    c.consume()
                                    continue
                                }
                                if (t.mode == PAD) {
                                    val dx = c.position.x - c.previousPosition.x
                                    val dy = c.position.y - c.previousPosition.y
                                    val pads = ts.values.count { it.mode == PAD }
                                    if (pads >= 2) {
                                        // 2本指：縦と横のスクロール（指それぞれの動きの平均）
                                        accS += dy / dens * stNow.scrollSpeed / pads
                                        accH += dx / dens * stNow.scrollSpeed / pads
                                        val stepDp = 8f   // 小さいほど細かく（なめらかに）送る
                                        val steps = (accS / stepDp).toInt()
                                        if (steps != 0) {
                                            accS -= steps * stepDp
                                            Keys.scroll(if (stNow.scrollInvert) steps else -steps)
                                        }
                                        val hsteps = (accH / stepDp).toInt()
                                        if (hsteps != 0) {
                                            accH -= hsteps * stepDp
                                            Keys.hscroll(if (stNow.scrollInvert) hsteps else -hsteps)
                                        }
                                    } else {
                                        accX += dx / dens * stNow.pointerSpeed
                                        accY += dy / dens * stNow.pointerSpeed
                                        val ix = accX.toInt(); val iy = accY.toInt()
                                        accX -= ix; accY -= iy
                                        Keys.move(ix, iy)
                                    }
                                }
                                c.consume()
                            } else if (c.previousPressed) {
                                val t = ts.remove(c.id)
                                if (t != null && t.slot >= 0) { t.cx = c.position.x; t.cy = c.position.y; lifted.add(t) }
                                if (t != null && (t.mode == FWAIT || t.mode == FHELD)) {
                                    if (t.mode == FWAIT) { ui.buzz(); Keys.volPress(1) }   // タップ → クリック
                                    else Keys.buttonUp(1)
                                    if (ts.values.none { it.mode == PAD }) padActive = false
                                    c.consume()
                                    continue
                                }
                                if (t != null && t.mode == PAD && t.r == null) {
                                    if (ts.values.none { it.mode == PAD }) padActive = false
                                    c.consume()
                                    continue
                                }
                                if (t != null && t.mode == BTN) {
                                    if (t.code != 0) Keys.buttonUp(t.code)
                                    if (t.code != 0) btnHeld = max(0, btnHeld - 1)
                                    c.consume()
                                    continue
                                }
                                if (t != null && t.r != null) {
                                    pressed.remove(t.i)
                                    val r = t.r!!
                                    // 記号キー：押している間だけ記号。さっとタップ → 次の1文字だけ、すぐもう一度タップ → 固定
                                    if (r.kind == KeyLayout.LAYER) {
                                        val lay = if (r.code == KeyLayout.L_FN) 2 else 1
                                        val quick = now - t.t0 < 250 && !layerUsed
                                        // 押している間だけ。さっと2回タップで固定、固定中にさっとタップで解除
                                        symOneShot = false
                                        if (symLock && layer == lay) {
                                            if (quick) { symLock = false; layer = 0 }
                                            lastLayerTap = 0L
                                        } else if (quick && now - lastLayerTap < 400 && lastLayerCode == lay) {
                                            symLock = true; layer = lay; lastLayerTap = 0L
                                        } else {
                                            symLock = false; layer = 0
                                            lastLayerTap = if (quick) now else 0L
                                            lastLayerCode = lay
                                        }
                                    } else if (symOneShot && !symLock && (r.kind == KeyLayout.KEY || r.kind == KeyLayout.SYM || r.kind == KeyLayout.SHORT)) {
                                        symOneShot = false; layer = 0
                                    }
                                    // 真ん中のパッドを、動かさずに軽くタップ → クリック
                                    // クリックは音量ボタンだけ（真ん中の空白をタップしてもクリックしない）
                                    when (t.mode) {
                                        PENDING -> { press(r, t.code, t.sx, t.sy); release(r, t.code); lastKey = now }   // タップ → キーを打つ
                                        AP_WAIT -> { Keys.down(t.code); Keys.up(t.code) }                    // 矢印パッドのタップ
                                        HELD -> if (r.kind == KeyLayout.ARROWPAD) Keys.up(t.code) else release(r, t.code)
                                        NOW -> release(r, t.code)
                                        else -> {}
                                    }
                                }
                                if (ts.values.none { it.mode == PAD }) padActive = false
                                c.consume()
                            }
                        }
                        // トラックパッドとしてつないでいるとき：今触れている指（と離した指）を1回分まとめて送る
                        if (Hid.trackpadMode) {
                            val on = ts.values.filter { it.slot >= 0 && it.mode == PAD }
                            if (on.isNotEmpty() || lifted.isNotEmpty()) {
                                val list = ArrayList<Hid.Contact>()
                                for (t in on) list.add(Hid.Contact(t.slot, t.cx / W, t.cy / H, true))
                                for (t in lifted) list.add(Hid.Contact(t.slot, t.cx / W, t.cy / H, false))
                                Hid.touchFrame(list)
                            }
                            lifted.clear()
                        }
                    }
                } } finally {
                    Keys.releaseAll()
                    btnHeld = 0
                    pressed.clear()
                    padActive = false
                }
            }
        ) {
            // 打った文字は上の帯に戻した（真ん中には出さない）
            if (false) {
                val lefts = rects.filter { it.cx < half && it.y < (rects.maxOfOrNull { r -> r.y } ?: 0f) }
                val rights = rects.filter { it.cx > half && it.y < (rects.maxOfOrNull { r -> r.y } ?: 0f) }
                val gl = lefts.maxOfOrNull { it.x + it.w } ?: half
                val gr = rights.minOfOrNull { it.x } ?: half
                val gt = rects.minOfOrNull { it.y } ?: 0f
                val gb = rects.maxOfOrNull { it.y } ?: H
                if (gr - gl > 20 * dens) {
                    val typed = Keys.typed
                    val shown = if (Keys.kana) Romaji.toKana(typed) else typed
                    Box(
                        Modifier.offset { IntOffset((gl + 6 * dens).roundToInt(), (gt + 4 * dens).roundToInt()) }
                            .size(((gr - gl) / dens - 12).dp, ((gb - gt) / dens - 8).dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(ui.area.copy(alpha = 0.5f))
                            .padding(8.dp),
                    ) {
                        if (typed.isNotEmpty()) {
                            T(shown.takeLast(80) + "▏", ui.style(17), Modifier.align(Alignment.BottomStart))
                            T("×", ui.style(16, ui.sub),
                                Modifier.align(Alignment.TopEnd).clip(RoundedCornerShape(10.dp))
                                    .pointerInput(Unit) { detectTapGestures { Keys.clearTyped() } }.padding(horizontal = 6.dp))
                        }
                    }
                }
            }
            // フュージョンの範囲（なぞっている間だけ、枠を出す）
            if (st.fusion && padActive && !Keys.fullPad && zoneBottom > zoneTop) {
                Box(
                    Modifier.offset { IntOffset(0, zoneTop.roundToInt()) }
                        .size((W / dens).dp, ((zoneBottom - zoneTop) / dens).dp)
                        .border(2.dp, ui.accent, RoundedCornerShape(10.dp))
                )
            }
            rects.forEachIndexed { i, r ->
                if (r.kind == KeyLayout.PADAREA) return@forEachIndexed   // 真ん中のパッドは何も描かない
                val isDown = i in pressed || (r.lPart > 0 && pressed.any { rects.getOrNull(it)?.lPart ?: 0 > 0 })
                val modState = when (r.kind) {
                    KeyLayout.MOD -> Keys.mods[r.code] ?: Keys.OFF
                    KeyLayout.FN -> Keys.fn
                    KeyLayout.LAYER -> if (layer != (if (r.code == KeyLayout.L_FN) 2 else 1)) Keys.OFF else if (symLock) Keys.LOCK else Keys.ONCE
                    else -> Keys.OFF
                }
                val on = isDown || modState != Keys.OFF
                val fnOn = Keys.fn != Keys.OFF
                val label = when {
                    fnOn && r.fnLabel.isNotEmpty() -> r.fnLabel
                    shift && (r.kind == KeyLayout.KEY || r.kind == KeyLayout.SYM) && r.shifted.isNotEmpty() -> r.shifted
                    else -> r.label
                }
                // iOS のキーボードと同じ色分け：文字は白いキー、⇧・⌫・⏎ などの機能キーは灰色のキー
                val isLetterKey = (r.kind == KeyLayout.KEY || r.kind == KeyLayout.SYM) && (r.label.length == 1 || r.label == "space") &&
                    r.code !in setOf(HidKeys.BACKSPACE, HidKeys.ENTER, HidKeys.LEFT, HidKeys.RIGHT, HidKeys.UP, HidKeys.DOWN)
                val c = ui.c
                val bgCol = when {
                    r.kind == KeyLayout.CLICK -> if (isDown) c.keyL else c.keyF   // クリックは機能キーと同じ灰色に青い●
                    modState != Keys.OFF -> c.keyL                // ⇧ などがオンのときは白いキー（iOS と同じ）
                    isLetterKey -> if (isDown) c.keyPressed else c.keyL
                    else -> if (isDown) c.keyL else c.keyF
                }
                val fgCol = when {
                    r.kind == KeyLayout.CLICK -> c.tint
                    modState != Keys.OFF -> c.tint
                    else -> c.keyText
                }
                if (r.kind == KeyLayout.ARROWPAD) {
                    val fnOn2 = Keys.fn != Keys.OFF
                    Box(
                        Modifier
                            .offset { IntOffset(r.x.roundToInt(), r.y.roundToInt()) }
                            .size((r.w / dens).dp, (r.h / dens).dp)
                            .padding(2.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (isDown) ui.accent.copy(alpha = 0.4f) else ui.area)
                            .border(1.dp, ui.line.copy(alpha = 0.6f), RoundedCornerShape(10.dp))
                            .padding(4.dp),
                    ) {
                        val st2 = ui.style(if (fnOn2) 10 else 16, ui.text)
                        T(if (fnOn2) "pg↑" else "↑", st2, Modifier.align(Alignment.TopCenter))
                        T(if (fnOn2) "pg↓" else "↓", st2, Modifier.align(Alignment.BottomCenter))
                        T(if (fnOn2) "home" else "←", st2, Modifier.align(Alignment.CenterStart))
                        T(if (fnOn2) "end" else "→", st2, Modifier.align(Alignment.CenterEnd))
                        T("パッド", ui.style(9, ui.sub.copy(alpha = 0.6f)), Modifier.align(Alignment.Center))
                    }
                    return@forEachIndexed
                }
                Box(
                    Modifier
                        .offset { IntOffset(r.x.roundToInt(), r.y.roundToInt()) }
                        .size((r.w / dens).dp, (r.h / dens).dp)
                        .padding(horizontal = 4.dp, vertical = 3.dp)   // キーの左右のすき間を広めに
                        .then(if (r.lPart > 0) Modifier else Modifier.shadow(1.dp, RoundedCornerShape(7.dp)))   // iOS のキーの下の細い影（L字の ⏎ は重ねるので影なし）
                        .clip(RoundedCornerShape(7.dp))
                        .background(bgCol)
                        .then(if (modState == Keys.LOCK) Modifier.border(2.dp, c.tint, RoundedCornerShape(7.dp)) else Modifier),
                    contentAlignment = Alignment.Center,
                ) {
                    if (r.lPart == 0) {
                        val icon = keyIcon(label)
                        if (icon != null) androidx.compose.material3.Icon(icon, null, Modifier.size(20.dp), tint = fgCol)
                        else T(label, ui.style(keyFontSize(label, r.kind), fgCol, false))
                    }   // L字の ⏎ は記号なし
                }
            }
            if (Keys.fullPad) {
                val c = ui.c
                Box(Modifier.fillMaxSize().clip(RoundedCornerShape(12.dp)).background(c.kb)
                    .border(2.dp, c.tint, RoundedCornerShape(12.dp))) {
                }
            }
            if (showClick || Keys.fullPad) {
                val c = ui.c
                for (side in 0..1) {
                    val x = if (side == 0) 0f else W - btnW
                    for (b in 1..2) {
                        val y0 = if (b == 1) H * 0.05f else H * 0.61f
                        val y1 = if (b == 1) H * 0.58f else H * 0.97f
                        Box(
                            Modifier.offset { IntOffset(x.roundToInt(), y0.roundToInt()) }
                                .size((btnW / dens).dp, ((y1 - y0) / dens).dp)
                                .padding(3.dp)
                                .shadow(2.dp, RoundedCornerShape(12.dp))
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (b == 1) c.tint else c.keyF),
                            contentAlignment = Alignment.Center,
                        ) {
                            MouseGlyph(if (b == 1) Color.White else c.keyText, if (b == 1) Color.White else c.tint, right = b == 2)
                        }
                    }
                }
            }
        }
    }
}

private fun buildRects(rows: List<List<KeyLayout.Def>>, rowH: List<Float>, top0: Float, W: Float, gapW: Float, noZone: Boolean = false): List<KRect> {
    val out = ArrayList<KRect>()
    var y = top0
    // 分割のとき：左手側は左端から、右手側は真ん中のすき間（gapW）のすぐ右から、どの段も同じ位置で始める
    // （Y・H・N が縦にそろう。参考にした折りたたみキーボードと同じ）
    val split = rows.any { r -> r.any { it.flex } }
    // なぞるとトラックパッドになるキー：分割のときは右下の矢印だけ、ふつうのときは文字の3段
    val arrowCodes = setOf(HidKeys.LEFT, HidKeys.RIGHT, HidKeys.UP, HidKeys.DOWN)
    // （iPadのポインタの出る位置は指定できないので、前と同じくキーボード全体＝文字の3段をなぞってポインタを出す）
    val zoneRows = if (rows.size == 4) 0..2 else 1..3
    fun zoneOf(ri: Int, d: KeyLayout.Def) = !noZone && ri in zoneRows && d.kind == KeyLayout.KEY && d.code !in arrowCodes
    fun leftW(r: List<KeyLayout.Def>) = r.takeWhile { !it.flex }.sumOf { it.w.toDouble() }.toFloat()
    fun rightW(r: List<KeyLayout.Def>) = r.dropWhile { !it.flex }.drop(1).sumOf { it.w.toDouble() }.toFloat()
    val maxL = if (split) rows.maxOf { leftW(it) } else 0f
    val total = if (split) maxL + gapW + rows.maxOf { rightW(it) } else 0f
    rows.forEachIndexed { ri, row ->
        val h = rowH[ri]
        val fixed = row.filter { !it.flex }.sumOf { it.w.toDouble() }.toFloat()
        val unit = if (split) W / total else W / fixed
        val flexW = if (split) (maxL + gapW - leftW(row)) else 0f
        var x = 0f
        for (d in row) {
            val w = (if (d.flex) flexW else d.w) * unit
            when {
                d.kind == KeyLayout.GAP -> {}
                d.kind == KeyLayout.PADAREA -> out.add(KRect(0, d.label, "", d.kind, false, x, y, w, h))
                d.kind == KeyLayout.ARROWS -> {
                    val t = w / 3
                    // fn のときは home / pg↑ / pg↓ / end（参考にしたキーボードと同じ）
                    out.add(KRect(HidKeys.LEFT, "←", "", KeyLayout.KEY, false, x, y, t, h, fnCode = HidKeys.HOME, fnLabel = "home"))
                    out.add(KRect(HidKeys.UP, "↑", "", KeyLayout.KEY, false, x + t, y, t, h / 2, fnCode = HidKeys.PAGE_UP, fnLabel = "pg↑"))
                    out.add(KRect(HidKeys.DOWN, "↓", "", KeyLayout.KEY, false, x + t, y + h / 2, t, h / 2, fnCode = HidKeys.PAGE_DOWN, fnLabel = "pg↓"))
                    out.add(KRect(HidKeys.RIGHT, "→", "", KeyLayout.KEY, false, x + 2 * t, y, t, h, fnCode = HidKeys.END, fnLabel = "end"))
                }
                // 矢印キー（2段ぶんの大きさ）：← と → は縦長、真ん中の列に ↑ と ↓
                d.kind == KeyLayout.ARROWPAD && ri + 1 < rowH.size -> {
                    val t = w / 3
                    val hh = h + rowH[ri + 1]
                    out.add(KRect(HidKeys.LEFT, "←", "", KeyLayout.KEY, false, x, y, t, hh, fnCode = HidKeys.HOME, fnLabel = "home"))
                    out.add(KRect(HidKeys.UP, "↑", "", KeyLayout.KEY, false, x + t, y, t, hh / 2, fnCode = HidKeys.PAGE_UP, fnLabel = "pg↑"))
                    out.add(KRect(HidKeys.DOWN, "↓", "", KeyLayout.KEY, false, x + t, y + hh / 2, t, hh / 2, fnCode = HidKeys.PAGE_DOWN, fnLabel = "pg↓"))
                    out.add(KRect(HidKeys.RIGHT, "→", "", KeyLayout.KEY, false, x + 2 * t, y, t, hh, fnCode = HidKeys.END, fnLabel = "end"))
                }
                // 縦2段の ⏎ は、上の段の上側 20% をあけて始める（すぐ上の ⌫ と押し間違えないように）
                d.tall && ri + 1 < rowH.size -> out.add(KRect(d.code, d.label, d.shifted, d.kind, d.sh, x, y + h * 0.2f, w,
                    h * 0.8f + rowH[ri + 1],
                    zone = zoneOf(ri, d),
                    fnCode = d.fnCode, fnLabel = d.fnLabel))
                // L字の ⏎：下に伸ばした部分は、上の段の上から始めて上の ⏎ と重ねる（つなぎ目が見えないように）
                // 上の段の ⏎ を下の段まで縦にのばし、この段の部分（幅が違ってもよい）と重ねる
                d.lExt && ri > 0 -> {
                    val top = out.indexOfLast { it.code == HidKeys.ENTER && it.y < y && it.x < x + w && it.x + it.w > x }
                    if (top >= 0) { val t = out[top]; out[top] = KRect(t.code, t.label, t.shifted, t.kind, t.sh, t.x, t.y, t.w, t.h + h,
                        zone = t.zone, fnCode = t.fnCode, fnLabel = t.fnLabel, mod = t.mod, lPart = 1) }
                    out.add(KRect(d.code, "", "", d.kind, false, x, y, w, h, zone = zoneOf(ri, d), lPart = 2))
                }
                else -> out.add(KRect(d.code, d.label, d.shifted, d.kind, d.sh, x, y, w, h,
                    zone = zoneOf(ri, d),
                    fnCode = d.fnCode, fnLabel = d.fnLabel, mod = d.mod))
            }
            x += w
        }
        y += h
    }
    return out
}

/** マウスの形のアイコン（押す側のボタンだけ塗る）。クリック・副ボタン（右クリック）の表示に使う */
@Composable
private fun MouseGlyph(line: Color, fill: Color, right: Boolean) {
    androidx.compose.foundation.Canvas(Modifier.size(18.dp, 26.dp)) {
        val sw = 1.6.dp.toPx()
        val r = size.width / 2
        val body = androidx.compose.ui.graphics.Path().apply {
            addRoundRect(androidx.compose.ui.geometry.RoundRect(
                sw / 2, sw / 2, size.width - sw / 2, size.height - sw / 2,
                androidx.compose.ui.geometry.CornerRadius(r, r)))
        }
        val split = size.height * 0.42f
        clipPath(body) {
            drawRect(fill, topLeft = Offset(if (right) size.width / 2 else 0f, 0f),
                size = androidx.compose.ui.geometry.Size(size.width / 2, split))
        }
        drawPath(body, line, style = androidx.compose.ui.graphics.drawscope.Stroke(sw))
        drawLine(line, Offset(size.width / 2, sw), Offset(size.width / 2, split), sw)
        drawLine(line, Offset(sw, split), Offset(size.width - sw, split), sw)
    }
}

/** fn の面などのアイコン（ラベルが @ で始まるキー） */
private fun keyIcon(label: String): androidx.compose.ui.graphics.vector.ImageVector? {
    if (!label.startsWith("@")) return null
    val I = androidx.compose.material.icons.Icons.Rounded
    return when (label) {
        "@search" -> I.Search
        "@selectall" -> I.SelectAll
        "@save" -> I.SaveAlt
        "@undo" -> I.Undo
        "@redo" -> I.Redo
        "@cut" -> I.ContentCut
        "@copy" -> I.ContentCopy
        "@paste" -> I.ContentPaste
        "@top" -> I.VerticalAlignTop
        "@bottom" -> I.VerticalAlignBottom
        "@linestart" -> I.FirstPage
        "@lineend" -> I.LastPage
        else -> null
    }
}

// iPhone のキーボードに合わせた文字の大きさ（太さはすべてふつう。オンのときは色だけ変える）
//  文字のキー（a・1・! など）：大きく／記号のキー（⇧ ⌫ ⏎ ⌘ 矢印など）：中くらい／文字の機能キー（space・英数・ctrl など）：小さめ
private const val GLYPHS = "⇧⌫⏎⌘⇥⌦⇞⇟↑↓←→⌥"
private fun keyFontSize(label: String, kind: Int): Int = when {
    label.length == 1 && label[0] !in GLYPHS && (kind == KeyLayout.KEY || kind == KeyLayout.SYM) -> 21
    label.isNotEmpty() && label.all { it in GLYPHS } -> 18
    label.any { it in GLYPHS } -> 16   // ⌥← など
    else -> 15
}
