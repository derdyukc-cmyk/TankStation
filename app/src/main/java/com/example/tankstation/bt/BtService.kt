package com.example.tankstation.bt

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.*
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import com.example.tankstation.model.TableData
import com.example.tankstation.model.UiState
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import java.io.OutputStream
import java.util.UUID

@Suppress("DEPRECATION")
class BtService(private val context: Context) {

    companion object {
        val SPP_UUID: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")
        private val CCCD_UUID: UUID = UUID.fromString("00002902-0000-1000-8000-00805F9B34FB")
        private val NUS_SERVICE: UUID = UUID.fromString("6e400001-b5a3-f393-e0a9-e50e24dcca9e")
        private val NUS_TX: UUID = UUID.fromString("6e400002-b5a3-f393-e0a9-e50e24dcca9e")
        private val NUS_RX: UUID = UUID.fromString("6e400003-b5a3-f393-e0a9-e50e24dcca9e")
        private const val MAX_RECONNECT_RETRIES = 2
        private const val RECONNECT_DELAY_MS = 10000L
        private const val SCAN_ACTIVE_MS = 6000L     // слушаем эфир 6 секунд
        private const val SCAN_REST_MS = 12000L      // отдыхаем 12 секунд
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var socket: BluetoothSocket? = null
    private var output: OutputStream? = null
    private var readJob: Job? = null
    private var gatt: BluetoothGatt? = null
    private var leTx: BluetoothGattCharacteristic? = null
    private var lastDevice: BluetoothDevice? = null
    private var reconnectAttempts = 0
    private var manualDisconnect = false
    private var connGen = 0

    // Кэш найденных сканом BLE-модулей (адрес -> устройство)
    private val scanned = LinkedHashMap<String, BluetoothDevice>()

    private val acc = StringBuilder()

    private val _state = MutableStateFlow(UiState())
        val rawStatus = MutableStateFlow("")
        if (line.startsWith("ST,")) rawStatus.value = line

    val state: StateFlow<UiState> = _state

    private var t1 = TableData(title = "DUT1")
    private var t2 = TableData(title = "DUT2")
    private var collecting = 0

    init {
        startScanLoop()
    }

    fun hasPermission(): Boolean {
        val perm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S)
            Manifest.permission.BLUETOOTH_CONNECT
        else
            Manifest.permission.BLUETOOTH
        return ContextCompat.checkSelfPermission(context, perm) ==
                PackageManager.PERMISSION_GRANTED
    }

