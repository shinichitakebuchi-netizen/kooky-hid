package jp.kooky.hid

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothHidDevice
import android.bluetooth.BluetoothHidDeviceAppSdpSettings
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.Context
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import android.bluetooth.BluetoothHidDeviceAppQosSettings
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Galaxy を「Bluetoothキーボード＋マウス」として iPad につなぐ部分。
 * Android 9 以降の BluetoothHidDevice を使う。
 *  報告ID 1 = キーボード（修飾キー1バイト＋予約1バイト＋キー6個）
 *  報告ID 2 = マウス（ボタン・横・縦・ホイール）
 */
@SuppressLint("MissingPermission")
object Hid {
    enum class Status { NO_BLUETOOTH, NO_PERMISSION, BT_OFF, UNSUPPORTED, STARTING, READY, CONNECTING, CONNECTED }

    var status by mutableStateOf(Status.STARTING)
        private set
    var hostName by mutableStateOf<String?>(null)
        private set
    var message by mutableStateOf("")
        private set

    private const val PREFS_HOST = "host"
    private const val ID_KEYBOARD = 1
    private const val ID_MOUSE = 2
    private const val ID_PAD = 3

    /** トラックパッドとしてつなぐ（試験中）。変えたら登録し直す。iPad 側はペアリングのやり直しが必要 */
    @Volatile var trackpadMode = false
        private set

    /** 起動したとき（登録する前）に設定を読む */
    fun initTrackpad(on: Boolean) { trackpadMode = on }

    fun setTrackpad(on: Boolean, ctx: Context) {
        if (on == trackpadMode) return
        trackpadMode = on
        stop()
        start(ctx)
    }

    /** トラックパッドの指1本（x・y は 0〜1） */
    class Contact(val id: Int, val x: Float, val y: Float, val tip: Boolean)

    private const val PAD_X = 1400   // 140.0mm（0.1mm 単位）
    private const val PAD_Y = 600    // 60.0mm

    // Apple のアクセサリ設計ガイドラインのトラックパッドの例（14.3.2）に合わせた形。指は5本まで
    private fun padDescriptor(): IntArray {
        val head = intArrayOf(
            0x05, 0x0D, 0x09, 0x05, 0xA1, 0x01, 0x85, ID_PAD,
            0x15, 0x00, 0x27, 0xFF, 0xFF, 0x00, 0x00, 0x09, 0x56, 0x75, 0x10, 0x95, 0x01, 0x81, 0x02,   // Scan Time
            0x25, 0x01, 0x75, 0x01, 0x09, 0x57, 0xB1, 0x02,                                           // Surface Switch（feature）
            0x26, 0xFF, 0x7F, 0x75, 0x0F, 0x09, 0xA1, 0xB1, 0x02,                                     // Report Rate（feature）
            0x05, 0x09, 0x25, 0x01, 0x19, 0x01, 0x29, 0x02, 0x95, 0x02, 0x75, 0x01, 0x81, 0x02,       // ボタン1・2
            0x95, 0x06, 0x81, 0x01,
        )
        val finger = intArrayOf(
            0x05, 0x0D, 0x09, 0x22, 0xA1, 0x00,
            0x45, 0x00, 0x55, 0x00, 0x65, 0x00,
            0x25, 0x01, 0x75, 0x01, 0x95, 0x02, 0x09, 0x42, 0x09, 0x47, 0x81, 0x02,                   // Tip・Confidence
            0x09, 0x38, 0x25, 0x05, 0x75, 0x06, 0x95, 0x01, 0x81, 0x02,                               // Transducer Index
            0x05, 0x01, 0x35, 0x00,
            0x46, PAD_X and 0xFF, PAD_X shr 8, 0x26, PAD_X and 0xFF, PAD_X shr 8,
            0x75, 0x0C, 0x55, 0x0E, 0x65, 0x11, 0x09, 0x30, 0x81, 0x02,                               // X
            0x46, PAD_Y and 0xFF, PAD_Y shr 8, 0x26, PAD_Y and 0xFF, PAD_Y shr 8,
            0x09, 0x31, 0x81, 0x02,                                                                   // Y
            0xC0,
        )
        return head + finger + finger + finger + finger + finger + intArrayOf(0xC0)
    }

