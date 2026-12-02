# 鍵（仮）— Galaxy を iPad のキーボード＋トラックパッドにする

Android 9 以降の Bluetooth HID Device 機能で、Galaxy を「Bluetoothキーボード＋マウス」として iPad につなぎます。iPad 側にアプリは不要です。

## できること
- 修飾キー（⌘ command / ⌃ control / ⌥ option / ⇧ shift）：1回押す＝次の1回だけ、2回＝固定、3回＝解除
- 矢印・Enter・Tab・Esc・Delete・⌫・F2・Home/End/PageUp/PageDown
- ショートカット（コピー・貼り付け・取り消しなど）
- トラックパッド（1本指で移動・タップでクリック、2本指でスクロール・タップで右クリック）
- QWERTYキーボード（英数・かなキーつき）
- Galaxyのキーボードで打った英数字・記号を、まとめてiPadに送る

## つなぎ方
1. アプリを開き、「付近のデバイス」を許可
2. 「見つけてもらう」を押す
3. iPad の 設定＞Bluetooth で、このGalaxyをタップしてペアリング
4. 2回目からは「接続先」からiPadを選ぶ（前回の接続先には自動でつなぎにいきます）

## ビルド
main に push すると GitHub Actions が APK を作り、Release「latest」に置きます。
