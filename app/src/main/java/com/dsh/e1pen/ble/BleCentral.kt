package com.dsh.e1pen.ble

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.BluetoothLeScanner
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.util.Log
import com.dsh.e1pen.protocol.E1Uuids
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

data class ScanItem(
    val device: BluetoothDevice,
    val name: String,
    val rssi: Int,
    val hasE1Service: Boolean
) {
    val address: String get() = device.address
}

sealed interface ConnState {
    data object Idle : ConnState
    data object Connecting : ConnState
    data class Ready(val mtu: Int) : ConnState
    data object Disconnected : ConnState
    data class Failed(val message: String) : ConnState
}

/**
 * 只负责 BLE 机械动作：扫描、连接、发现服务、开通知、串行写。
 * 协议语义在 E1Repository。
 */
@SuppressLint("MissingPermission")
class BleCentral(private val context: Context) {

    private val tag = "E1Ble"
    private val manager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
    val adapter: BluetoothAdapter? get() = manager?.adapter
    private val scanner: BluetoothLeScanner? get() = adapter?.bluetoothLeScanner

    private var gatt: BluetoothGatt? = null
    private var writeChar: BluetoothGattCharacteristic? = null
    private var notifyChar: BluetoothGattCharacteristic? = null
    @Volatile private var mtu = 23

    private val writeMutex = Mutex()
    @Volatile private var pendingWrite: CompletableDeferred<Boolean>? = null
    @Volatile private var scanning = false

    private val _scans = MutableStateFlow<List<ScanItem>>(emptyList())
    val scans: StateFlow<List<ScanItem>> = _scans.asStateFlow()

    private val _conn = MutableStateFlow<ConnState>(ConnState.Idle)
    val conn: StateFlow<ConnState> = _conn.asStateFlow()

    private val _frames = MutableSharedFlow<ByteArray>(extraBufferCapacity = 256)
    val frames: SharedFlow<ByteArray> = _frames.asSharedFlow()

    private val _battery = MutableStateFlow<Int?>(null)
    val battery: StateFlow<Int?> = _battery.asStateFlow()

    private val _mtu = MutableStateFlow(23)
    val mtu: StateFlow<Int> = _mtu.asStateFlow()