    private fun descriptor(): ByteArray {
        val base = DESCRIPTOR.map { it.toInt() and 0xFF }.toIntArray()
        val all = if (trackpadMode) base + padDescriptor() else base
        return all.map { it.toByte() }.toByteArray()
    }

    /** 指の位置を1回分送る（入っていない番号の指は「触れていない」） */
    fun touchFrame(list: List<Contact>) {
        val r = ByteArray(23)
        val scan = ((android.os.SystemClock.uptimeMillis() * 10) and 0xFFFF).toInt()   // 100µs 単位
        r[0] = (scan and 0xFF).toByte(); r[1] = (scan shr 8).toByte()
        r[2] = 0
        for (c in list) {
            if (c.id !in 0..4) continue
            val x = (c.x.coerceIn(0f, 1f) * PAD_X).toInt()
            val y = (c.y.coerceIn(0f, 1f) * PAD_Y).toInt()
            val v = (if (c.tip) 1 else 0) or (1 shl 1) or (c.id shl 2) or (x shl 8) or (y shl 20)
            val o = 3 + c.id * 4
            r[o] = (v and 0xFF).toByte(); r[o + 1] = ((v shr 8) and 0xFF).toByte()
            r[o + 2] = ((v shr 16) and 0xFF).toByte(); r[o + 3] = ((v ushr 24) and 0xFF).toByte()
        }
        send(ID_PAD, r)
    }

    private var appCtx: Context? = null
    private var adapter: BluetoothAdapter? = null
    private var hid: BluetoothHidDevice? = null
    private var host: BluetoothDevice? = null
    private var registered = false
    private var proxyRequested = false
    private val io = Executors.newSingleThreadScheduledExecutor()
    private val main = Handler(Looper.getMainLooper())

    // ── HIDの説明書（ホストに「キーボードとマウスです」と伝える内容） ──
    private val DESCRIPTOR = intArrayOf(
        // キーボード
        0x05, 0x01, 0x09, 0x06, 0xA1, 0x01, 0x85, ID_KEYBOARD,
        0x05, 0x07, 0x19, 0xE0, 0x29, 0xE7, 0x15, 0x00, 0x25, 0x01, 0x75, 0x01, 0x95, 0x08, 0x81, 0x02,
        0x95, 0x01, 0x75, 0x08, 0x81, 0x01,
        0x95, 0x05, 0x75, 0x01, 0x05, 0x08, 0x19, 0x01, 0x29, 0x05, 0x91, 0x02,
        0x95, 0x01, 0x75, 0x03, 0x91, 0x01,
        0x95, 0x06, 0x75, 0x08, 0x15, 0x00, 0x26, 0xFF, 0x00, 0x05, 0x07, 0x19, 0x00, 0x2A, 0xFF, 0x00, 0x81, 0x00,
        0xC0,
        // マウス
        0x05, 0x01, 0x09, 0x02, 0xA1, 0x01, 0x85, ID_MOUSE,
        0x09, 0x01, 0xA1, 0x00,
        0x05, 0x09, 0x19, 0x01, 0x29, 0x03, 0x15, 0x00, 0x25, 0x01, 0x95, 0x03, 0x75, 0x01, 0x81, 0x02,
        0x95, 0x01, 0x75, 0x05, 0x81, 0x01,
        0x05, 0x01, 0x09, 0x30, 0x09, 0x31, 0x09, 0x38, 0x15, 0x81, 0x25, 0x7F, 0x75, 0x08, 0x95, 0x03, 0x81, 0x06,
        // 横スクロール（AC Pan）
        0x05, 0x0C, 0x0A, 0x38, 0x02, 0x15, 0x81, 0x25, 0x7F, 0x75, 0x08, 0x95, 0x01, 0x81, 0x06,
        0xC0,
        0xC0,
    ).map { it.toByte() }.toByteArray()

