package jp.kooky.hid

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** キーボードの番号（USB HID の Usage ID）と、文字→キーの対応 */
object HidKeys {
    // 修飾キー（左側）
    const val CTRL = 0x01
    const val SHIFT = 0x02
    const val ALT = 0x04   // iPadでは option
    const val CMD = 0x08   // iPadでは command

    const val ENTER = 0x28
    const val ESC = 0x29
    const val BACKSPACE = 0x2A
    const val TAB = 0x2B
    const val SPACE = 0x2C
    const val MINUS = 0x2D
    const val COMMA = 0x36
    const val PERIOD = 0x37
    const val SLASH = 0x38
    const val F2 = 0x3B
    const val HOME = 0x4A
    const val PAGE_UP = 0x4B
    const val DELETE = 0x4C
    const val END = 0x4D
    const val PAGE_DOWN = 0x4E
    const val RIGHT = 0x4F
    const val LEFT = 0x50
    const val DOWN = 0x51
    const val UP = 0x52
    const val KANA = 0x90    // かな（LANG1）
    const val EISU = 0x91    // 英数（LANG2）

    fun letter(c: Char): Int = 0x04 + (c.lowercaseChar() - 'a')
    fun digit(c: Char): Int = if (c == '0') 0x27 else 0x1E + (c - '1')

    data class K(val code: Int, val shift: Boolean = false)

    private val common: Map<Char, K> = mapOf(
        ' ' to K(SPACE), '\n' to K(ENTER), '\t' to K(TAB),
        ',' to K(COMMA), '<' to K(COMMA, true), '.' to K(PERIOD), '>' to K(PERIOD, true),
        '/' to K(SLASH), '?' to K(SLASH, true), '-' to K(MINUS), '!' to K(0x1E, true),
        '#' to K(0x20, true), '$' to K(0x21, true), '%' to K(0x22, true),
    )

    // US配列
    private val us: Map<Char, K> = common + mapOf(
        '@' to K(0x1F, true), '^' to K(0x23, true), '&' to K(0x24, true), '*' to K(0x25, true),
        '(' to K(0x26, true), ')' to K(0x27, true), '_' to K(MINUS, true),
        '=' to K(0x2E), '+' to K(0x2E, true), '[' to K(0x2F), '{' to K(0x2F, true),
        ']' to K(0x30), '}' to K(0x30, true), '\\' to K(0x31), '|' to K(0x31, true),
        ';' to K(0x33), ':' to K(0x33, true), '\'' to K(0x34), '"' to K(0x34, true),
        '`' to K(0x35), '~' to K(0x35, true),
    )

    // JIS配列
    private val jisMap: Map<Char, K> = common + mapOf(
        '"' to K(0x1F, true), '&' to K(0x23, true), '\'' to K(0x24, true),
        '(' to K(0x25, true), ')' to K(0x26, true),
        '=' to K(MINUS, true), '^' to K(0x2E), '~' to K(0x2E, true),
        '@' to K(0x2F), '`' to K(0x2F, true), '[' to K(0x30), '{' to K(0x30, true),
        ']' to K(0x32), '}' to K(0x32, true), ';' to K(0x33), '+' to K(0x33, true),
        ':' to K(0x34), '*' to K(0x34, true), '\\' to K(0x87), '_' to K(0x87, true),
        '|' to K(0x89, true), '¥' to K(0x89),
    )

    fun forChar(c: Char, jis: Boolean): K? = when (c) {
        in 'a'..'z' -> K(letter(c))
        in 'A'..'Z' -> K(letter(c), true)
        in '0'..'9' -> K(digit(c))
        '\r' -> null
        else -> (if (jis) jisMap else us)[c]
    }
}

/**
 * 画面のキーの状態。修飾キーは「1回押す＝次の1回だけ」「2回押す＝固定」「3回押す＝解除」。
 * iPadに修飾キーだけを押しっぱなしで送らないよう、ほかのキーと一緒のときだけ送る。
 */
object Keys {
    const val OFF = 0
    const val ONCE = 1
    const val LOCK = 2
    const val HOLD = 3   // 画面のキーを押している間だけ（離すと戻る）

    val mods = mutableStateMapOf(
        HidKeys.CMD to OFF, HidKeys.CTRL to OFF, HidKeys.ALT to OFF, HidKeys.SHIFT to OFF,
    )
    private val held = ArrayList<Int>()
    private var buttons = 0

    /** iPad側の配列（画面に出す文字を決めるため。設定から入れる） */
    var jis = false

    /** 打った文字（上の帯に表示する）。iPad側の変換結果ではなく、押したキーの文字 */
    var typed by mutableStateOf("")
        private set

    /** 表示をひらがなにするか（かな→オン、英数→オフ、入力切替で反転。iPad側の状態は分からないので推定） */
    var kana by mutableStateOf(true)

    private fun record(code: Int) {
        val m = mask()
        if (m and (HidKeys.CMD or HidKeys.CTRL or HidKeys.ALT) != 0) return   // ショートカットは表示しない
        when (code) {
            HidKeys.KANA -> kana = true
            HidKeys.EISU -> kana = false
            HidKeys.BACKSPACE -> typed = typed.dropLast(1)
            HidKeys.ENTER, HidKeys.ESC -> typed = ""
            else -> {
                val c = KeyLayout.charFor(code, m and HidKeys.SHIFT != 0, jis) ?: return
                typed = (typed + c).takeLast(200)
            }
        }
    }

    fun clearTyped() { typed = "" }

    /** 記号キーなど、ラベルをそのまま表示に足す */
    fun recordLabel(s: String) {
        if (mask() and (HidKeys.CMD or HidKeys.CTRL or HidKeys.ALT) != 0) return
        typed = (typed + s).takeLast(200)
    }

