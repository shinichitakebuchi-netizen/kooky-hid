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

    fun tapMod(m: Int) {
        mods[m] = when (mods[m]) { OFF -> ONCE; ONCE -> LOCK; else -> OFF }
    }

    private fun clearOnce() {
        if (fn == ONCE) fn = OFF
        for (k in mods.keys.toList()) if (mods[k] == ONCE) mods[k] = OFF
    }

    fun down(code: Int) {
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
    // 物理ボタンは押している時間が長くなりがちで、そのまま「押しっぱなし」を送るとiPadで長押し（メニュー）になる。
    // そこで押した瞬間に「押して離す」を1回だけ送る（＝ふつうのクリック）。
    // 押したまま 0.5 秒以上たってからポインタを動かしたときだけ、ボタンを押しっぱなしにしてドラッグにする。
    private var volDrag = 0
    private var volT0 = 0L
    private const val VOL_DRAG_MS = 500L

    fun volPress(b: Int) {
        // ⇧ などを押しているとき・ほかのボタンを押しているときは今まで通り。ふつうは Hid.click（離す報告を確実に送る）
        if (mask() != 0 || buttons != 0 || held.isNotEmpty()) click(b) else Hid.click(b)
        volDrag = if (b == 1) 1 else 0      // ドラッグは左クリックだけ
        volT0 = android.os.SystemClock.uptimeMillis()
    }

    fun volRelease(b: Int) {
        if (buttons and b != 0) buttonUp(b)
        if (volDrag == b) volDrag = 0
    }

    fun move(dx: Int, dy: Int) {
        if (dx == 0 && dy == 0) return
        if (volDrag != 0 && buttons == 0 && android.os.SystemClock.uptimeMillis() - volT0 >= VOL_DRAG_MS) {
            buttonDown(volDrag)   // 音量＋を押したままなぞった → ドラッグ
        }
        Hid.mouse(buttons, dx, dy, 0)
    }
    fun scroll(n: Int) { if (n != 0) Hid.mouse(buttons, 0, 0, n) }
    fun hscroll(n: Int) { if (n != 0) Hid.mouse(buttons, 0, 0, 0, n) }

    /** 接続が切れたときなどに全部離す */
    fun releaseAll() {
        held.clear(); buttons = 0
        Hid.keyboard(0, emptyList()); Hid.mouse(0, 0, 0, 0)
    }
}