    private fun hasScanPermission(): Boolean {
        val perm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S)
            Manifest.permission.BLUETOOTH_SCAN
        else
            Manifest.permission.ACCESS_FINE_LOCATION
        return ContextCompat.checkSelfPermission(context, perm) ==
                PackageManager.PERMISSION_GRANTED
    }

    private fun adapter(): BluetoothAdapter? =
        (context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter

    // Похоже ли имя на серийный BLE-модуль (отсеиваем наушники, часы и прочий мусор)
    private fun isModuleLike(name: String): Boolean {
        val n = name.lowercase()
        return n.startsWith("hc") || n.startsWith("bt") || n.startsWith("ml") ||
                n.startsWith("jd") || n.startsWith("at-") || n.startsWith("hm") ||
                n.startsWith("spp") || n.startsWith("ble") || n.contains("05") ||
                n.contains("05")
    }

    // ---------- Фоновый BLE-скан ----------

    private fun startScanLoop() {
        scope.launch {
            while (isActive) {
                if (_state.value.btConnected) { delay(5000); continue }
                if (manualDisconnect) { delay(5000); continue }
                scanOnce()
                delay(SCAN_REST_MS)
            }
        }
    }

    @SuppressLint("MissingPermission")
    private suspend fun scanOnce() {
        val a = adapter() ?: return
        if (!a.isEnabled) return
        if (!hasPermission() || !hasScanPermission()) return
        val scanner = try { a.bluetoothLeScanner } catch (_: Exception) { null } ?: return

        val cb = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                val d = result.device ?: return
                val name = try { d.name } catch (_: SecurityException) { null }
                if (name != null && isModuleLike(name)) {
                    val isNew = synchronized(scanned) { scanned.put(d.address, d) == null }
                    if (isNew) log("Скан: найден $name [${d.address}]")
                }
            }
        }
        try {
            scanner.startScan(cb)
            delay(SCAN_ACTIVE_MS)
        } catch (_: Exception) {
        } finally {
            try { scanner.stopScan(cb) } catch (_: Exception) {}
        }
    }

    // Список для выбора: сопряжённые + найденные сканом, без дублей по адресу
    @SuppressLint("MissingPermission")
    fun pairedDevices(): List<BluetoothDevice> {
        if (!hasPermission()) return emptyList()
        val a = adapter() ?: return emptyList()
        if (!a.isEnabled) return emptyList()
        val out = LinkedHashMap<String, BluetoothDevice>()
        (a.bondedDevices?.toList() ?: emptyList()).forEach { out[it.address] = it }
        synchronized(scanned) {
            scanned.forEach { (addr, d) -> if (!out.containsKey(addr)) out[addr] = d }
        }
        return out.values.toList()
    }

    fun connect(device: BluetoothDevice) {
        connGen++
        val gen = connGen
        manualDisconnect = false
        lastDevice = device
        reconnectAttempts = 0
        acc.setLength(0)
        doConnect(device, gen)
    }

    @SuppressLint("MissingPermission")
    private fun doConnect(device: BluetoothDevice, gen: Int) {
        disconnectInternal()

        if (!hasPermission()) {
            _state.update { it.copy(lastError = "Нет разрешения Bluetooth", reconnecting = false) }
            return
        }
        val a = adapter()
        if (a == null || !a.isEnabled) {
            _state.update { it.copy(lastError = "Bluetooth выключен", reconnecting = false) }
            return
        }

        val devName = try { device.name } catch (_: SecurityException) { "?" }
        val devAddr = try { device.address } catch (_: SecurityException) { "?" }
        val type = try { device.type } catch (_: SecurityException) { -1 }

        if (type == BluetoothDevice.DEVICE_TYPE_CLASSIC) {
            connectClassic(device, gen, devName, devAddr)
        } else {
            connectLe(device, gen, devName, devAddr)
        }
    }

    // ---------- Классическое SPP-подключение ----------

    @SuppressLint("MissingPermission")
    private fun connectClassic(device: BluetoothDevice, gen: Int, devName: String, devAddr: String) {
        scope.launch {
            log("Классика: $devName [$devAddr]")
            for (attempt in 1..4) {
                if (gen != connGen || manualDisconnect) return@launch
                val s: BluetoothSocket = try {
                    device.createRfcommSocketToServiceRecord(SPP_UUID)
                } catch (e: Exception) {
                    _state.update { it.copy(lastError = "Не удалось создать сокет: ${e.message}") }
                    return@launch
                }
                try {
                    s.connect()
                    if (gen != connGen) { try { s.close() } catch (_: Exception) {}; return@launch }
                    socket = s
                    output = s.outputStream
                    reconnectAttempts = 0
                    _state.update { it.copy(btConnected = true, btDeviceName = devName,
                            reconnecting = false, lastError = null) }
                    log("Подключено (классика, попытка $attempt)")
                    startReading(s, gen)
                    return@launch
                } catch (e: Exception) {
                    log("Классика п.$attempt: ${e.javaClass.simpleName}: ${e.message}")
                    try { s.close() } catch (_: Exception) {}
                    delay(2000)
                }
            }
            if (gen != connGen) return@launch
            _state.update { it.copy(btConnected = false, reconnecting = false,
                    lastError = "Не подключилось (см. Лог)") }
            scheduleReconnect(gen)
        }
    }

    // ---------- BLE-подключение ----------

    @SuppressLint("MissingPermission")
    private fun connectLe(device: BluetoothDevice, gen: Int, devName: String, devAddr: String) {
        log("BLE: подключаюсь к $devName [$devAddr]")
        val cb = object : BluetoothGattCallback() {
            override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
                if (gen != connGen) { try { g.close() } catch (_: Exception) {}; return }
                when (newState) {
                    BluetoothProfile.STATE_CONNECTED -> {
                        log("BLE: соединено, ищем сервисы...")
                        g.discoverServices()
                    }
                    BluetoothProfile.STATE_DISCONNECTED -> {
                        log("BLE: разорвано")
                        leTx = null
                        if (gatt === g) gatt = null
                        try { g.close() } catch (_: Exception) {}
                        if (!manualDisconnect && gen == connGen) {
                            _state.update { it.copy(btConnected = false) }
                            scheduleReconnect(gen)
                        }
                    }
                }
            }

            override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
                if (gen != connGen) return
                val services = g.services
                var tx: BluetoothGattCharacteristic? = null
                var rx: BluetoothGattCharacteristic? = null

                // 1. Nordic UART Service
                val nus = services.firstOrNull { it.uuid == NUS_SERVICE }
                if (nus != null) {
                    tx = nus.getCharacteristic(NUS_TX)
                    rx = nus.getCharacteristic(NUS_RX)
                    log("BLE: найден Nordic UART")
                }

                // 2. HM-10/AT-09-подобные (FFE0) — наш случай
                if (tx == null || rx == null) {
                    val s = services.firstOrNull { it.uuid.toString().startsWith("0000ffe0") }
                    if (s != null) {
                        for (c in s.characteristics) {
                            if (rx == null && (c.properties and BluetoothGattCharacteristic.PROPERTY_NOTIFY) != 0) rx = c
                            if (tx == null && (c.properties and (BluetoothGattCharacteristic.PROPERTY_WRITE or
                                        BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE)) != 0) tx = c
                        }
                    }
                }

                // 3. Общий фолбэк: первый сервис с парой «пишем + слушаем»
                if (tx == null || rx == null) {
                    outer@ for (s in services) {
                        var t: BluetoothGattCharacteristic? = null
                        var r: BluetoothGattCharacteristic? = null
                        for (c in s.characteristics) {
                            if ((c.properties and BluetoothGattCharacteristic.PROPERTY_NOTIFY) != 0) r = c
                            if ((c.properties and (BluetoothGattCharacteristic.PROPERTY_WRITE or
                                        BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE)) != 0) t = c
                        }
                        if (t != null && r != null) { tx = t; rx = r; break@outer }
                    }
                }

                if (tx == null || rx == null) {
                    log("BLE: не найдены каналы записи/чтения")
                    try { g.disconnect() } catch (_: Exception) {}
                    return
                }

                if ((tx.properties and BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE) != 0) {
                    tx.writeType = BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
                }

                leTx = tx
                gatt = g
                acc.setLength(0)
                g.setCharacteristicNotification(rx, true)
                val cccd = rx.getDescriptor(CCCD_UUID)
                if (cccd != null) {
                    cccd.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                    g.writeDescriptor(cccd)
                }
                reconnectAttempts = 0
                _state.update { it.copy(btConnected = true, btDeviceName = devName,
                        reconnecting = false, lastError = null) }
                log("BLE: канал готов, ожидаем данные")
            }

            override fun onCharacteristicChanged(g: BluetoothGatt,
                characteristic: BluetoothGattCharacteristic, value: ByteArray) {
                if (gen == connGen) feed(value)
            }

            override fun onCharacteristicChanged(g: BluetoothGatt,
                characteristic: BluetoothGattCharacteristic) {
                if (gen == connGen) feed(characteristic.value ?: return)
            }
        }
        try {
            gatt = device.connectGatt(context, false, cb, BluetoothDevice.TRANSPORT_LE)
        } catch (e: Exception) {
            log("BLE: ошибка connectGatt: ${e.message}")
        }
    }

    // ---------- Приём и разбор данных ----------

    private fun feed(bytes: ByteArray) {
        acc.append(String(bytes))
        var idx = acc.indexOf('\n')
        while (idx >= 0) {
            val line = acc.substring(0, idx).trim()
            acc.delete(0, idx + 1)
            handleLine(line)
            idx = acc.indexOf('\n')
        }
    }

    private fun startReading(socket: BluetoothSocket, gen: Int) {
        readJob = scope.launch {
            val input = socket.inputStream
            val buffer = ByteArray(1024)
            try {
                while (isActive && gen == connGen) {
                    val len = input.read(buffer)
                    if (len < 0) break
                    feed(buffer.copyOf(len))
                }
            } catch (_: Exception) {
            } finally {
                if (!manualDisconnect && gen == connGen) {
                    _state.update { it.copy(btConnected = false) }
                    scheduleReconnect(gen)
                }
            }
        }
    }

    private fun handleLine(line: String) {
        if (line.isEmpty()) return
        if (line.startsWith("ST,")) rawStatus.value = line

        if (Protocol.isTableStart(line)) {
            if (line.contains("DUT1")) { t1 = TableData(title = "DUT1"); collecting = 1 }
            else if (line.contains("DUT2")) { t2 = TableData(title = "DUT2"); collecting = 2 }
            return
        }
        if (Protocol.isTableEnd(line)) {
            _state.update {
                it.copy(
                    table1 = if (t1.rows.isNotEmpty()) t1 else it.table1,
                    table2 = if (t2.rows.isNotEmpty()) t2 else it.table2
                )
            }
            collecting = 0
            log("Таблица обновлена")
            return
        }

        if (collecting != 0 && line[0].isDigit()) {
            val row = Protocol.parseTableRow(line)
            if (row != null) {
                if (collecting == 1) t1 = t1.copy(rows = t1.rows + row)
                else                 t2 = t2.copy(rows = t2.rows + row)
            }
            return
        }

        Protocol.parseStatus(line, _state.value.telemetry)?.let { t ->
            _state.update { it.copy(telemetry = t) }
        }
    }

    fun send(cmd: String) {
        scope.launch {
            val g = gatt
            val tx = leTx
            if (g != null && tx != null) {
                try {
                    tx.value = (cmd + "\n").toByteArray()
                    g.writeCharacteristic(tx)
                    log("> $cmd")
                } catch (e: Exception) {
                    _state.update { it.copy(lastError = "Ошибка отправки: ${e.message}") }
                }
                return@launch
            }
            val out = output
            if (out == null) {
                _state.update { it.copy(lastError = "Нет соединения") }
                return@launch
            }
            try {
                out.write((cmd + "\n").toByteArray())
                out.flush()
                log("> $cmd")
            } catch (e: Exception) {
                _state.update { it.copy(lastError = "Ошибка отправки: ${e.message}") }
            }
        }
    }

    private fun scheduleReconnect(parentGen: Int) {
        if (manualDisconnect) return
        if (reconnectAttempts >= MAX_RECONNECT_RETRIES) return
        reconnectAttempts++
        _state.update { it.copy(reconnecting = true,
                lastError = "Повтор через 10 с ($reconnectAttempts/$MAX_RECONNECT_RETRIES)") }
        scope.launch {
            delay(RECONNECT_DELAY_MS)
            if (parentGen == connGen && !manualDisconnect && lastDevice != null) {
                doConnect(lastDevice!!, parentGen)
            }
        }
    }

    fun disconnect() {
        manualDisconnect = true
        disconnectInternal()
        _state.update { it.copy(btConnected = false, reconnecting = false) }
    }

    private fun disconnectInternal() {
        readJob?.cancel()
        readJob = null
        try { socket?.close() } catch (_: Exception) {}
        socket = null
        output = null
        leTx = null
        try { gatt?.disconnect() } catch (_: Exception) {}
        try { gatt?.close() } catch (_: Exception) {}
        gatt = null
    }

    private fun log(s: String) {
        _state.update { st ->
            st.copy(log = (st.log + s).takeLast(50))
        }
    }

    fun clearError() = _state.update { it.copy(lastError = null) }

    fun shutdown() {
        manualDisconnect = true
        disconnectInternal()
        scope.cancel()
    }
}
