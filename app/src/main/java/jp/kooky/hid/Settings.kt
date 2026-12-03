package jp.kooky.hid

import android.content.Context
import android.content.SharedPreferences

/** 設定値（SharedPreferences に保存） */
data class Settings(
    val theme: Int = Theme.LIGHT,            // 墨／白練／移ろい
    val accent: Int = Theme.DEFAULT_ACCENT, // 差し色
    val font: Int = AppFonts.SYSTEM,
    val pointerSpeed: Float = 1.6f,         // ポインタの速さ
    val scrollSpeed: Float = 1.0f,          // スクロールの速さ
    val scrollInvert: Boolean = false,      // スクロールの向きを逆にする
    val jis: Boolean = false,               // iPad側のキーボード配列（false=US / true=JIS）
    val vibrate: Boolean = true,
    // ── キーボードの調整（精度テストで決まる。dp。触れた場所からこの分だけずらして判定する） ──
    val gapW: Float = 1.2f,
    val fusion: Boolean = true,             // 文字の3段をなぞるとトラックパッド
    val padSlop: Float = 16f,               // これ以上動かしたらトラックパッド（dp）
    val padGuard: Float = 0.5f,             // キーを打ってからこの秒数はトラックパッドにしない
    val landscape: Boolean = false,
    val split: Boolean = true,
    val split40: Boolean = false,
    val trackpadHid: Boolean = false,       // トラックパッドとしてつなぐ（試験中）           // 分割のときも 40%（4段・記号/fn の面）にする
    val volEnter: Boolean = true,           // （旧）音量＋ボタンを ⏎ にする
    val volUp: Int = 1,                     // 音量＋ボタンの動き（VolAct）
    val volDn: Int = 2,                     // 音量−ボタンの動き
    val volUpLong: Int = 0,                 // 音量＋の長押し（0＝なし：押した瞬間に上の動き）
    val volDnLong: Int = 0,
    val volMode: Int = 0,                   // 音量ボタン：0＝クリック（＋左・−右）／1＝＋を⏎／2＝使わない              // キーボードを左右に分ける（親指打ち）
    val splitGap: Float = 3f,               // （初めての人は load で +1 されて 4 になる）               // 分割のときの真ん中のすき間（キー何個分か）         // このアプリだけ横向きにする（端末の自動回転とは別）             // 文字の3段をなぞるとトラックパッド                 // 真ん中のすき間（キー何個分か）
    val lDx: Int = 0, val lDy: Int = 0,     // 左手側
    val rDx: Int = 0, val rDy: Int = 0,     // 右手側
) {
    fun save(p: SharedPreferences) {
        p.edit()
            .putInt("theme", theme).putInt("accent", accent).putInt("font", font)
            .putFloat("pointerSpeed", pointerSpeed).putFloat("scrollSpeed", scrollSpeed)
            .putBoolean("scrollInvert", scrollInvert).putBoolean("jis", jis)
            .putBoolean("vibrate", vibrate)
            .putBoolean("gapV2", true).putBoolean("iosV1", true)
            .putFloat("gapW", gapW).putBoolean("fusion", fusion).putFloat("padSlop", padSlop).putFloat("padGuard", padGuard).putBoolean("landscape", landscape).putBoolean("split", split).putBoolean("split40", split40).putBoolean("trackpadHid", trackpadHid).putBoolean("volEnter", volEnter).putInt("volMode", volMode).putInt("volUp", volUp).putInt("volDn", volDn).putInt("volUpLong", volUpLong).putInt("volDnLong", volDnLong).putFloat("splitGap", splitGap)
            .putInt("lDx", lDx).putInt("lDy", lDy).putInt("rDx", rDx).putInt("rDy", rDy)
            .apply()
    }

    companion object {
        fun prefs(ctx: Context): SharedPreferences = ctx.getSharedPreferences("kooky_hid", Context.MODE_PRIVATE)

        fun load(p: SharedPreferences): Settings {
            val d = Settings()
            return Settings(
                // v0.34：Apple風にしたので、前の版の人も一度ライトにする
                theme = if (p.getBoolean("iosV1", false)) p.getInt("theme", d.theme) else Theme.LIGHT,
                accent = p.getInt("accent", d.accent),
                font = p.getInt("font", d.font),
                pointerSpeed = p.getFloat("pointerSpeed", d.pointerSpeed),
                scrollSpeed = p.getFloat("scrollSpeed", d.scrollSpeed),
                scrollInvert = p.getBoolean("scrollInvert", d.scrollInvert),
                jis = p.getBoolean("jis", d.jis),
                vibrate = p.getBoolean("vibrate", d.vibrate),
                gapW = p.getFloat("gapW", d.gapW).coerceAtLeast(0.6f),
                fusion = p.getBoolean("fusion", d.fusion),
                padSlop = p.getFloat("padSlop", d.padSlop),
                padGuard = p.getFloat("padGuard", d.padGuard),
                landscape = p.getBoolean("landscape", d.landscape),
                split = p.getBoolean("split", d.split),
                split40 = p.getBoolean("split40", d.split40),
                trackpadHid = false,   // 試験したが iPad がトラックパッドとして認識しなかったので、いつもオフ
                volEnter = p.getBoolean("volEnter", d.volEnter),
                volMode = p.getInt("volMode", d.volMode),
                // 前の「音量ボタン」の設定（0 クリック／1 ＋を⏎／2 使わない）から引き継ぐ
                volUp = p.getInt("volUp", when (p.getInt("volMode", 0)) { 1 -> 3; 2 -> 0; else -> 1 }),
                volUpLong = p.getInt("volUpLong", 0),
                volDnLong = p.getInt("volDnLong", 0),
                volDn = p.getInt("volDn", when (p.getInt("volMode", 0)) { 1, 2 -> 0; else -> 2 }),
                // v0.28：右手側をキー1個分右へ（真ん中のすき間を1広げる）。前の版で保存した値にも1足す
                splitGap = p.getFloat("splitGap", d.splitGap) + (if (p.getBoolean("gapV2", false)) 0f else 1f),
                lDx = p.getInt("lDx", 0), lDy = p.getInt("lDy", 0),
                rDx = p.getInt("rDx", 0), rDy = p.getInt("rDy", 0),
            )
        }
    }
}
