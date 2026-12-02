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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerId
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
    val x: Float, val y: Float, val w: Float, val h: Float,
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

/** キーボード本体。キーの場所を自分で計算して、触れた場所（補正つき）からキーを決める */
@Composable
private fun KeyboardArea(ui: Ui, st: Settings, update: (Settings) -> Unit, wide: Boolean) {
    val dens = LocalDensity.current.density
    val shift = (Keys.mods[HidKeys.SHIFT] ?: Keys.OFF) != Keys.OFF
    val pressed = remember { mutableStateListOf<Int>() }
    val stNow by rememberUpdatedState(st)
    val updateNow by rememberUpdatedState(update)

    BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal = 2.dp, vertical = if (wide) 2.dp else 6.dp)) {
        val W = constraints.maxWidth.toFloat()
        val H = constraints.maxHeight.toFloat()
        val rows = KeyLayout.rows(st.jis)
        val rowH: List<Float> = if (wide) {
            val ws = rows.indices.map { if (it == 0) 0.8f else 1f }
            ws.map { it / ws.sum() * H }
        } else rows.indices.map { (if (it == 0) 36f else 48f) * dens }
        val top0 = if (wide) 0f else max(0f, H - rowH.sum())   // 縦向きは下にそろえる
        val rects = remember(st.jis, W, H, st.gapW, wide) { buildRects(rows, rowH, top0, W, st.gapW) }
        val half = W / 2

        Box(
            Modifier.fillMaxSize().pointerInput(rects, st.lDx, st.lDy, st.rDx, st.rDy) {
                awaitPointerEventScope {
                    val active = HashMap<PointerId, Int>()
                    while (true) {
                        val ev = awaitPointerEvent()
                        for (c in ev.changes) {
                            if (c.pressed && !c.previousPressed) {
                                val p: Offset = c.position
                                val left = p.x < half
                                val qx = p.x - (if (left) stNow.lDx else stNow.rDx) * dens
                                val qy = p.y - (if (left) stNow.lDy else stNow.rDy) * dens
                                val i = rects.indexOfFirst { it.contains(qx, qy) }
                                if (i >= 0) {
                                    active[c.id] = i
                                    pressed.add(i)
                                    val r = rects[i]
                                    ui.buzz()
                                    when {
                                        r.kind == KeyLayout.MOD -> Keys.tapMod(r.code)
                                        KeyCalib.running ->
                                            KeyCalib.onKey(r.code, p.x, p.y, rects, dens, half, stNow, updateNow)
                                        else -> Keys.down(r.code)
                                    }
                                }
                                c.consume()
                            } else if (!c.pressed && c.previousPressed) {
                                val i = active.remove(c.id)
                                if (i != null) {
                                    pressed.remove(i)
                                    val r = rects[i]
                                    if (r.kind == KeyLayout.KEY && !KeyCalib.running) Keys.up(r.code)
                                }
                                c.consume()
                            }
                        }
                    }
                }
            }
        ) {
            rects.forEachIndexed { i, r ->
                val isDown = i in pressed
                val modState = if (r.kind == KeyLayout.MOD) (Keys.mods[r.code] ?: Keys.OFF) else Keys.OFF
                val on = isDown || modState != Keys.OFF
                val label = if (shift && r.shifted.isNotEmpty()) r.shifted else r.label
                Box(
                    Modifier
                        .offset { IntOffset(r.x.roundToInt(), r.y.roundToInt()) }
                        .size((r.w / dens).dp, (r.h / dens).dp)
                        .padding(2.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(if (on) ui.accent else if (r.kind == KeyLayout.MOD) ui.area else ui.raised)
                        .then(if (modState == Keys.LOCK) Modifier.border(2.dp, ui.text, RoundedCornerShape(6.dp)) else Modifier),
                    contentAlignment = Alignment.Center,
                ) {
                    T(label, ui.style(if (label.length > 1) 11 else 15, if (on) ui.bg else ui.text, modState != Keys.OFF))
                }
            }
        }
    }
}

private fun buildRects(rows: List<List<KeyLayout.Def>>, rowH: List<Float>, top0: Float, W: Float, gapW: Float): List<KRect> {
    val out = ArrayList<KRect>()
    var y = top0
    rows.forEachIndexed { ri, row ->
        val h = rowH[ri]
        val sum = row.sumOf { (if (it.kind == KeyLayout.GAP) gapW else it.w).toDouble() }.toFloat()
        val unit = W / sum
        var x = 0f
        for (d in row) {
            val w = (if (d.kind == KeyLayout.GAP) gapW else d.w) * unit
            when (d.kind) {
                KeyLayout.GAP -> {}
                KeyLayout.ARROWS -> {
                    val t = w / 3
                    out.add(KRect(HidKeys.LEFT, "←", "", KeyLayout.KEY, x, y, t, h))
                    out.add(KRect(HidKeys.UP, "↑", "", KeyLayout.KEY, x + t, y, t, h / 2))
                    out.add(KRect(HidKeys.DOWN, "↓", "", KeyLayout.KEY, x + t, y + h / 2, t, h / 2))
                    out.add(KRect(HidKeys.RIGHT, "→", "", KeyLayout.KEY, x + 2 * t, y, t, h))
                }
                else -> out.add(KRect(d.code, d.label, d.shifted, d.kind, x, y, w, h))
            }
            x += w
        }
        y += h
    }
    return out
}