    private val scanCallback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            val device = result.device ?: return
            val name = runCatching { device.name }.getOrNull()
                ?: result.scanRecord?.deviceName
            val hasService = result.scanRecord?.serviceUuids
                ?.any { it.uuid == E1Uuids.MAIN } == true
            if (!hasService && !E1Names.candidate(name)) return
            val item = ScanItem(device, name ?: "(未命名)", result.rssi, hasService)
            _scans.update { list ->
                val without = list.filterNot { it.address == item.address }
                (without + item).sortedByDescending { if (it.hasE1Service) 1 else 0 }
            }
        }

        override fun onScanFailed(errorCode: Int) {
            Log.w(tag, "scan failed: $errorCode")
            scanning = false
        }
    }

    fun startScan() {
        if (scanning) return
        val s = scanner ?: return
        scanning = true
        _scans.value = emptyList()
        val settings = ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
            .build()
        runCatching { s.startScan(null, settings, scanCallback) }
            .onFailure { Log.w(tag, "startScan", it); scanning = false }
    }

    fun stopScan() {
        if (!scanning) return
        scanning = false
        runCatching { scanner?.stopScan(scanCallback) }
    }

    fun connect(item: ScanItem) {
        stopScan()
        closeGatt()
        _conn.value = ConnState.Connecting
        _battery.value = null
        val g = item.device.connectGatt(context, false, gattCallback, BluetoothDevice.TRANSPORT_LE)
        if (g == null) {
            _conn.value = ConnState.Failed("connectGatt 返回 null")
        } else {
            gatt = g
        }
    }

    fun disconnect() {
        runCatching { gatt?.disconnect() }
        closeGatt()
        _conn.value = ConnState.Disconnected
    }

    private fun closeGatt() {
        runCatching { gatt?.close() }
        gatt = null
        writeChar = null
        notifyChar = null
        mtu = 23
        _mtu.value = 23
    }

    /**
     * 单次写入整帧，不做应用层分包。
     * Android GATT 会按 MTU 在链路层分片（WRITE_TYPE_DEFAULT 支持长写）；
     * 应用层再拆包会破坏设备侧"一次通知=一帧"的假设。
     */
    suspend fun write(data: ByteArray): Boolean = withContext(Dispatchers.IO) {
        val g = gatt ?: return@withContext false
        val ch = writeChar ?: return@withContext false
        writeMutex.withLock { writeChunk(g, ch, data) }
    }

    private suspend fun writeChunk(
        g: BluetoothGatt,
        ch: BluetoothGattCharacteristic,
        chunk: ByteArray
    ): Boolean {
        val deferred = CompletableDeferred<Boolean>()
        pendingWrite = deferred
        ch.writeType = BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
        ch.value = chunk
        if (!g.writeCharacteristic(ch)) {
            pendingWrite = null
            return false
        }
        val ok = withTimeoutOrNull(3_000) { deferred.await() } ?: false
        pendingWrite = null
        if (!ok) Log.w(tag, "write failed: ${chunk.size}B")
        return ok
    }

    private val gattCallback = object : BluetoothGattCallback() {

        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
            Log.i(tag, "conn state=$newState status=$status")
            if (newState == BluetoothProfile.STATE_CONNECTED) {
                if (!g.discoverServices()) {
                    _conn.value = ConnState.Failed("discoverServices 失败")
                }
            } else {
                closeGatt()
                _conn.value = ConnState.Disconnected
            }
        }

        override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
            if (status != BluetoothGatt.GATT_SUCCESS) {
                _conn.value = ConnState.Failed("服务发现失败 status=$status")
                return
            }
            val service = g.getService(E1Uuids.MAIN)
            val w = service?.getCharacteristic(E1Uuids.WRITE)
            val n = service?.getCharacteristic(E1Uuids.NOTIFY)
            if (w == null || n == null) {
                _conn.value = ConnState.Failed("缺少 1910/2BB1 或 2BB0")
                return
            }
            writeChar = w
            notifyChar = n
            w.writeType = BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT

            g.setCharacteristicNotification(n, true)
            val batteryChar = g.getService(E1Uuids.BATTERY_SERVICE)
                ?.getCharacteristic(E1Uuids.BATTERY_LEVEL)
            batteryChar?.let {
                g.setCharacteristicNotification(it, true)
                runCatching { g.readCharacteristic(it) }
            }
            // 原 App 未写 CCCD；部分机型/固件需要，best-effort 写一次。
            n.getDescriptor(E1Uuids.CCCD)?.let { d ->
                d.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                runCatching { g.writeDescriptor(d) }
            }
            g.requestMtu(256)
            _conn.value = ConnState.Ready(_mtu.value)
        }

        override fun onMtuChanged(g: BluetoothGatt, mtu: Int, status: Int) {
            this@BleCentral.mtu = mtu
            _mtu.value = mtu
            Log.i(tag, "mtu=$mtu status=$status")
            val cur = _conn.value
            if (cur is ConnState.Ready) _conn.value = ConnState.Ready(mtu)
        }

        override fun onCharacteristicRead(
            g: BluetoothGatt,
            ch: BluetoothGattCharacteristic,
            status: Int
        ) {
            if (ch.uuid == E1Uuids.BATTERY_LEVEL && status == BluetoothGatt.GATT_SUCCESS) {
                ch.value?.firstOrNull()?.let { _battery.value = it.toInt() and 0xFF }
            }
        }

        @Deprecated("Deprecated in API 33")
        override fun onCharacteristicChanged(g: BluetoothGatt, ch: BluetoothGattCharacteristic) {
            val value = ch.value ?: return
            handleNotification(ch, value)
        }

        override fun onCharacteristicChanged(
            g: BluetoothGatt,
            ch: BluetoothGattCharacteristic,
            value: ByteArray
        ) {
            handleNotification(ch, value)
        }

        override fun onCharacteristicWrite(
            g: BluetoothGatt,
            ch: BluetoothGattCharacteristic,
            status: Int
        ) {
            pendingWrite?.complete(status == BluetoothGatt.GATT_SUCCESS)
        }
    }

    private fun handleNotification(ch: BluetoothGattCharacteristic, value: ByteArray) {
        if (value.isEmpty()) return
        when (ch.uuid) {
            E1Uuids.BATTERY_LEVEL -> _battery.value = value[0].toInt() and 0xFF
            E1Uuids.NOTIFY -> _frames.tryEmit(value.copyOf())
            else -> Unit
        }
    }
}
