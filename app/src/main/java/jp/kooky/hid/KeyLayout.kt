package jp.kooky.hid

/**
 * 「キー」タブのキーボード配置。
 * スマホを横向きにして両手で包むように持ち、親指で打つことを前提にしている。
 *  ・文字の段には英字だけを置き、記号（; ' , . / など）は「記号」キーで切り替える別の面へ
 *  ・⏎ は右端に縦2段ぶんの大きさ、ー と ⌫ はその上に半分ずつ並べる。⇧ は左右の端に
 *  ・、と 。は一番下の段（右の親指の近く）
 * 各段の幅の合計は 12 にそろえる。
 */
object KeyLayout {
    const val KEY = 0
    const val MOD = 1      // 修飾キー（タップで 1回だけ→固定→解除）
    const val ARROWS = 2   // 矢印の逆T字
    const val GAP = 3      // すき間（今は使っていない）
    const val CLICK = 4    // 一番下の段の真ん中：クリック（モキボの赤いボタンと同じ考え方）
    const val SYM = 5      // 記号（押した瞬間に1回打つ。sh=true なら ⇧ をつけて送る）
    const val LAYER = 6    // 「記号」の面に切り替える

    data class Def(
        val label: String,
        val code: Int,
        val w: Float = 1f,
        val shifted: String = "",
        val kind: Int = KEY,
        val sh: Boolean = false,
        val tall: Boolean = false,   // 下の段までのびる（縦2段ぶんの ⏎）
    )

    private fun k(label: String, code: Int, shifted: String = "", w: Float = 1f) = Def(label, code, w, shifted)
    private fun letters(s: String) = s.map { Def(it.toString(), HidKeys.letter(it), 1f, it.uppercaseChar().toString()) }
    private fun mod(label: String, bit: Int, w: Float) = Def(label, bit, w, kind = MOD)
    private fun sy(label: String, code: Int, sh: Boolean = false, w: Float = 1f) = Def(label, code, w, kind = SYM, sh = sh)

    private const val U = 4f / 3f

    // 上の段（よく使う操作キー。親指から遠いので、たまに使うものだけ）
    private val util = listOf(
        k("esc", HidKeys.ESC, w = U), k("tab", HidKeys.TAB, w = U), mod("opt", HidKeys.ALT, U),
        k("F2", HidKeys.F2, w = U), k("home", HidKeys.HOME, w = U), k("end", HidKeys.END, w = U),
        k("pg↑", HidKeys.PAGE_UP, w = U), k("pg↓", HidKeys.PAGE_DOWN, w = U), k("del", HidKeys.DELETE, w = U),
    )

    // 一番下の段：スペースは左右の親指に1つずつ、真ん中の●はクリック
    private val bottom = listOf(
        mod("ctrl", HidKeys.CTRL, 0.9f), mod("⌘", HidKeys.CMD, 1f), k("英数", HidKeys.EISU, w = 1f),
        k("space", HidKeys.SPACE, w = 1.8f), Def("●", 0, 0.9f, kind = CLICK), k("space", HidKeys.SPACE, w = 1.8f),
        k("かな", HidKeys.KANA, w = 1f), k("、", HidKeys.COMMA, w = 0.8f), k("。", HidKeys.PERIOD, w = 0.8f),
        Def("", 0, 2f, kind = ARROWS),
    )

    // 段のずれ（ふつうのキーボードと同じ）：1 の段を基準に、Q は 0.5、A は 0.75、Z は 1.25 キー右から始まる
    private fun gapOf(w: Float) = Def("", 0, w, kind = GAP)
    private val bigEnter = Def("⏎", HidKeys.ENTER, 1.5f, tall = true)
    private val underEnter = gapOf(1.5f)   // ⏎ が下にのびてくる場所

    private fun lettersRows(): List<List<Def>> = listOf(
        listOf(gapOf(0.5f)) + letters("qwertyuiop") + bigEnter,
        listOf(Def("記号", 0, 0.75f, kind = LAYER)) + letters("asdfghjkl") + gapOf(0.75f) + underEnter,
        listOf(mod("⇧", HidKeys.SHIFT, 1.25f)) + letters("zxcvbnm") + mod("⇧", HidKeys.SHIFT, 3.75f),
    )

