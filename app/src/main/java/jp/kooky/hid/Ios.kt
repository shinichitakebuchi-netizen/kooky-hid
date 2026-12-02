package jp.kooky.hid

import androidx.compose.ui.graphics.Color

/**
 * Apple製品（iPhone）そのものに近い配色。
 *  ・強調色は iOS のシステムブルー、スイッチは緑、設定は iOS の設定アプリと同じグループ表示
 *  ・上の帯はキーボードと同じ灰色のトレイ（iPhone の予測変換バーと同じ考え方）
 */
data class IosPal(
    val grouped: Color,   // 設定などの背景
    val card: Color,      // カード
    val sep: Color,       // 区切り線
    val ink: Color,       // 文字
    val ink3: Color,      // 補足の文字
    val ink4: Color,      // さらに薄い文字
    val fill: Color,      // 薄い塗り（入力欄など）
    val tint: Color,      // 強調色（ネイビー）
    val green: Color,     // スイッチのオン
    val orange: Color,    // アクセント（クリックなど）
    val nav: Color,       // 上の帯
    val onNav: Color,     // 上の帯の文字
    val navFill: Color,   // 上の帯のボタンの塗り
    val kb: Color,        // キーボードの背景
    val keyL: Color,      // 文字キー
    val keyF: Color,      // 機能キー（⇧・⌫・⏎ など）
    val keyText: Color,
    val keyPressed: Color,
)

object Ios {
    // iPhone のライトモード（システムブルー、キーボードは iOS 標準の灰色のトレイ＋白いキー）
    val light = IosPal(
        grouped = Color(0xFFF2F2F7), card = Color.White, sep = Color(0x4A3C3C43),
        ink = Color.Black, ink3 = Color(0xFF6C6C70), ink4 = Color(0xFF8E8E93),
        fill = Color(0x1F787880), tint = Color(0xFF007AFF), green = Color(0xFF34C759), orange = Color(0xFF007AFF),
        nav = Color(0xFFD1D4DA), onNav = Color.Black, navFill = Color.White,
        kb = Color(0xFFD1D4DA), keyL = Color.White, keyF = Color(0xFFACB3BC), keyText = Color.Black,
        keyPressed = Color(0xFFACB3BC),
    )
    // iPhone のダークモード
    val dark = IosPal(
        grouped = Color.Black, card = Color(0xFF1C1C1E), sep = Color(0x99545458),
        ink = Color.White, ink3 = Color(0xFFAEAEB2), ink4 = Color(0xFF8E8E93),
        fill = Color(0x3D787880), tint = Color(0xFF0A84FF), green = Color(0xFF30D158), orange = Color(0xFF0A84FF),
        nav = Color(0xFF2B2B2D), onNav = Color.White, navFill = Color(0xFF6B6B6E),
        kb = Color(0xFF2B2B2D), keyL = Color(0xFF6B6B6E), keyF = Color(0xFF47474A), keyText = Color.White,
        keyPressed = Color(0xFF47474A),
    )

    fun pal(light: Boolean) = if (light) this.light else dark
}
