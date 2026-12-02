package jp.kooky.hid

/**
 * 「キー」タブのキーボード配置（一般的なキーボードの並びを、真ん中で左右に分けた形）。
 * 設定の「iPad側のキーボード配列」に合わせて US配列 / JIS配列 を切り替える。
 * 各段の幅の合計は 14.5（キー）＋ 1.2（真ん中のすき間）にそろえる。
 */
object KeyLayout {
    const val KEY = 0
    const val MOD = 1      // 修飾キー（タップで 1回だけ→固定→解除）
    const val ARROWS = 2   // 矢印の逆T字
    const val GAP = 3      // 真ん中のすき間
    const val CLICK = 4    // 一番下の段の真ん中：クリック（モキボの赤いボタンと同じ考え方）

    private const val GAP_W = 1.2f

    data class Def(
        val label: String,
        val code: Int,
        val w: Float = 1f,
        val shifted: String = "",
        val kind: Int = KEY,
    )

    private fun k(label: String, code: Int, shifted: String = "", w: Float = 1f) = Def(label, code, w, shifted)
    private fun letters(s: String) = s.map { Def(it.toString(), HidKeys.letter(it), 1f, it.uppercaseChar().toString()) }
    private fun mod(label: String, bit: Int, w: Float) = Def(label, bit, w, kind = MOD)
    private val gap = Def("", 0, GAP_W, kind = GAP)

    // 上の段（よく使う操作キー）
    private val util = listOf(
        k("esc", HidKeys.ESC, w = 1.5f), k("F2", HidKeys.F2, w = 1.5f),
        k("home", HidKeys.HOME, w = 2.15f), k("end", HidKeys.END, w = 2.15f),
        gap,
        k("pg↑", HidKeys.PAGE_UP, w = 1.8f), k("pg↓", HidKeys.PAGE_DOWN, w = 1.8f),
        k("del", HidKeys.DELETE, w = 1.8f), k("tab", HidKeys.TAB, w = 1.8f),
    )

    // 一番下の段（Macと同じ並び。スペースは左右に1つずつ）
    private val bottom = listOf(
        mod("ctrl", HidKeys.CTRL, 1.1f), mod("opt", HidKeys.ALT, 1.1f), mod("⌘", HidKeys.CMD, 1.3f),
        k("英数", HidKeys.EISU, w = 1.2f), k("space", HidKeys.SPACE, w = 1.3f),
        Def("●", 0, GAP_W, kind = CLICK),
        k("space", HidKeys.SPACE, w = 1.3f), k("かな", HidKeys.KANA, w = 1.2f),
        mod("⌘", HidKeys.CMD, 1.3f), mod("opt", HidKeys.ALT, 1.1f),
        Def("", 0, 3.6f, kind = ARROWS),
    )

    private val us: List<List<Def>> = listOf(
        util,
        listOf(
            k("`", 0x35, "~"), k("1", 0x1E, "!"), k("2", 0x1F, "@"), k("3", 0x20, "#"), k("4", 0x21, "$"),
            k("5", 0x22, "%"), k("6", 0x23, "^"),
            gap,
            k("7", 0x24, "&"), k("8", 0x25, "*"), k("9", 0x26, "("),
            k("0", 0x27, ")"), k("-", 0x2D, "_"), k("=", 0x2E, "+"), k("⌫", HidKeys.BACKSPACE, w = 1.5f),
        ),
        listOf(k("tab", HidKeys.TAB, w = 1.5f)) + letters("qwert") + gap + letters("yuiop") +
            listOf(k("[", 0x2F, "{"), k("]", 0x30, "}"), k("\\", 0x31, "|")),
        listOf(k("caps", 0x39, w = 1.75f)) + letters("asdfg") + gap + letters("hjkl") +
            listOf(k(";", 0x33, ":"), k("'", 0x34, "\""), k("⏎", HidKeys.ENTER, w = 1.75f)),
        listOf(mod("⇧", HidKeys.SHIFT, 2.25f)) + letters("zxcvb") + gap + letters("nm") +
            listOf(k(",", 0x36, "<"), k(".", 0x37, ">"), k("/", 0x38, "?"), mod("⇧", HidKeys.SHIFT, 2.25f)),
        bottom,
    )

    // JIS配列（Enterは1つだけ）
    private val jis: List<List<Def>> = listOf(
        util,
        listOf(
            k("1", 0x1E, "!"), k("2", 0x1F, "\""), k("3", 0x20, "#"), k("4", 0x21, "$"), k("5", 0x22, "%"),
            k("6", 0x23, "&"),
            gap,
            k("7", 0x24, "'"), k("8", 0x25, "("), k("9", 0x26, ")"), k("0", 0x27),
            k("-", 0x2D, "="), k("^", 0x2E, "~"), k("¥", 0x89, "|"), k("⌫", HidKeys.BACKSPACE, w = 1.5f),
        ),
        listOf(k("tab", HidKeys.TAB, w = 2f)) + letters("qwert") + gap + letters("yuiop") +
            listOf(k("@", 0x2F, "`"), k("[", 0x30, "{", w = 1.5f)),
        listOf(k("caps", 0x39)) + letters("asdfg") + gap + letters("hjkl") +
            listOf(k(";", 0x33, "+"), k(":", 0x34, "*"), k("]", 0x32, "}"), k("⏎", HidKeys.ENTER, w = 1.5f)),
        listOf(mod("⇧", HidKeys.SHIFT, 2f)) + letters("zxcvb") + gap + letters("nm") +
            listOf(k(",", 0x36, "<"), k(".", 0x37, ">"), k("/", 0x38, "?"), k("\\", 0x87, "_"), mod("⇧", HidKeys.SHIFT, 1.5f)),
        bottom,
    )

    fun rows(jisLayout: Boolean): List<List<Def>> = if (jisLayout) jis else us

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

    private val usChars by lazy { charMap(us) }
    private val jisChars by lazy { charMap(jis) }

    /** 画面に出す文字。表示しないキー（矢印など）は null */
    fun charFor(code: Int, shift: Boolean, jisLayout: Boolean): String? {
        val p = (if (jisLayout) jisChars else usChars)[code] ?: return null
        return if (shift) p.second else p.first
    }
}
