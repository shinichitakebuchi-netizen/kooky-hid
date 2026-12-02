package jp.kooky.hid

/**
 * 「キー」タブのキーボード配置（5段）。
 * ぶっちーが使っている折りたたみキーボードを参考にした並び。
 *  ・数字とファンクションキーは1段にまとめる（fn を押すと 1〜0 が F1〜F10、ー が F11、⌫ が del、
 *    矢印が home / end / pg↑ / pg↓ に変わる）
 *  ・⇧ は左右とも大きく、一番下は ctrl・opt・⌘・英数・space ／ space・かな・fn・矢印
 *  ・⏎ は右端に縦2段、記号（; ' / など）は「記号」キーで切り替える別の面へ
 *  ・段のずれはふつうのキーボードと同じ（1 の段を基準に Q 0.5・A 0.75・Z 1.25）
 * 右の列（⌫・⏎・矢印）は同じ幅（R）にそろえる（A案）。各段の幅の合計は 14.4。
 */
object KeyLayout {
    const val KEY = 0
    const val MOD = 1      // 修飾キー（タップで 1回だけ→固定→解除）
    const val ARROWS = 2   // 矢印の逆T字
    const val GAP = 3      // すき間
    const val CLICK = 4    // 一番下の段の真ん中：クリック（モキボの赤いボタンと同じ考え方）
    const val SYM = 5      // 記号（押した瞬間に1回打つ。sh=true なら ⇧ をつけて送る）
    const val LAYER = 6    // 「記号」の面に切り替える
    const val FN = 7       // fn（iPadには送らない。押している間の意味を変える）
    const val ARROWPAD = 8 // 矢印キー（Z段から一番下まで、2段ぶんの大きさ）

    data class Def(
        val label: String,
        val code: Int,
        val w: Float = 1f,
        val shifted: String = "",
        val kind: Int = KEY,
        val sh: Boolean = false,
        val tall: Boolean = false,   // 下の段までのびる（縦2段ぶんの ⏎）
        val fnCode: Int = 0,         // fn のときに送るキー
        val fnLabel: String = "",
    )

    private fun k(label: String, code: Int, shifted: String = "", w: Float = 1f) = Def(label, code, w, shifted)
    private fun letters(s: String) = s.map { Def(it.toString(), HidKeys.letter(it), 1f, it.uppercaseChar().toString()) }
    private fun mod(label: String, bit: Int, w: Float) = Def(label, bit, w, kind = MOD)
    private fun sy(label: String, code: Int, sh: Boolean = false, w: Float = 1f) = Def(label, code, w, kind = SYM, sh = sh)
    private fun gapOf(w: Float) = Def("", 0, w, kind = GAP)

    private const val F1 = 0x3A   // F1〜F12 は 0x3A〜0x45

    private val esc = k("esc", HidKeys.ESC)
    private const val R = 2.4f   // 右の列の幅
    private const val AW = R / 3 // 矢印1つの幅

    private val backspace = Def("⌫", HidKeys.BACKSPACE, R, fnCode = HidKeys.DELETE, fnLabel = "del")
    private val tab = k("tab", HidKeys.TAB, w = 1.5f)
    private val bigEnter = Def("⏎", HidKeys.ENTER, R, tall = true)
    private val underEnter = gapOf(R)   // ⏎ が下にのびてくる場所

    // ⏎ の下：クリック（左側2つ分）と ↑（→ の真上）
    private val underEnterRow = listOf(
        Def("●", 0, AW * 2, kind = CLICK),
        Def("↑", HidKeys.UP, AW, fnCode = HidKeys.PAGE_UP, fnLabel = "pg↑"),
    )

    // 矢印（fn で home / pg↓ / end）
    private val lowArrows = listOf(
        Def("←", HidKeys.LEFT, AW, fnCode = HidKeys.HOME, fnLabel = "home"),
        Def("↓", HidKeys.DOWN, AW, fnCode = HidKeys.PAGE_DOWN, fnLabel = "pg↓"),
        Def("→", HidKeys.RIGHT, AW, fnCode = HidKeys.END, fnLabel = "end"),
    )

    // 一番下の段：スペースは左右の親指に1つずつ
    private val bottom = listOf(
        mod("ctrl", HidKeys.CTRL, 1f), mod("opt", HidKeys.ALT, 1f), mod("⌘", HidKeys.CMD, 1.1f),
        k("英数", HidKeys.EISU, w = 1.1f), k("space", HidKeys.SPACE, w = 5.7f), k("かな", HidKeys.KANA, w = 1.1f),
        Def("fn", 0, 1f, kind = FN),
    ) + lowArrows

