package jp.kooky.hid

import androidx.compose.ui.graphics.Color

/**
 * Apple製品風の配色（ドコモシミュレーター「Jafar」のiOS風テーマと同じ考え方）。
 *  ・背景は iOS の systemGroupedBackground、カードは白、区切りは細い線
 *  ・ティント（強調色）はブランドのネイビー、スイッチは iOS の緑、目立たせたいものはオレンジ
 *  ・上の帯は半透明風のネイビー、キーボードは iOS のキーボードと同じ配色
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
    val light = IosPal(
        grouped = Color(0xFFF2F2F7), card = Color.White, sep = Color(0x2E3C3C43),
        ink = Color.Black, ink3 = Color(0xFF6C6C70), ink4 = Color(0xFF8E8E93),
        fill = Color(0x1F767680), tint = Color(0xFF2F5A7A), green = Color(0xFF34C759), orange = Color(0xFFFF6F30),
        nav = Color(0xFF1E3D54), onNav = Color.White, navFill = Color(0x24FFFFFF),
        kb = Color(0xFFD1D4DA), keyL = Color.White, keyF = Color(0xFFABB1BA), keyText = Color.Black,
        keyPressed = Color(0xFFABB1BA),
    )
    val dark = IosPal(
        grouped = Color.Black, card = Color(0xFF1C1C1E), sep = Color(0x99545458),
        ink = Color.White, ink3 = Color(0xFFAEAEB2), ink4 = Color(0xFF8E8E93),
        fill = Color(0x3D767680), tint = Color(0xFF6FA3CC), green = Color(0xFF30D158), orange = Color(0xFFFF7A40),
        nav = Color(0xFF1C2A36), onNav = Color.White, navFill = Color(0x24FFFFFF),
        kb = Color(0xFF1F1F21), keyL = Color(0xFF5C5C5F), keyF = Color(0xFF3A3A3C), keyText = Color.White,
        keyPressed = Color(0xFF3A3A3C),
    )

    fun pal(light: Boolean) = if (light) this.light else dark
}
