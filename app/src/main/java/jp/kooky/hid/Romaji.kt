package jp.kooky.hid

/**
 * 上の帯に出す文字を、ローマ字からひらがなにする（表示だけ。iPadには影響しない）。
 * iPad側の漢字変換の結果は受け取れないので、ここで出せるのは「ひらがな」まで。
 */
object Romaji {
    private val table: Map<String, String> = buildMap {
        val base = mapOf(
            "a" to "あ", "i" to "い", "u" to "う", "e" to "え", "o" to "お",
            "ka" to "か", "ki" to "き", "ku" to "く", "ke" to "け", "ko" to "こ",
            "sa" to "さ", "si" to "し", "shi" to "し", "su" to "す", "se" to "せ", "so" to "そ",
            "ta" to "た", "ti" to "ち", "chi" to "ち", "tu" to "つ", "tsu" to "つ", "te" to "て", "to" to "と",
            "na" to "な", "ni" to "に", "nu" to "ぬ", "ne" to "ね", "no" to "の",
            "ha" to "は", "hi" to "ひ", "hu" to "ふ", "fu" to "ふ", "he" to "へ", "ho" to "ほ",
            "ma" to "ま", "mi" to "み", "mu" to "む", "me" to "め", "mo" to "も",
            "ya" to "や", "yu" to "ゆ", "yo" to "よ",
            "ra" to "ら", "ri" to "り", "ru" to "る", "re" to "れ", "ro" to "ろ",
            "wa" to "わ", "wo" to "を", "wi" to "うぃ", "we" to "うぇ", "nn" to "ん", "n'" to "ん",
            "ga" to "が", "gi" to "ぎ", "gu" to "ぐ", "ge" to "げ", "go" to "ご",
            "za" to "ざ", "zi" to "じ", "ji" to "じ", "zu" to "ず", "ze" to "ぜ", "zo" to "ぞ",
            "da" to "だ", "di" to "ぢ", "du" to "づ", "de" to "で", "do" to "ど",
            "ba" to "ば", "bi" to "び", "bu" to "ぶ", "be" to "べ", "bo" to "ぼ",
            "pa" to "ぱ", "pi" to "ぴ", "pu" to "ぷ", "pe" to "ぺ", "po" to "ぽ",
            "va" to "ゔぁ", "vi" to "ゔぃ", "vu" to "ゔ", "ve" to "ゔぇ", "vo" to "ゔぉ",
            "fa" to "ふぁ", "fi" to "ふぃ", "fe" to "ふぇ", "fo" to "ふぉ",
            "sha" to "しゃ", "shu" to "しゅ", "she" to "しぇ", "sho" to "しょ",
            "cha" to "ちゃ", "chu" to "ちゅ", "che" to "ちぇ", "cho" to "ちょ",
            "ja" to "じゃ", "ju" to "じゅ", "je" to "じぇ", "jo" to "じょ",
            "tsa" to "つぁ", "thi" to "てぃ", "dhi" to "でぃ", "twu" to "とぅ", "dwu" to "どぅ",
            "xa" to "ぁ", "xi" to "ぃ", "xu" to "ぅ", "xe" to "ぇ", "xo" to "ぉ",
            "la" to "ぁ", "li" to "ぃ", "lu" to "ぅ", "le" to "ぇ", "lo" to "ぉ",
            "xya" to "ゃ", "xyu" to "ゅ", "xyo" to "ょ", "lya" to "ゃ", "lyu" to "ゅ", "lyo" to "ょ",
            "xtu" to "っ", "ltu" to "っ", "xtsu" to "っ", "ltsu" to "っ", "xwa" to "ゎ", "lwa" to "ゎ",
            "-" to "ー", "," to "、", "." to "。", "/" to "・", "[" to "「", "]" to "」",
        )
        putAll(base)
        // きゃ・しゃ などの拗音（子音＋y＋母音）
        val yRow = mapOf(
            "ky" to "き", "gy" to "ぎ", "sy" to "し", "zy" to "じ", "jy" to "じ", "ty" to "ち", "cy" to "ち",
            "dy" to "ぢ", "ny" to "に", "hy" to "ひ", "by" to "び", "py" to "ぴ", "my" to "み", "ry" to "り",
            "fy" to "ふ", "vy" to "ゔ",
        )
        val small = mapOf("a" to "ゃ", "i" to "ぃ", "u" to "ゅ", "e" to "ぇ", "o" to "ょ")
        for ((c, k) in yRow) for ((v, s) in small) put(c + v, k + s)
    }
    private const val MAX = 4
    private const val VOWELS = "aiueo"

    fun toKana(src: String): String {
        val s = src
        val out = StringBuilder()
        var i = 0
        while (i < s.length) {
            val c = s[i]
            // 大文字は iPad でも英字のまま入るので、そのまま
            if (c in 'A'..'Z') { out.append(c); i++; continue }
            // 同じ子音が続く（n 以外）→ っ
            if (i + 1 < s.length && c == s[i + 1] && c in 'b'..'z' && c !in VOWELS && c != 'n') {
                out.append('っ'); i++; continue
            }
            // nn：あとに母音か y が続くなら「ん」＋次の n（konna → こんな）、そうでなければ「ん」
            if (c == 'n' && i + 1 < s.length && s[i + 1] == 'n') {
                val third = s.getOrNull(i + 2)
                if (third != null && (third in VOWELS || third == 'y')) { out.append('ん'); i++; continue }
                out.append('ん'); i += 2; continue
            }
            // n のあとが母音・y・n 以外 → ん
            if (c == 'n' && i + 1 < s.length) {
                val nx = s[i + 1]
                if (nx !in VOWELS && nx != 'y' && nx != 'n' && nx != '\'') { out.append('ん'); i++; continue }
            }
            var matched = false
            for (len in minOf(MAX, s.length - i) downTo 1) {
                val kana = table[s.substring(i, i + len)] ?: continue
                out.append(kana); i += len; matched = true
                break
            }
            if (!matched) { out.append(c); i++ }   // まだ途中のローマ字（例：最後の k）はそのまま
        }
        return out.toString()
    }
}