    // 数字の段（fn で F1〜F12）
    private fun numbers(shifted: List<String>, minusShift: String): List<Def> =
        listOf(esc) +
            (0 until 10).map { i ->
                val label = if (i == 9) "0" else "${i + 1}"
                val code = if (i == 9) 0x27 else 0x1E + i
                Def(label, code, 1f, shifted[i], fnCode = F1 + i, fnLabel = "F${i + 1}")
            } +
            Def("ー", HidKeys.MINUS, 1f, minusShift, fnCode = F1 + 10, fnLabel = "F11") +
            backspace

    private fun lettersRows(): List<List<Def>> = listOf(
        listOf(tab, gapOf(0.5f)) + letters("qwertyuiop") + bigEnter,
        listOf(Def("記号", 0, 2.25f, kind = LAYER), gapOf(0.75f)) + letters("asdfghjkl") + underEnter,
        // Z は A より 0.5 右から（ふつうのキーボードと同じずれ）。そのぶん 、。 を少し細く
        listOf(mod("⇧", HidKeys.SHIFT, 2.25f), gapOf(1.25f)) + letters("zxcvbnm") +
            listOf(k("、", HidKeys.COMMA, w = 0.75f), k("。", HidKeys.PERIOD, w = 0.75f)) + underEnterRow,
    )

    // ── US配列 ──
    private val usNumbers = numbers(listOf("!", "@", "#", "$", "%", "^", "&", "*", "(", ")"), "_")
    private val usSym = listOf(
        listOf(esc) + listOf(
            sy("!", 0x1E, true), sy("@", 0x1F, true), sy("#", 0x20, true), sy("$", 0x21, true), sy("%", 0x22, true),
            sy("^", 0x23, true), sy("&", 0x24, true), sy("*", 0x25, true), sy("(", 0x26, true), sy(")", 0x27, true),
            sy("-", 0x2D),
        ) + backspace,
        listOf(tab, gapOf(0.5f)) + listOf(
            sy("[", 0x2F), sy("]", 0x30), sy("{", 0x2F, true), sy("}", 0x30, true), sy("\\", 0x31),
            sy("|", 0x31, true), sy("`", 0x35), sy("~", 0x35, true), sy("_", 0x2D, true), sy("+", 0x2E, true),
        ) + bigEnter,
        listOf(Def("ABC", 0, 2.25f, kind = LAYER), gapOf(0.75f)) + listOf(
            sy(";", 0x33), sy(":", 0x33, true), sy("'", 0x34), sy("\"", 0x34, true),
            sy(",", 0x36), sy(".", 0x37), sy("/", 0x38), sy("?", 0x38, true), sy("=", 0x2E),
        ) + underEnter,
    )

    // ── JIS配列 ──
    private val jisNumbers = numbers(listOf("!", "\"", "#", "$", "%", "&", "'", "(", ")", ""), "=")
    private val jisSym = listOf(
        listOf(esc) + listOf(
            sy("!", 0x1E, true), sy("\"", 0x1F, true), sy("#", 0x20, true), sy("$", 0x21, true), sy("%", 0x22, true),
            sy("&", 0x23, true), sy("'", 0x24, true), sy("(", 0x25, true), sy(")", 0x26, true),
            sy("=", 0x2D, true), sy("~", 0x2E, true),
        ) + backspace,
        listOf(tab, gapOf(0.5f)) + listOf(
            sy("@", 0x2F), sy("`", 0x2F, true), sy("[", 0x30), sy("{", 0x30, true), sy("]", 0x32),
            sy("}", 0x32, true), sy("\\", 0x87), sy("_", 0x87, true), sy("^", 0x2E), sy("¥", 0x89),
        ) + bigEnter,
        listOf(Def("ABC", 0, 2.25f, kind = LAYER), gapOf(0.75f)) + listOf(
            sy(";", 0x33), sy("+", 0x33, true), sy(":", 0x34), sy("*", 0x34, true),
            sy(",", 0x36), sy(".", 0x37), sy("/", 0x38), sy("?", 0x38, true), sy("|", 0x89, true),
        ) + underEnter,
    )

    /** 5段：数字（記号）・Q段・A段・Z段・一番下 */
    fun rows(jisLayout: Boolean, symbols: Boolean = false): List<List<Def>> {
        val letterRows = lettersRows()
        val mid = if (symbols) (if (jisLayout) jisSym else usSym) + listOf(letterRows[2])
        else listOf(if (jisLayout) jisNumbers else usNumbers) + letterRows
        return mid + listOf(bottom)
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
