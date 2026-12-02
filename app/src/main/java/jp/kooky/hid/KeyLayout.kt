package jp.kooky.hid

/**
 * 「キー」タブのキーボード配置（一般的なキーボードと同じ並び）。
 * 設定の「iPad側のキーボード配列」に合わせて US配列 / JIS配列 を切り替える。
 * 各段の幅の合計は 14.5 にそろえる。
 */
object KeyLayout {
    const val KEY = 0
    const val MOD = 1      // 修飾キー（タップで 1回だけ→固定→解除）
    const val ARROWS = 2   // 矢印の逆T字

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

    // 上の段（よく使う操作キー）
    private val util = listOf(
        k("esc", HidKeys.ESC, w = 1.5f), k("F2", HidKeys.F2, w = 1.5f),
        k("home", HidKeys.HOME, w = 1.9f), k("end", HidKeys.END, w = 1.9f),
        k("pg↑", HidKeys.PAGE_UP, w = 1.9f), k("pg↓", HidKeys.PAGE_DOWN, w = 1.9f),
        k("del", HidKeys.DELETE, w = 1.9f), k("tab", HidKeys.TAB, w = 2f),
    )

    // 一番下の段（Macと同じ並び）
    private val bottom = listOf(
        mod("ctrl", HidKeys.CTRL, 1.1f), mod("opt", HidKeys.ALT, 1.1f), mod("⌘", HidKeys.CMD, 1.3f),
        k("英数", HidKeys.EISU, w = 1.2f), k("space", HidKeys.SPACE, w = 2.6f), k("かな", HidKeys.KANA, w = 1.2f),
        mod("⌘", HidKeys.CMD, 1.3f), mod("opt", HidKeys.ALT, 1.1f),
        Def("", 0, 3.6f, kind = ARROWS),
    )

    private val us: List<List<Def>> = listOf(
        util,
        listOf(
            k("`", 0x35, "~"), k("1", 0x1E, "!"), k("2", 0x1F, "@"), k("3", 0x20, "#"), k("4", 0x21, "$"),
            k("5", 0x22, "%"), k("6", 0x23, "^"), k("7", 0x24, "&"), k("8", 0x25, "*"), k("9", 0x26, "("),
            k("0", 0x27, ")"), k("-", 0x2D, "_"), k("=", 0x2E, "+"), k("⌫", HidKeys.BACKSPACE, w = 1.5f),
        ),
        listOf(k("tab", HidKeys.TAB, w = 1.5f)) + letters("qwertyuiop") +
            listOf(k("[", 0x2F, "{"), k("]", 0x30, "}"), k("\\", 0x31, "|")),
        listOf(k("caps", 0x39, w = 1.75f)) + letters("asdfghjkl") +
            listOf(k(";", 0x33, ":"), k("'", 0x34, "\""), k("⏎", HidKeys.ENTER, w = 1.75f)),
        listOf(mod("⇧", HidKeys.SHIFT, 2.25f)) + letters("zxcvbnm") +
            listOf(k(",", 0x36, "<"), k(".", 0x37, ">"), k("/", 0x38, "?"), mod("⇧", HidKeys.SHIFT, 2.25f)),
        bottom,
    )

    private val jis: List<List<Def>> = listOf(
        util,
        listOf(
            k("1", 0x1E, "!"), k("2", 0x1F, "\""), k("3", 0x20, "#"), k("4", 0x21, "$"), k("5", 0x22, "%"),
            k("6", 0x23, "&"), k("7", 0x24, "'"), k("8", 0x25, "("), k("9", 0x26, ")"), k("0", 0x27),
            k("-", 0x2D, "="), k("^", 0x2E, "~"), k("¥", 0x89, "|"), k("⌫", HidKeys.BACKSPACE, w = 1.5f),
        ),
        listOf(k("tab", HidKeys.TAB, w = 1.5f)) + letters("qwertyuiop") +
            listOf(k("@", 0x2F, "`"), k("[", 0x30, "{"), k("⏎", HidKeys.ENTER)),
        listOf(k("caps", 0x39, w = 1.5f)) + letters("asdfghjkl") +
            listOf(k(";", 0x33, "+"), k(":", 0x34, "*"), k("]", 0x32, "}"), k("⏎", HidKeys.ENTER)),
        listOf(mod("⇧", HidKeys.SHIFT, 2f)) + letters("zxcvbnm") +
            listOf(k(",", 0x36, "<"), k(".", 0x37, ">"), k("/", 0x38, "?"), k("\\", 0x87, "_"), mod("⇧", HidKeys.SHIFT, 1.5f)),
        bottom,
    )

    fun rows(jisLayout: Boolean): List<List<Def>> = if (jisLayout) jis else us
}
