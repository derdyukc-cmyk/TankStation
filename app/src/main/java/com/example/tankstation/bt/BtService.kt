package com.example.tankstation.bt

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.*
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

class BtService(private val context: Context) {

    companion object {
        val SPP_UUID: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")
        private const val MAX_RECONNECT_RETRIES = 2
        private const val RECONNECT_DELAY_MS = 10000L
        private const val CONNECT_ROUNDS = 4
        private const val CONNECT_RETRY_DELAY_MS = 2000L
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var socket: BluetoothSocket? = null
    private var output: OutputStream? = null
    private var readJob: Job? = null
    private var lastDevice: BluetoothDevice? = null
    private var reconnectAttempts = 0
    private var manualDisconnect = false
    private var connGen = 0

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state

    private var t1 = TableData(title = "DUT1")
    private var t2 = TableData(title = "DUT2")
    private var collecting = 0

    fun hasPermission(): Boolean {
        val perm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S)
            Manifest.permission.BLUETOOTH_CONNECT
        else
            Manifest.permission.BLUETOOTH
        return ContextCompat.checkSelfPermission(context, perm) ==
                PackageManager.PERMISSION_GRANTED
    }

    private fun adapter(): BluetoothAdapter? =
        (context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter

    @SuppressLint("MissingPermission")
    fun pairedDevices(): List<BluetoothDevice> {
        if (!hasPermission()) return emptyList()
        val a = adapter() ?: return emptyList()
        if (!a.isEnabled) return emptyList()
        return a.bondedDevices?.toList() ?: emptyList()
    }

    fun connect(device: BluetoothDevice) {
        connGen++
        val gen = connGen
        manualDisconnect = false
        lastDevice = device
        reconnectAttempts = 0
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

        scope.launch {
            if (gen != connGen) return@launch
            val devName = try { device.name } catch (_: SecurityException) { "?" }
            val devAddr = try { device.address } catch (_: SecurityException) { "?" }
            val bond = try { device.bondState } catch (_: SecurityException) { -1 }
            val type = try { device.type } catch (_: SecurityException) { -1 }
            val typeStr = when (type) {
                BluetoothDevice.DEVICE_TYPE_CLASSIC -> "CLASSIC"
                BluetoothDevice.DEVICE_TYPE_LE -> "LE"
                BluetoothDevice.DEVICE_TYPE_DUAL -> "DUAL"
                else -> "?"
            }
            log("Подключаюсь к: $devName [$devAddr] тип=$typeStr сопряжён=${bond == BluetoothDevice.BOND_BONDED}")

            // Разрешения: показываем фактическое состояние
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val conn = ContextCompat.checkSelfPermission(context,
                        Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
                val scan = ContextCompat.checkSelfPermission(context,
                        Manifest.permission.BLUETOOTH_SCAN) == PackageManager.PERMISSION_GRANTED
                log("Разрешения: CONNECT=$conn SCAN=$scan")
            }

            // Спрашиваем у модуля список его сервисов (SDP)
            val uuidLatch = CompletableDeferred<Unit>()
            var sdpResult = "нет ответа"
            val receiver = object : BroadcastReceiver() {
                override fun onReceive(c: Context?, i: Intent?) {
                    val uuids = i?.getParcelableArrayExtra(BluetoothDevice.EXTRA_UUID)
                    sdpResult = if (uuids.isNullOrEmpty()) "пусто"
                    else uuids.joinToString { it.toString().substring(0, 8) }
                    if (!uuidLatch.isCompleted) uuidLatch.complete(Unit)
                }
            }
            try {
                context.registerReceiver(receiver, IntentFilter(BluetoothDevice.ACTION_UUID))
                device.fetchUuidsWithSdp()
                withTimeoutOrNull(4000) { uuidLatch.await() }
            } catch (e: Exception) {
                sdpResult = "ошибка: ${e.javaClass.simpleName}"
            } finally {
                try { context.unregisterReceiver(receiver) } catch (_: Exception) {}
            }
            log("Сервисы модуля (SDP): $sdpResult")

            if (gen != connGen) return@launch

            // Раунды: в каждом раунде secure -> insecure -> канал 1
            var lastError = ""
            outer@ for (round in 1..CONNECT_ROUNDS) {
                for (method in 1..3) {
                    if (gen != connGen || manualDisconnect) return@launch
                    val s: BluetoothSocket? = try {
                        when (method) {
                            1 -> device.createRfcommSocketToServiceRecord(SPP_UUID)
                            2 -> device.createInsecureRfcommSocketToServiceRecord(SPP_UUID)
                            else -> {
                                val m = device.javaClass.getMethod(
                                    "createRfcommSocket", Int::class.javaPrimitiveType)
                                m.invoke(device, 1) as BluetoothSocket
                            }
                        }
                    } catch (_: Exception) { null }
                    if (s == null) continue
                    try {
                        s.connect()
                        if (gen != connGen) {
                            try { s.close() } catch (_: Exception) {}
                            return@launch
                        }
                        socket = s
                        output = s.outputStream
                        reconnectAttempts = 0
                        _state.update {
                            it.copy(btConnected = true, btDeviceName = devName,
                                    reconnecting = false, lastError = null)
                        }
                        log("Подключено (раунд $round, способ $method)")
                        startReading(s, gen)
                        return@launch
                    } catch (e: Exception) {
                        lastError = "${e.javaClass.simpleName}: ${e.message}"
                        log("Раунд $round сп. $method: $lastError")
                        try { s.close() } catch (_: Exception) {}
                        delay(CONNECT_RETRY_DELAY_MS)
                    }
                }
            }
            if (gen != connGen) return@launch
            log("Не подключилось. SDP был: $sdpResult")
            _state.update {
                it.copy(btConnected = false, reconnecting = false,
                        lastError = "Не подключилось (см. Лог)")
            }
            scheduleReconnect(gen)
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
    }

    private fun startReading(socket: BluetoothSocket, gen: Int) {
        readJob = scope.launch {
            val input = socket.inputStream
            val buffer = ByteArray(1024)
            var acc = ""
            try {
                while (isActive && gen == connGen) {
                    val len = input.read(buffer)
                    if (len < 0) break
                    acc += String(buffer, 0, len)
                    var idx: Int
                    while (acc.indexOf('\n').also { idx = it } >= 0) {
                        val line = acc.substring(0, idx).trim()
                        acc = acc.substring(idx + 1)
                        handleLine(line)
                    }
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
        val out = output ?: run {
            _state.update { it.copy(lastError = "Нет соединения") }
            return
        }
        scope.launch {
            try {
                out.write((cmd + "\n").toByteArray())
                out.flush()
                log("> $cmd")
            } catch (e: Exception) {
                _state.update { it.copy(lastError = "Ошибка отправки: ${e.message}") }
            }
        }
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