    fun mask(): Int = mods.entries.filter { it.value != OFF }.fold(0) { a, e -> a or e.key }

    /** fn（iPadには送らない）。修飾キーと同じく 1回だけ→固定→解除 */
    var fn by mutableStateOf(OFF)
        private set

    fun tapFn() { fn = when (fn) { OFF -> ONCE; ONCE -> LOCK; else -> OFF } }

    // ── 修飾キー・fn：押している間だけ。離すと戻る。さっと2回タップで固定（固定中にさっとタップで解除） ──
    // key：修飾キーのビット。fn は FN_KEY
    const val FN_KEY = 0x100
    private val downAt = HashMap<Int, Long>()
    private val wasLock = HashMap<Int, Boolean>()
    private val used = HashMap<Int, Boolean>()
    private val lastTap = HashMap<Int, Long>()
    private const val TAP_MS = 250L
    private const val DOUBLE_MS = 400L

    private fun getS(k: Int) = if (k == FN_KEY) fn else (mods[k] ?: OFF)
    private fun setS(k: Int, v: Int) { if (k == FN_KEY) fn = v else mods[k] = v }

    fun holdPress(k: Int) {
        val now = android.os.SystemClock.uptimeMillis()
        wasLock[k] = getS(k) == LOCK
        if (getS(k) != LOCK) setS(k, HOLD)
        downAt[k] = now; used[k] = false
    }

    fun holdRelease(k: Int) {
        val now = android.os.SystemClock.uptimeMillis()
        val quick = now - (downAt[k] ?: 0L) < TAP_MS && used[k] != true
        if (wasLock[k] == true) {
            setS(k, if (quick) OFF else LOCK)
            lastTap[k] = 0L
        } else if (quick && now - (lastTap[k] ?: 0L) < DOUBLE_MS) {
            setS(k, LOCK); lastTap[k] = 0L
        } else {
            setS(k, OFF)
            lastTap[k] = if (quick) now else 0L
        }
        if (k != FN_KEY && held.isNotEmpty()) Hid.keyboard(mask(), held.toList())
    }

    /** 修飾キーを押している間にほかのキーを使った（離しても「タップ」とみなさない） */
    private fun markUsed() {
        for (k in downAt.keys) if (getS(k) == HOLD) used[k] = true
    }

    fun tapMod(m: Int) {
        mods[m] = when (mods[m]) { OFF -> ONCE; ONCE -> LOCK; else -> OFF }
    }

    private fun clearOnce() {
        if (fn == ONCE) fn = OFF
        for (k in mods.keys.toList()) if (mods[k] == ONCE) mods[k] = OFF
    }

    fun down(code: Int) {
        markUsed()
        record(code)
        if (code !in held && held.size < 6) held.add(code)
        Hid.keyboard(mask(), held.toList())
    }

    fun up(code: Int) {
        held.remove(code)
        if (held.isEmpty()) {
            Hid.keyboard(0, emptyList())
            if (buttons == 0) clearOnce()
        } else Hid.keyboard(mask(), held.toList())
    }

    /** ショートカット（例：command＋C）。画面で選んでいる修飾キーも足す */
    fun combo(mod: Int, code: Int) {
        markUsed()
        if (mod == HidKeys.CTRL && code == HidKeys.SPACE) kana = !kana   // 入力切替
        Hid.keyboard(mod or mask(), listOf(code))
        Hid.keyboard(0, emptyList())
        clearOnce()
    }

    // ── マウス ──
    fun buttonDown(b: Int) {
        if (buttons == 0 && mask() != 0) Hid.keyboard(mask(), held.toList())   // Shift＋クリックなど
        buttons = buttons or b
        Hid.mouse(buttons, 0, 0, 0)
    }

    fun buttonUp(b: Int) {
        buttons = buttons and b.inv()
        Hid.mouse(buttons, 0, 0, 0)
        if (buttons == 0 && held.isEmpty()) {
            if (mask() != 0) Hid.keyboard(0, emptyList())
            clearOnce()
        }
    }

    fun click(b: Int) { buttonDown(b); buttonUp(b) }

    // ── 音量ボタンのクリック ──
    // 押した瞬間に「押して離す」を1回だけ送る（＝ふつうのクリック）。押したままにはしない。
    // （前は「0.5秒押したまま動かすとドラッグ」にしていたが、これが長押しの原因になりうるのでやめた）
    fun volPress(b: Int) {
        markUsed()
        val m = mask()
        if (m != 0) Hid.keyboard(m, held.toList())   // ⇧＋クリックなど
        Hid.click(b)
        if (m != 0) {
            if (held.isEmpty()) Hid.keyboard(0, emptyList())
            clearOnce()
        }
    }

    fun volRelease(b: Int) {}

    /** 接続ボタン（または音量ボタン）を押している間：キーボード全体がトラックパッド */
    var fullPad by mutableStateOf(false)

    /** 数字（テンキー）の面 */
    var numMode by mutableStateOf(false)

    fun move(dx: Int, dy: Int) {
        if (dx == 0 && dy == 0) return
        Hid.mouse(buttons, dx, dy, 0)
    }
    fun scroll(n: Int) { if (n != 0) Hid.mouse(buttons, 0, 0, n) }
    fun hscroll(n: Int) { if (n != 0) Hid.hscrollShift(n, if (held.isEmpty()) 0 else mask(), held.toList()) }

    /** 接続が切れたときなどに全部離す */
    fun releaseAll() {
        held.clear(); buttons = 0
        for (k in mods.keys.toList()) if (mods[k] == HOLD) mods[k] = OFF
        if (fn == HOLD) fn = OFF
        Hid.keyboard(0, emptyList()); Hid.mouse(0, 0, 0, 0)
    }
}