    fun hasPermission(ctx: Context): Boolean =
        ctx.checkSelfPermission(android.Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED

    /** 何度呼んでもよい（画面に戻るたびに呼ぶ） */
    fun start(ctx: Context) {
        appCtx = ctx.applicationContext
        val a = ctx.getSystemService(BluetoothManager::class.java)?.adapter
        if (a == null) { status = Status.NO_BLUETOOTH; message = "この端末はBluetoothが使えません"; return }
        adapter = a
        if (!hasPermission(ctx)) { status = Status.NO_PERMISSION; message = "「付近のデバイス」の許可が必要です"; return }
        if (!a.isEnabled) { status = Status.BT_OFF; message = "Bluetoothがオフです"; return }
        val h = hid
        if (h != null) {
            if (!registered) register(h)
            return
        }
        if (proxyRequested) return
        status = Status.STARTING
        message = "準備しています…"
        proxyRequested = a.getProfileProxy(appCtx, listener, BluetoothProfile.HID_DEVICE)
        if (!proxyRequested) { status = Status.UNSUPPORTED; message = "この端末はキーボード化の機能に対応していません" }
        main.postDelayed({
            if (status == Status.STARTING) message = "準備に時間がかかっています。Bluetoothを一度オフ→オンにしてください"
        }, 6000)
    }

    /** Bluetooth のオン・オフが変わったとき */
    fun onBluetoothChanged(ctx: Context) {
        val on = adapter?.isEnabled == true
        if (!on) {
            registered = false; host = null; hostName = null
            status = Status.BT_OFF; message = "Bluetoothがオフです"
        } else start(ctx)
    }

    /** アプリを閉じるとき */
    fun stop() {
        try { hid?.unregisterApp() } catch (_: Exception) {}
        try { hid?.let { adapter?.closeProfileProxy(BluetoothProfile.HID_DEVICE, it) } } catch (_: Exception) {}
        hid = null; host = null; hostName = null; registered = false; proxyRequested = false
    }

    private val listener = object : BluetoothProfile.ServiceListener {
        override fun onServiceConnected(profile: Int, proxy: BluetoothProfile) {
            if (profile != BluetoothProfile.HID_DEVICE) return
            val h = proxy as BluetoothHidDevice
            hid = h
            register(h)
        }

        override fun onServiceDisconnected(profile: Int) {
            if (profile != BluetoothProfile.HID_DEVICE) return
            hid = null; host = null; hostName = null; registered = false; proxyRequested = false
            status = Status.STARTING; message = "Bluetoothの接続が切れました。もう一度開いてください"
        }
    }

    private fun register(h: BluetoothHidDevice) {
        val sdp = BluetoothHidDeviceAppSdpSettings(
            "Kooky Keys", "Keyboard and Trackpad", "Kooky",
            BluetoothHidDevice.SUBCLASS1_COMBO, descriptor(),
        )
        // 遅延を減らすため、送信の間隔を短めにお願いする（QoS）。だめなら指定なしで登録し直す
        val qos = try {
            BluetoothHidDeviceAppQosSettings(
                BluetoothHidDeviceAppQosSettings.SERVICE_BEST_EFFORT, 800, 9, 0, 11250,
                BluetoothHidDeviceAppQosSettings.MAX,
            )
        } catch (_: Exception) { null }
        var ok = try { h.registerApp(sdp, null, qos, io, callback) } catch (e: Exception) { false }
        if (!ok && qos != null) ok = try { h.registerApp(sdp, null, null, io, callback) } catch (e: Exception) { false }
        if (!ok) {
            status = Status.UNSUPPORTED
            message = "キーボードとして登録できませんでした（ほかのキーボード化アプリが動いていたら止めてください）"
        }
    }

    private val callback = object : BluetoothHidDevice.Callback() {
        override fun onAppStatusChanged(pluggedDevice: BluetoothDevice?, registered: Boolean) {
            main.post {
                this@Hid.registered = registered
                if (registered) {
                    if (host == null) { status = Status.READY; message = "iPadとつながるのを待っています" }
                    val target = pluggedDevice ?: lastHost()
                    if (target != null && host == null) connect(target)
                } else {
                    host = null; hostName = null
                    if (status != Status.BT_OFF) { status = Status.STARTING; message = "登録が外れました。画面を開き直してください" }
                }
            }
        }

        override fun onConnectionStateChanged(device: BluetoothDevice, state: Int) {
            main.post {
                when (state) {
                    BluetoothProfile.STATE_CONNECTED -> {
                        host = device
                        hostName = safeName(device)
                        status = Status.CONNECTED
                        message = ""
                        saveHost(device.address)
                    }
                    BluetoothProfile.STATE_CONNECTING -> {
                        if (host == null) { status = Status.CONNECTING; message = "${safeName(device)} に接続しています…" }
                    }
                    BluetoothProfile.STATE_DISCONNECTED -> {
                        if (host == null || host?.address == device.address) {
                            host = null; hostName = null
                            if (registered) { status = Status.READY; message = "切断されました" }
                        }
                    }
                }
            }
        }

        override fun onGetReport(device: BluetoothDevice, type: Byte, id: Byte, bufferSize: Int) {
            if (id.toInt() == ID_PAD) {
                // feature：Surface Switch＝1（いつも指を送る）、Report Rate＝100Hz。input：指なし
                val data = if (type == BluetoothHidDevice.REPORT_TYPE_FEATURE) {
                    val v = 1 or (100 shl 1); byteArrayOf((v and 0xFF).toByte(), (v shr 8).toByte())
                } else ByteArray(23)
                try { hid?.replyReport(device, type, id, data) } catch (_: Exception) {}
                return
            }
            val size = if (id.toInt() == ID_MOUSE) 5 else 8
            try { hid?.replyReport(device, type, id, ByteArray(size)) } catch (_: Exception) {}
        }

        override fun onSetReport(device: BluetoothDevice, type: Byte, id: Byte, data: ByteArray?) {
            try { hid?.reportError(device, BluetoothHidDevice.ERROR_RSP_SUCCESS) } catch (_: Exception) {}
        }

        override fun onVirtualCableUnplug(device: BluetoothDevice) {
            main.post {
                host = null; hostName = null
                if (registered) { status = Status.READY; message = "切断されました" }
            }
        }
    }

    // ── 接続先 ──

    data class Paired(val name: String, val address: String)

    fun pairedDevices(): List<Paired> = try {
        adapter?.bondedDevices.orEmpty().map { Paired(safeName(it), it.address) }.sortedBy { it.name }
    } catch (_: Exception) { emptyList() }

    fun connectTo(address: String) {
        val d = try { adapter?.getRemoteDevice(address) } catch (_: Exception) { null } ?: return
        connect(d)
    }

    private fun connect(d: BluetoothDevice) {
        val h = hid ?: return
        if (!registered) return
        status = Status.CONNECTING
        message = "${safeName(d)} に接続しています…"
        val ok = try { h.connect(d) } catch (_: Exception) { false }
        if (!ok) { status = Status.READY; message = "接続できませんでした。iPadのBluetooth設定からこのGalaxyをタップしてください" }
    }

    fun disconnect() {
        val d = host ?: return
        try { hid?.disconnect(d) } catch (_: Exception) {}
    }

    fun forgetHost() {
        appCtx?.let { Settings.prefs(it).edit().remove(PREFS_HOST).apply() }
    }

    private fun lastHost(): BluetoothDevice? {
        val addr = appCtx?.let { Settings.prefs(it).getString(PREFS_HOST, null) } ?: return null
        return try {
            adapter?.bondedDevices?.firstOrNull { it.address == addr }
        } catch (_: Exception) { null }
    }

    private fun saveHost(addr: String) {
        appCtx?.let { Settings.prefs(it).edit().putString(PREFS_HOST, addr).apply() }
    }

    private fun safeName(d: BluetoothDevice): String = try { d.name ?: d.address } catch (_: Exception) { "不明な端末" }

    // ── 送信 ──

    val connected: Boolean get() = status == Status.CONNECTED && host != null

    private fun send(id: Int, data: ByteArray) {
        val h = hid ?: return
        val d = host ?: return
        io.execute { sendNow(h, d, id, data) }
    }

    /** 1回だけ試す（ポインタの動きなど、1つ抜けても困らないもの） */
    private fun sendFast(id: Int, data: ByteArray) {
        val h = hid ?: return
        val d = host ?: return
        io.execute { try { if (h.sendReport(d, id, data)) lastSent = android.os.SystemClock.uptimeMillis() } catch (_: Exception) {} }
    }

    /** 送れなかったとき（Bluetooth が混んでいるとき）は少し待って送り直す。離す報告が抜けると長押しになるため */
    @Volatile private var lastSent = 0L
    private const val WAKE_MS = 150L

    private fun sendNow(h: BluetoothHidDevice, d: BluetoothDevice, id: Int, data: ByteArray) {
        for (i in 0 until 6) {
            val ok = try { h.sendReport(d, id, data) } catch (_: Exception) { false }
            if (ok) { lastSent = android.os.SystemClock.uptimeMillis(); return }
            try { Thread.sleep(4) } catch (_: InterruptedException) { return }
        }
    }

    /**
     * クリック（押して離す）。押す→15ms→離す の順で送り、念のため 60ms 後にもう一度「離した」状態を送る。
     * （押した報告と離した報告が続けて届かないと、iPad が長押しと受け取ることがあるため）
     */
    fun click(b: Int, mods: Int = 0, keys: List<Int> = emptyList()) {
        val h = hid ?: return
        val d = host ?: return
        synchronized(mLock) {
            if (pdx != 0 || pdy != 0 || pw != 0 || ph != 0) flushLocked(force = true)
            // クリックの前後しばらくはポインタの動きを送らない（押している間に動くとドラッグ・長押し扱いになりやすい）
            quietUntil = android.os.SystemClock.uptimeMillis() + 120
        }
        // 待ち時間は io の中で sleep せずに予約で行う（sleep するとその間ポインタの動きが止まってカクつく）
        val idle = android.os.SystemClock.uptimeMillis() - lastSent > 250
        val t0 = if (idle) WAKE_MS else 0L
        fun mouseNow(btn: Int) = sendNow(h, d, ID_MOUSE, byteArrayOf(btn.toByte(), 0, 0, 0, 0))
        try {
            // しばらく何も送っていないと Bluetooth が省電力になっていて、「押した」と「離した」の間が空いて届く（＝長押し）。
            // 先に何も変わらない報告を送って起こしてからクリックする
            if (idle) io.execute { mouseNow(synchronized(mLock) { mButtons }) }
            if (mods != 0) {   // ⇧＋クリックなど：クリックの間だけ修飾キーを押す
                val kb = ByteArray(8); kb[0] = mods.toByte(); keys.take(6).forEachIndexed { i, k -> kb[2 + i] = k.toByte() }
                io.schedule({ sendNow(h, d, ID_KEYBOARD, kb) }, t0, TimeUnit.MILLISECONDS)
                val back = ByteArray(8); keys.take(6).forEachIndexed { i, k -> back[2 + i] = k.toByte() }
                io.schedule({ sendNow(h, d, ID_KEYBOARD, back) }, t0 + 60, TimeUnit.MILLISECONDS)
            }
            io.schedule({ mouseNow(synchronized(mLock) { mButtons } or b) }, t0, TimeUnit.MILLISECONDS)
            for (wait in longArrayOf(15, 55, 155)) {   // 「離した」は念のため何度か送る
                io.schedule({ mouseNow(synchronized(mLock) { mButtons }) }, t0 + wait, TimeUnit.MILLISECONDS)
            }
        } catch (_: Exception) {}
    }
        }
    }

    fun keyboard(mods: Int, keys: List<Int>) {
        val b = ByteArray(8)
        b[0] = mods.toByte()
        keys.take(6).forEachIndexed { i, k -> b[2 + i] = k.toByte() }
        send(ID_KEYBOARD, b)
    }

    // ── マウスはまとめて送る（遅延・押しっぱなし対策） ──
    // 指の動きのたびに送ると、送信待ちがたまって遅れ、クリックを離す信号も遅れて「長押し」になってしまう。
    // そこで動きは約8msごとにまとめて1回だけ送り、ボタンが変わったときはすぐ送る。
    private val mLock = Any()
    private var mButtons = 0
    private var pdx = 0; private var pdy = 0; private var pw = 0; private var ph = 0
    private var flushScheduled = false
    private const val FLUSH_MS = 8L

    /** マウス：ボタン・横・縦・ホイール（縦スクロール）・パン（横スクロール） */
    fun mouse(buttons: Int, dx: Int, dy: Int, wheel: Int, pan: Int = 0) {
        synchronized(mLock) {
            pdx += dx; pdy += dy; pw += wheel; ph += pan
            if (buttons != mButtons) {
                mButtons = buttons
                flushLocked(force = true)       // ボタンの変化はすぐ送る
                return
            }
            if (!flushScheduled) {
                flushScheduled = true
                try {
                    io.schedule({ synchronized(mLock) { flushScheduled = false; flushLocked(force = false) } }, FLUSH_MS, TimeUnit.MILLISECONDS)
                } catch (_: Exception) { flushScheduled = false }
            }
        }
    }

    @Volatile private var quietUntil = 0L

    /**
     * 横スクロール：iPad はマウスの横スクロール（AC Pan）を受け取らないようなので、
     * Mac と同じく「⇧ を押しながらホイール」で送る
     */
    fun hscrollShift(n: Int, mods: Int, keys: List<Int>) {
        val kb = ByteArray(8); kb[0] = (mods or HidKeys.SHIFT).toByte()
        keys.take(6).forEachIndexed { i, k -> kb[2 + i] = k.toByte() }
        send(ID_KEYBOARD, kb)
        synchronized(mLock) {
            if (pdx != 0 || pdy != 0 || pw != 0 || ph != 0) flushLocked(force = true)
            send(ID_MOUSE, byteArrayOf(mButtons.toByte(), 0, 0, n.coerceIn(-127, 127).toByte(), 0))
        }
        val back = ByteArray(8); back[0] = mods.toByte()
        keys.take(6).forEachIndexed { i, k -> back[2 + i] = k.toByte() }
        send(ID_KEYBOARD, back)
    }

    /** 何も変わらない報告を送る（トラックパッドモードの間、Bluetooth を省電力にさせないため） */
    fun keepAlive() {
        if (!connected) return
        synchronized(mLock) { if (android.os.SystemClock.uptimeMillis() >= quietUntil) flushLocked(force = true) }
    }

    private fun flushLocked(force: Boolean) {
        var x = pdx; var y = pdy; var w = pw; var h = ph
        pdx = 0; pdy = 0; pw = 0; ph = 0
        if (!force && android.os.SystemClock.uptimeMillis() < quietUntil) return   // クリック直後の動きは捨てる
        if (!force && x == 0 && y == 0 && w == 0 && h == 0) return
        val b = mButtons
        do {
            val sx = x.coerceIn(-127, 127); val sy = y.coerceIn(-127, 127)
            val sw = w.coerceIn(-127, 127); val sh = h.coerceIn(-127, 127)
            val rep = byteArrayOf(b.toByte(), sx.toByte(), sy.toByte(), sw.toByte(), sh.toByte())
            if (force) send(ID_MOUSE, rep) else sendFast(ID_MOUSE, rep)   // 動きだけの報告は送り直さない（待つとカクつく）
            x -= sx; y -= sy; w -= sw; h -= sh
        } while (x != 0 || y != 0 || w != 0 || h != 0)
    }

    /**
     * 文字をキーの押し下げとして順番に打つ（英数字・記号・改行・タブのみ）。
     * 打てなかった文字の数を返す。
     */
    fun typeText(text: String, jis: Boolean): Int {
        val h = hid ?: return text.length
        val d = host ?: return text.length
        var skipped = 0
        val seq = ArrayList<ByteArray>()
        for (c in text) {
            val k = HidKeys.forChar(c, jis)
            if (k == null) { skipped++; continue }
            val down = ByteArray(8); down[0] = (if (k.shift) HidKeys.SHIFT else 0).toByte(); down[2] = k.code.toByte()
            seq.add(down); seq.add(ByteArray(8))
        }
        io.execute {
            for (r in seq) {
                sendNow(h, d, ID_KEYBOARD, r)
                try { Thread.sleep(12) } catch (_: InterruptedException) {}
            }
        }
        return skipped
    }
}
