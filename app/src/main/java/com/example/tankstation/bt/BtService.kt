package com.example.tankstation.bt

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.*
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import com.example.tankstation.model.TableData
import com.example.tankstation.model.UiState
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStream
import java.util.UUID

class BtService(private val context: Context) {

    companion object {
        val SPP_UUID: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")
        private const val MAX_RECONNECT_RETRIES = 5
        private const val RECONNECT_DELAY_MS = 3000L
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var socket: BluetoothSocket? = null
    private var output: OutputStream? = null
    private var readJob: Job? = null
    private var lastDevice: BluetoothDevice? = null
    private var reconnectAttempts = 0
    private var manualDisconnect = false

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
        manualDisconnect = false
        lastDevice = device
        reconnectAttempts = 0
        doConnect(device)
    }

    // Методика Serial Bluetooth Terminal: insecure SPP первым,
    // затем secure, затем прямые каналы 1..3
    private fun makeSockets(device: BluetoothDevice): List<Pair<String, BluetoothSocket>> {
        val list = mutableListOf<Pair<String, BluetoothSocket>>()
        try { list.add("insecure SPP" to device.createInsecureRfcommSocketToServiceRecord(SPP_UUID)) } catch (_: Exception) {}
        try { list.add("secure SPP" to device.createRfcommSocketToServiceRecord(SPP_UUID)) } catch (_: Exception) {}
        for (ch in 1..3) {
            try {
                val m = device.javaClass.getMethod("createRfcommSocket", Int::class.javaPrimitiveType)
                list.add("канал $ch" to (m.invoke(device, ch) as BluetoothSocket))
            } catch (_: Exception) {}
        }
        return list
    }

    @SuppressLint("MissingPermission")
    private fun doConnect(device: BluetoothDevice) {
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
        try { a.cancelDiscovery() } catch (_: Exception) {}

        scope.launch {
            val devName = try { device.name } catch (_: SecurityException) { "?" }
            val devAddr = try { device.address } catch (_: SecurityException) { "?" }
            val bond = try { device.bondState } catch (_: SecurityException) { -1 }
            val bondStr = when (bond) {
                BluetoothDevice.BOND_BONDED -> "сопряжён"
                BluetoothDevice.BOND_NONE -> "НЕ сопряжён!"
                else -> "..."
            }
            log("Подключаюсь к: $devName [$devAddr] ($bondStr)")

            // Обновляем SDP-запись модуля — лечит устаревший кэш сервисов
            try {
                device.fetchUuidsWithSdp()
                delay(500)
            } catch (_: Exception) {}

            val sockets = makeSockets(device)
            if (sockets.isEmpty()) {
                _state.update { it.copy(lastError = "Не удалось создать сокет BT", reconnecting = false) }
                return@launch
            }
            for ((idx, pair) in sockets.withIndex()) {
                val (label, s) = pair
                try {
                    s.connect()
                    socket = s
                    output = s.outputStream
                    reconnectAttempts = 0
                    _state.update {
                        it.copy(btConnected = true, btDeviceName = devName,
                                reconnecting = false, lastError = null)
                    }
                    log("Подключено: $devName ($label)")
                    startReading(s)
                    return@launch
                } catch (e: Exception) {
                    log("$label: ${e.javaClass.simpleName}: ${e.message}")
                    try { s.close() } catch (_: Exception) {}
                    // Даём модулю «перевести дух» между попытками
                    delay(500)
                }
            }
            _state.update { it.copy(btConnected = false, reconnecting = false) }
            scheduleReconnect()
        }
    }

    private fun scheduleReconnect() {
        if (manualDisconnect) return
        if (reconnectAttempts >= MAX_RECONNECT_RETRIES) {
            _state.update { it.copy(lastError = "Не удалось переподключиться (см. Лог)", reconnecting = false) }
            return
        }
        reconnectAttempts++
        _state.update { it.copy(reconnecting = true,
                lastError = "Переподключение... ($reconnectAttempts/$MAX_RECONNECT_RETRIES)") }
        scope.launch {
            delay(RECONNECT_DELAY_MS)
            if (!manualDisconnect && lastDevice != null) doConnect(lastDevice!!)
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

    private fun startReading(socket: BluetoothSocket) {
        readJob = scope.launch {
            val reader = BufferedReader(InputStreamReader(socket.inputStream))
            try {
                while (isActive) {
                    val line = reader.readLine() ?: break
                    handleLine(line.trim())
                }
            } catch (_: Exception) {
                // разрыв
            } finally {
                if (!manualDisconnect) {
                    _state.update { it.copy(btConnected = false) }
                    scheduleReconnect()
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
