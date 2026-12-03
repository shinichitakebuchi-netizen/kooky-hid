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
    const val PADAREA = 9  // 分割のときの真ん中：なぞるとトラックパッド、タップでクリック
    const val SHORT = 10   // ショートカット（mod ＋ code を1回送る。例：⌘C）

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
        val flex: Boolean = false,   // 分割のときの真ん中のすき間（段ごとの残りの幅を全部うめる）
        val mod: Int = 0,            // SHORT のときに一緒に押す修飾キー
        val lExt: Boolean = false,   // すぐ上の段の ⏎ を下に伸ばした部分（L字の ⏎）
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
        gapOf(AW * 2),   // クリックは音量ボタンだけ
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
        listOf(Def("記号", 1, 2.25f, kind = LAYER), gapOf(0.75f)) + letters("asdfghjkl") + underEnter,
        // Z は A より 0.5 右から（ふつうのキーボードと同じずれ）。そのぶん 、。 を少し細く
        listOf(mod("⇧", HidKeys.SHIFT, 2.25f), gapOf(1.25f)) + letters("zxcvbnm") +
            listOf(k("、", HidKeys.COMMA, w = 0.75f), k("。", HidKeys.PERIOD, w = 0.75f)) + underEnterRow,
    )

    // ── US配列 ──
    private val usNumbers = numbers(listOf("!", "@", "#", "$", "%", "^", "&", "*", "(", ")"), "_")
    private val usSymItems = listOf(
        listOf(
            sy("!", 0x1E, true), sy("@", 0x1F, true), sy("#", 0x20, true), sy("$", 0x21, true), sy("%", 0x22, true),
            sy("^", 0x23, true), sy("&", 0x24, true), sy("*", 0x25, true), sy("(", 0x26, true), sy(")", 0x27, true),
            sy("-", 0x2D),
        ),
        listOf(
            sy("[", 0x2F), sy("]", 0x30), sy("{", 0x2F, true), sy("}", 0x30, true), sy("\\", 0x31),
            sy("|", 0x31, true), sy("`", 0x35), sy("~", 0x35, true), sy("_", 0x2D, true), sy("+", 0x2E, true),
        ),
        listOf(
            sy(";", 0x33), sy(":", 0x33, true), sy("'", 0x34), sy("\"", 0x34, true),
            sy(",", 0x36), sy(".", 0x37), sy("/", 0x38), sy("?", 0x38, true), sy("=", 0x2E),
        ),
    )
    private val usSym = symRows(usSymItems)

    // ── JIS配列 ──
    private val jisNumbers = numbers(listOf("!", "\"", "#", "$", "%", "&", "'", "(", ")", ""), "=")
    private val jisSymItems = listOf(
        listOf(
            sy("!", 0x1E, true), sy("\"", 0x1F, true), sy("#", 0x20, true), sy("$", 0x21, true), sy("%", 0x22, true),
            sy("&", 0x23, true), sy("'", 0x24, true), sy("(", 0x25, true), sy(")", 0x26, true),
            sy("=", 0x2D, true), sy("~", 0x2E, true),
        ),
        listOf(
            sy("@", 0x2F), sy("`", 0x2F, true), sy("[", 0x30), sy("{", 0x30, true), sy("]", 0x32),
            sy("}", 0x32, true), sy("\\", 0x87), sy("_", 0x87, true), sy("^", 0x2E), sy("¥", 0x89),
        ),
        listOf(
            sy(";", 0x33), sy("+", 0x33, true), sy(":", 0x34), sy("*", 0x34, true),
            sy(",", 0x36), sy(".", 0x37), sy("/", 0x38), sy("?", 0x38, true), sy("|", 0x89, true),
        ),
    )
    private val jisSym = symRows(jisSymItems)

    private fun symRows(items: List<List<Def>>): List<List<Def>> = listOf(
        listOf(esc) + items[0] + backspace,
        listOf(tab, gapOf(0.5f)) + items[1] + bigEnter,
        listOf(Def("ABC", 1, 2.25f, kind = LAYER), gapOf(0.75f)) + items[2] + underEnter,
    )

    // ── 分割（親指打ち）：左右に分けて、真ん中をあける ──
    private fun flexOf(kind: Int, label: String = "") = Def(label, 0, 0f, kind = kind, flex = true)
    private val bsS = backspace.copy(w = 1f)
    private val enterS = bigEnter.copy(w = 1.5f)
    private val underS = gapOf(1.5f)
    private val upS = Def("↑", HidKeys.UP, 1f, fnCode = HidKeys.PAGE_UP, fnLabel = "pg↑")

    // 右下の矢印（1つ 3.5/3）。→ の真上に ↑、その左は横長の ●（クリック）
    private const val AR = 3.5f / 3
    private val bigArrows = lowArrows.map { it.copy(w = AR) }

    // 左のスペースは右と同じ大きさ（2）にして、そのぶん ctrl・opt・⌘・英数 を大きく（左の段の幅 7.75 は同じ）
    private const val LB = (7.75f - 2f) / 4
    private fun splitBottom(): List<Def> = listOf(
        mod("ctrl", HidKeys.CTRL, LB), mod("opt", HidKeys.ALT, LB), mod("⌘", HidKeys.CMD, LB),
        k("英数", HidKeys.EISU, w = LB), k("space", HidKeys.SPACE, w = 2f),
        flexOf(PADAREA),   // 真ん中の空白：なぞるとポインタ
        gapOf(1.25f), k("space", HidKeys.SPACE, w = 2f), k("かな", HidKeys.KANA), Def("fn", 0, 1f, kind = FN),
    ) + bigArrows

    private fun splitZ(): List<Def> = listOf(mod("⇧", HidKeys.SHIFT, 2.25f)) + letters("zxcvb") + flexOf(PADAREA) +
        // クリックは音量ボタンだけにしたので ● はなし。↑ は ↓ の真上
        listOf(gapOf(1.25f)) + letters("nm") + listOf(k("、", HidKeys.COMMA), k("。", HidKeys.PERIOD),
            gapOf(AR), upS.copy(w = AR), gapOf(AR))

    // 右手側（幅 8.5）：数字の段の ⌫ はなくして、⌫ は P の右、⏎ は L の右に横長で
    private val bsQ = backspace.copy(w = 1.5f)
    private val enterA = Def("⏎", HidKeys.ENTER, 3f)

    private fun splitRows(jisLayout: Boolean, symbols: Boolean): List<List<Def>> {
        val top: List<List<Def>> = if (!symbols) {
            val nums = (if (jisLayout) jisNumbers else usNumbers).filter { it.kind != GAP }
            // nums = esc, 1〜0, ー, ⌫
            listOf(
                // 右手側：すき間なしで右端まで。左のふちは段ごとに 0.5 ずつの角度（N 1.25・H 1.75・Y 2.25・6 2.75）
                nums.take(6) + flexOf(PADAREA) + gapOf(2.75f) + nums.subList(6, nums.size - 1),
                listOf(tab) + letters("qwert") + flexOf(PADAREA) + gapOf(2.25f) + letters("yuiop") + bsQ,
                listOf(Def("記号", 1, 1.75f, kind = LAYER)) + letters("asdfg") + flexOf(PADAREA) + gapOf(1.75f) +
                    letters("hjkl") + enterA,
            )
        } else {
            val its = if (jisLayout) jisSymItems else usSymItems
            listOf(
                listOf(esc) + its[0].take(5) + flexOf(PADAREA) + gapOf(2.75f) + its[0].drop(5),
                listOf(tab) + its[1].take(5) + flexOf(PADAREA) + gapOf(2.25f) + its[1].drop(5) + bsQ,
                listOf(Def("ABC", 1, 1.75f, kind = LAYER)) + its[2].take(5) + flexOf(PADAREA) + gapOf(1.75f) +
                    its[2].drop(5) + enterA,
            )
        }
        return top + listOf(splitZ(), splitBottom())
    }

    // ── 一体型（40%・4段）：数字の段をなくして、キーを大きく ──
    // 「記号」を押している間は数字と記号、「fn」を押している間は矢印とショートカット（Planck などの 40% キーボードと同じ考え方）
    const val L_SYM = 1
    const val L_FN = 2
    private val fnKey = Def("fn", L_FN, 1.25f, kind = LAYER)
    private fun cBottom(): List<Def> = listOf(
        fnKey, mod("ctrl", HidKeys.CTRL, 1f), mod("opt", HidKeys.ALT, 1f), mod("⌘", HidKeys.CMD, 1f),
        k("英数", HidKeys.EISU), k("space", HidKeys.SPACE, w = 3.5f),
        Def("記号", L_SYM, 1.25f, kind = LAYER), k("かな", HidKeys.KANA, w = 1.25f),
    )
    private val cBs = Def("⌫", HidKeys.BACKSPACE, 1.25f)
    private val cEnter = Def("⏎", HidKeys.ENTER, 1f)
    private val cShift = mod("⇧", HidKeys.SHIFT, 1.25f)
    private fun sy2(label: String, code: Int, shifted: String, sh: Boolean = false) = Def(label, code, 1f, shifted, kind = SYM, sh = sh)
    private fun sc(label: String, m: Int, code: Int) = Def(label, code, 1f, kind = SHORT, mod = m)
    private fun kk(label: String, code: Int) = Def(label, code, 1f)
    private val blank = gapOf(1f)

    private fun compactBase(jisLayout: Boolean): List<List<Def>> = listOf(
        letters("qwertyuiop") + cBs,
        listOf(gapOf(0.25f)) + letters("asdfghjkl") + k("ー", HidKeys.MINUS, if (jisLayout) "=" else "_") + cEnter,
        listOf(cShift) + letters("zxcvbnm") +
            listOf(k("、", HidKeys.COMMA), k("。", HidKeys.PERIOD), k("/", 0x38, "?")),
    )

    private fun compactSym(jisLayout: Boolean): List<List<Def>> {
        val shNum = if (jisLayout) listOf("!", "\"", "#", "$", "%", "&", "'", "(", ")", "")
        else listOf("!", "@", "#", "$", "%", "^", "&", "*", "(", ")")
        val nums = (0 until 10).map { i ->
            sy2(if (i == 9) "0" else "${i + 1}", if (i == 9) 0x27 else 0x1E + i, shNum[i])
        }
        val row1 = if (jisLayout) listOf(
            sy2("!", 0x1E, "", true), sy2("\"", 0x1F, "", true), sy2("#", 0x20, "", true), sy2("$", 0x21, "", true),
            sy2("%", 0x22, "", true), sy2("&", 0x23, "", true), sy2("'", 0x24, "", true), sy2("(", 0x25, "", true),
            sy2(")", 0x26, "", true), sy2("~", 0x2E, "", true),
        ) else listOf(
            sy2("!", 0x1E, "", true), sy2("@", 0x1F, "", true), sy2("#", 0x20, "", true), sy2("$", 0x21, "", true),
            sy2("%", 0x22, "", true), sy2("^", 0x23, "", true), sy2("&", 0x24, "", true), sy2("*", 0x25, "", true),
            sy2("(", 0x26, "", true), sy2(")", 0x27, "", true),
        )
        val row2 = if (jisLayout) listOf(
            sy2("-", 0x2D, "="), sy2("^", 0x2E, "~"), sy2("@", 0x2F, "`"), sy2("[", 0x30, "{"), sy2("]", 0x32, "}"),
            sy2(";", 0x33, "+"), sy2(":", 0x34, "*"), sy2("\\", 0x87, "_"), sy2("¥", 0x89, "|"), sy2(",", 0x36, "<"),
        ) else listOf(
            sy2("-", 0x2D, "_"), sy2("=", 0x2E, "+"), sy2("[", 0x2F, "{"), sy2("]", 0x30, "}"), sy2("\\", 0x31, "|"),
            sy2(";", 0x33, ":"), sy2("'", 0x34, "\""), sy2("`", 0x35, "~"), sy2(",", 0x36, "<"), sy2(".", 0x37, ">"),
        )
        return listOf(nums + cBs, listOf(gapOf(0.25f)) + row1 + cEnter, listOf(cShift) + row2)
    }

    private fun compactFn(): List<List<Def>> {
        val C = HidKeys.CMD
        return listOf(
            listOf(
                kk("esc", HidKeys.ESC), kk("⇥", HidKeys.TAB), sc("@top", C, HidKeys.UP), sc("@bottom", C, HidKeys.DOWN),
                kk("⇞", HidKeys.PAGE_UP), kk("⇟", HidKeys.PAGE_DOWN),
                sc("@linestart", C, HidKeys.LEFT), kk("↑", HidKeys.UP), sc("@lineend", C, HidKeys.RIGHT), kk("⌦", HidKeys.DELETE), cBs,
            ),
            listOf(
                gapOf(0.25f), sc("@selectall", C, 0x04), sc("@save", C, 0x16), blank, sc("@search", C, 0x09), blank,
                sc("⌥←", HidKeys.ALT, HidKeys.LEFT), kk("←", HidKeys.LEFT), kk("↓", HidKeys.DOWN), kk("→", HidKeys.RIGHT),
                sc("⌥→", HidKeys.ALT, HidKeys.RIGHT), cEnter,
            ),
            listOf(
                cShift, sc("@undo", C, 0x1D), sc("@cut", C, 0x1B), sc("@copy", C, 0x06), sc("@paste", C, 0x19),
                sc("@redo", C or HidKeys.SHIFT, 0x1D), blank, blank, blank, blank, blank,
            ),
        )
    }

    // ── 分割の 40%（4段）：左右に分けた形のまま、数字の段と矢印をなくして記号・fn の面に ──
    // 右手側の幅は 8.75、左のふちの角度（Y 2.25・H 1.75・N 1.25）は今の分割と同じ
    private fun s40Bottom(): List<Def> {
        // 右の 記号(2.5)・かな(1.5)・英数(1.5)・space(2) を鏡に映した区切り
        return listOf(
            mod("ctrl", HidKeys.CTRL, 1.25f), fnKey.copy(w = 1.25f), mod("opt", HidKeys.ALT, 1.5f), mod("⌘", HidKeys.CMD, 1.5f),
            k("space", HidKeys.SPACE, w = 2f), gapOf(1.25f), flexOf(PADAREA),
            gapOf(1.25f), k("space", HidKeys.SPACE, w = 2f), k("英数", HidKeys.EISU, w = 1.5f), k("かな", HidKeys.KANA, w = 1.5f),
            Def("記号", L_SYM, 2.5f, kind = LAYER),
        )
    }

    private fun split40Rows(jisLayout: Boolean, layer: Int): List<List<Def>> {
        val P = flexOf(PADAREA)
        val symL = gapOf(2f)   // 左はしは空白（インカメラにかかるため。記号は右下のキーで）。右の ⏎(2) と対
        val sh = mod("⇧", HidKeys.SHIFT, 2.5f)   // 右の ⏎ の下の部分(2.5) と対
        val enter2 = Def("⏎", HidKeys.ENTER, 2f)
        val top: List<List<Def>> = when (layer) {
            L_SYM -> {
                val c = compactSym(jisLayout)   // [数字10＋⌫], [すき間, 記号10, ⏎], [⇧, 記号10]
                val nums = c[0].take(10); val r1 = c[1].drop(1).take(10); val r2 = c[2].drop(1)
                listOf(
                    listOf(k("tab", HidKeys.TAB, w = 1.5f)) + nums.take(5) + gapOf(2.25f) + P + gapOf(2.25f) + nums.drop(5) + bsQ,
                    listOf(symL) + r1.take(5) + gapOf(1.75f) + P + gapOf(1.75f) + r1.drop(5) + enter2,
                    listOf(sh) + r2.take(5) + gapOf(1.25f) + P + gapOf(1.25f) + r2.drop(5) + Def("", HidKeys.ENTER, 2.5f, lExt = true),
                )
            }
            L_FN -> {
                val C = HidKeys.CMD
                listOf(
                    listOf(k("esc", HidKeys.ESC, w = 1.5f), kk("⇥", HidKeys.TAB), sc("@top", C, HidKeys.UP), sc("@bottom", C, HidKeys.DOWN),
                        kk("⇞", HidKeys.PAGE_UP), kk("⇟", HidKeys.PAGE_DOWN)) + gapOf(2.25f) + P + gapOf(2.25f) +
                        listOf(blank, sc("@linestart", C, HidKeys.LEFT), kk("↑", HidKeys.UP), sc("@lineend", C, HidKeys.RIGHT), kk("⌦", HidKeys.DELETE), bsQ),
                    listOf(symL, sc("@selectall", C, 0x04), sc("@save", C, 0x16), blank, sc("@search", C, 0x09), blank) + gapOf(1.75f) + P + gapOf(1.75f) +
                        listOf(sc("⌥←", HidKeys.ALT, HidKeys.LEFT), kk("←", HidKeys.LEFT), kk("↓", HidKeys.DOWN), kk("→", HidKeys.RIGHT),
                            sc("⌥→", HidKeys.ALT, HidKeys.RIGHT), enter2),
                    listOf(sh, sc("@undo", C, 0x1D), sc("@cut", C, 0x1B), sc("@copy", C, 0x06), sc("@paste", C, 0x19),
                        sc("@redo", C or HidKeys.SHIFT, 0x1D)) + gapOf(1.25f) + P + gapOf(1.25f) + gapOf(5f) +
                        Def("", HidKeys.ENTER, 2.5f, lExt = true),
                )
            }
            else -> listOf(
                listOf(k("tab", HidKeys.TAB, w = 1.5f)) + letters("qwert") + gapOf(2.25f) + P + gapOf(2.25f) + letters("yuiop") + bsQ,
                listOf(symL) + letters("asdfg") + gapOf(1.75f) + P + gapOf(1.75f) + letters("hjkl") +
                    k("ー", HidKeys.MINUS, if (jisLayout) "=" else "_") + Def("⏎", HidKeys.ENTER, 2f),
                listOf(sh) + letters("zxcvb") + gapOf(1.25f) + P + gapOf(1.25f) + letters("nm") +
                    listOf(k("、", HidKeys.COMMA), k("。", HidKeys.PERIOD), k("/", 0x38, "?"),
                        Def("", HidKeys.ENTER, 2.5f, lExt = true)),   // ー は L の隣へ。空いた右下まで ⏎ を伸ばす
            )
        }
        return top + listOf(s40Bottom())
    }

    // ── 数字（テンキー）：左に移動（⇤ ⇥ ↑↓←→）、真ん中に数字、右に計算記号と ⌫・⏎ ──
    // スプレッドシート向け：tab で右のセル、⇤（⇧tab）で左のセル、⏎ で次の行
    fun numRows(jisLayout: Boolean): List<List<Def>> {
        val C = HidKeys.CMD
        fun d(n: Int) = Def("$n", if (n == 0) 0x27 else 0x1E + n - 1, 1f)
        val g = gapOf(0.4f)
        val star = if (jisLayout) sy2("*", 0x34, "", true) else sy2("*", 0x25, "", true)
        val plus = if (jisLayout) sy2("+", 0x33, "", true) else sy2("+", 0x2E, "", true)
        val eq = if (jisLayout) sy2("=", 0x2D, "", true) else sy2("=", 0x2E, "")
        // 左に数字、右に十字キー。「前へ」「次へ」はフォームの入力欄やセルの移動（⇧tab／tab）
        return listOf(
            listOf(d(7), d(8), d(9), sy2("/", 0x38, ""), g,
                sc("前へ", HidKeys.SHIFT, HidKeys.TAB), kk("↑", HidKeys.UP), kk("次へ", HidKeys.TAB), Def("⌫", HidKeys.BACKSPACE, 1f)),
            listOf(d(4), d(5), d(6), star, g,
                kk("←", HidKeys.LEFT), kk("↓", HidKeys.DOWN), kk("→", HidKeys.RIGHT), Def("⏎", HidKeys.ENTER, 1f, tall = true)),
            listOf(d(1), d(2), d(3), sy2("-", 0x2D, ""), g,
                sc("取り消す", C, 0x1D), sc("コピー", C, 0x06), sc("ペースト", C, 0x19), gapOf(1f)),
            listOf(d(0).copy(w = 2f), sy2(".", 0x37, ""), plus, g,
                kk("esc", HidKeys.ESC), sy2(",", 0x36, ""), sy2("%", 0x22, "", true), eq),
        )
    }

    /** split=true なら左右に分けた形（split40 なら4段）、false なら一体型の4段。layer：0 ふつう・1 記号・2 fn */
    fun rows(jisLayout: Boolean, layer: Int = 0, split: Boolean = false, split40: Boolean = false): List<List<Def>> {
        if (split && split40) return split40Rows(jisLayout, layer)
        if (split) return splitRows(jisLayout, layer != 0)
        val top = when (layer) {
            L_SYM -> compactSym(jisLayout)
            L_FN -> compactFn()
            else -> compactBase(jisLayout)
        }
        return top + listOf(cBottom())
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

    private val usChars by lazy { charMap(rows(false, 0, true)) }
    private val jisChars by lazy { charMap(rows(true, 0, true)) }

    /** 画面に出す文字。表示しないキー（矢印など）は null */
    fun charFor(code: Int, shift: Boolean, jisLayout: Boolean): String? {
        val p = (if (jisLayout) jisChars else usChars)[code] ?: return null
        return if (shift) p.second else p.first
    }
}