    // ── US配列 ──
    private val usNumbers = listOf(
        k("1", 0x1E, "!"), k("2", 0x1F, "@"), k("3", 0x20, "#"), k("4", 0x21, "$"), k("5", 0x22, "%"),
        k("6", 0x23, "^"), k("7", 0x24, "&"), k("8", 0x25, "*"), k("9", 0x26, "("), k("0", 0x27, ")"),
        k("ー", HidKeys.MINUS, "_"), k("⌫", HidKeys.BACKSPACE),
    )
    private val usSym = listOf(
        listOf(
            sy("!", 0x1E, true), sy("@", 0x1F, true), sy("#", 0x20, true), sy("$", 0x21, true), sy("%", 0x22, true),
            sy("^", 0x23, true), sy("&", 0x24, true), sy("*", 0x25, true), sy("(", 0x26, true), sy(")", 0x27, true),
            sy("-", 0x2D), k("⌫", HidKeys.BACKSPACE),
        ),
        listOf(
            gapOf(0.5f),
            sy("[", 0x2F), sy("]", 0x30), sy("{", 0x2F, true), sy("}", 0x30, true), sy("\\", 0x31),
            sy("|", 0x31, true), sy("`", 0x35), sy("~", 0x35, true), sy("_", 0x2D, true), sy("+", 0x2E, true),
            bigEnter,
        ),
        listOf(
            Def("ABC", 0, 0.75f, kind = LAYER),
            sy(";", 0x33), sy(":", 0x33, true), sy("'", 0x34), sy("\"", 0x34, true),
            sy(",", 0x36), sy(".", 0x37), sy("/", 0x38), sy("?", 0x38, true), sy("=", 0x2E),
            gapOf(0.75f), underEnter,
        ),
    )

    // ── JIS配列 ──
    private val jisNumbers = listOf(
        k("1", 0x1E, "!"), k("2", 0x1F, "\""), k("3", 0x20, "#"), k("4", 0x21, "$"), k("5", 0x22, "%"),
        k("6", 0x23, "&"), k("7", 0x24, "'"), k("8", 0x25, "("), k("9", 0x26, ")"), k("0", 0x27),
        k("ー", HidKeys.MINUS, "="), k("⌫", HidKeys.BACKSPACE),
    )
    private val jisSym = listOf(
        listOf(
            sy("!", 0x1E, true), sy("\"", 0x1F, true), sy("#", 0x20, true), sy("$", 0x21, true), sy("%", 0x22, true),
            sy("&", 0x23, true), sy("'", 0x24, true), sy("(", 0x25, true), sy(")", 0x26, true),
            sy("=", 0x2D, true), sy("~", 0x2E, true), k("⌫", HidKeys.BACKSPACE),
        ),
        listOf(
            gapOf(0.5f),
            sy("@", 0x2F), sy("`", 0x2F, true), sy("[", 0x30), sy("{", 0x30, true), sy("]", 0x32),
            sy("}", 0x32, true), sy("\\", 0x87), sy("_", 0x87, true), sy("^", 0x2E), sy("¥", 0x89),
            bigEnter,
        ),
        listOf(
            Def("ABC", 0, 0.75f, kind = LAYER),
            sy(";", 0x33), sy("+", 0x33, true), sy(":", 0x34), sy("*", 0x34, true),
            sy(",", 0x36), sy(".", 0x37), sy("/", 0x38), sy("?", 0x38, true), sy("|", 0x89, true),
            gapOf(0.75f), underEnter,
        ),
    )

    /** 6段：操作キー・数字（記号）・Q段・A段・Z段・一番下 */
    fun rows(jisLayout: Boolean, symbols: Boolean = false): List<List<Def>> {
        val letterRows = lettersRows()
        val mid = if (symbols) (if (jisLayout) jisSym else usSym) + listOf(letterRows[2])
        else listOf(if (jisLayout) jisNumbers else usNumbers) + letterRows
        return listOf(util) + mid + listOf(bottom)
    }

    // 打った文字の表示用：キー番号 → (ふつう, ⇧のとき)
    private fun charMap(rows: List<List<Def>>): Map<Int, Pair<String, String>> {
        val m = HashMap<Int, Pair<String, String>>()
        for (row in rows) for (d in row) {
            if (d.kind != KEY || d.label.length != 1 || m.containsKey(d.code)) continue
            m[d.code] = d.label to d.shifted.ifEmpty { d.label }
        }
        m[HidKeys.SPACE] = " " to " "
        return m
    }

    private val usChars by lazy { charMap(rows(false)) }
    private val jisChars by lazy { charMap(rows(true)) }

    /** 画面に出す文字。表示しないキー（矢印など）は null */
    fun charFor(code: Int, shift: Boolean, jisLayout: Boolean): String? {
        val p = (if (jisLayout) jisChars else usChars)[code] ?: return null
        return if (shift) p.second else p.first
    }
}
