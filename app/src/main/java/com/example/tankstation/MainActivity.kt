package com.example.tankstation

import android.Manifest
import android.bluetooth.BluetoothDevice
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.EditTextpackage com.example.tankstation

import android.Manifest
import android.bluetooth.BluetoothDevice
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.example.tankstation.bt.BtService
import com.example.tankstation.model.TableData
import com.example.tankstation.model.UiState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private lateinit var bt: BtService
    private val uiScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    private lateinit var tvConn: TextView
    private lateinit var tvError: TextView
    private lateinit var tvState: TextView
    private lateinit var tvCur: TextView
    private lateinit var tvDose: TextView
    private lateinit var tvTotal: TextView
    private lateinit var tvVol: TextView
    private lateinit var tvD1: TextView
    private lateinit var tvD2: TextView
    private lateinit var tvTblCount: TextView
    private lateinit var tvTable1: TextView
    private lateinit var tvTable2: TextView
    private lateinit var tvLog: TextView
    private lateinit var btnConnect: Button
    private lateinit var etDose: EditText
    private lateinit var etPause: EditText

    private val permLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        bt = BtService(this)

        tvConn = findViewById(R.id.tvConn)
        tvError = findViewById(R.id.tvError)
        tvState = findViewById(R.id.tvState)
        tvCur = findViewById(R.id.tvCur)
        tvDose = findViewById(R.id.tvDose)
        tvTotal = findViewById(R.id.tvTotal)
        tvVol = findViewById(R.id.tvVol)
        tvD1 = findViewById(R.id.tvD1)
        tvD2 = findViewById(R.id.tvD2)
        tvTblCount = findViewById(R.id.tvTblCount)
        tvTable1 = findViewById(R.id.tvTable1)
        tvTable2 = findViewById(R.id.tvTable2)
        tvLog = findViewById(R.id.tvLog)
        btnConnect = findViewById(R.id.btnConnect)
        etDose = findViewById(R.id.etDose)
        etPause = findViewById(R.id.etPause)

        requestPerms()

        btnConnect.setOnClickListener {
            if (bt.state.value.btConnected) bt.disconnect()
            else if (!requestPerms()) showDeviceDialog()
        }
        findViewById<Button>(R.id.btnStart).setOnClickListener { bt.send("START") }
        findViewById<Button>(R.id.btnStop).setOnClickListener { bt.send("STOP") }
        findViewById<Button>(R.id.btnMode).setOnClickListener { bt.send("MODE") }
        findViewById<Button>(R.id.btnUp).setOnClickListener { bt.send("UP") }
        findViewById<Button>(R.id.btnDown).setOnClickListener { bt.send("DOWN") }
        findViewById<Button>(R.id.btnSendTable).setOnClickListener { bt.send("STARTLONG") }
        findViewById<Button>(R.id.btnWipe).setOnClickListener { bt.send("WIPE") }
        findViewById<Button>(R.id.btnLog).setOnClickListener {
            tvLog.visibility =
                if (tvLog.visibility == View.VISIBLE) View.GONE else View.VISIBLE
        }
        findViewById<Button>(R.id.btnSetDose).setOnClickListener {
            val v = etDose.text.toString().replace(',', '.').toDoubleOrNull()
            if (v != null && v >= 0.5 && v <= 1000.0) {
                bt.send(String.format(Locale.US, "DOSE:%.2f", v))
            } else Toast.makeText(this, "Доза: от 0.5 до 1000 л", Toast.LENGTH_SHORT).show()
        }
        findViewById<Button>(R.id.btnSetPause).setOnClickListener {
            val v = etPause.text.toString().replace(',', '.').toDoubleOrNull()
            if (v != null && v >= 0.0 && v <= 3600.0) {
                bt.send(String.format(Locale.US, "PAUSE:%.1f", v))
            } else Toast.makeText(this, "Пауза: от 0 до 3600 с", Toast.LENGTH_SHORT).show()
        }
        findViewById<Button>(R.id.btnExportCsv).setOnClickListener { exportCsv() }

        uiScope.launch {
            bt.state.collect { st -> renderState(st) }
        }
        uiScope.launch {
            bt.rawStatus.collect { renderStatus(it) }
        }
    }

    override fun onDestroy() {
        bt.shutdown()
        uiScope.cancel()
        super.onDestroy()
    }

    // ---------- Отрисовка ----------

    private fun renderState(st: UiState) {
        tvConn.text = when {
            st.btConnected -> "Подключено: ${st.btDeviceName}"
            st.reconnecting -> "Переподключение..."
            else -> "Не подключено"
        }
        tvConn.setTextColor(
            if (st.btConnected) 0xFF00E676.toInt() else 0xFF9E9E9E.toInt()
        )
        btnConnect.text = if (st.btConnected) "Отключить" else "Подключить"
        tvError.text = st.lastError ?: ""

        renderTable(st.table1, tvTable1)
        renderTable(st.table2, tvTable2)

        tvLog.text = if (st.log.isEmpty()) "" else st.log.joinToString("\n")
    }

    // Разбор строки ST,... — формат из прошивки btSendStatus()
    private fun renderStatus(line: String) {
        if (!line.startsWith("ST,")) return
        val parts = line.split(",")
        val mode = parts.getOrNull(1) ?: "IDLE"
        var cur = "0.00"; var dose = "0.00"; var total = "0.00"
        var d1 = "—"; var d2 = "—"; var v = "—"; var tbl = "0"
        for (i in 2 until parts.size) {
            val p = parts[i]
            val eq = p.indexOf('=')
            if (eq <= 0) continue
            val k = p.substring(0, eq).trim()
            val vv = p.substring(eq + 1).trim()
            when (k) {
                "cur" -> cur = vv
                "dose" -> dose = vv
                "total" -> total = vv
                "D1" -> d1 = if (vv == "65535") "—" else vv
                "D2" -> d2 = if (vv == "65535") "—" else vv
                "V" -> v = vv
                "tbl" -> tbl = vv
            }
        }
        tvState.text = "Режим: ${statusName(mode)}"
        tvState.setTextColor(statusColor(mode))
        tvCur.text = "Тек. доза: $cur л"
        tvDose.text = "Посл. доза: $dose л"
        tvTotal.text = "Сумма: $total л"
        tvVol.text = "V = $v л"
        tvD1.text = "ДУТ1: $d1"
        tvD2.text = "ДУТ2: $d2"
        tvTblCount.text = "Точек: $tbl"
    }

    private fun statusName(m: String) = when (m) {
        "IDLE" -> "ГОТОВ"
        "RUN_FAST" -> "БЫСТРО"
        "RUN_SLOW" -> "МЕДЛЕННО"
        "COAST" -> "ХВОСТ"
        "PAUSE_TIMER" -> "ПАУЗА"
        "PAUSED_DOSE" -> "ПАУЗА ДОЗЫ"
        "PAUSED_TIMER" -> "ПАУЗА ОТСЧ."
        "TOPUP" -> "ДОЛИВ"
        "POUR" -> "ПРОЛИВ"
        "CALIB" -> "КАЛИБРОВКА"
        "CAL_PAUSE" -> "КАЛ. ПАУЗА"
        "CALIB_DUT" -> "КАЛ. ДУТ"
        "PURGE" -> "ПРОДУВКА"
        "PURGE_WAIT" -> "ПРОДУВКА ОЖИД."
        "WAIT_POINT" -> "ОЖИД. ТОЧКИ"
        "ALARM_DOSE" -> "АВАРИЯ!"
        "ALARM_CAL" -> "АВАРИЯ КАЛ."
        else -> m
    }

    private fun statusColor(m: String): Int = when {
        m.startsWith("ALARM") -> 0xFFFF1744.toInt()
        m == "RUN_FAST" -> 0xFF00E676.toInt()
        m == "PAUSE_TIMER" || m == "PAUSED_DOSE" || m == "PAUSED_TIMER" ||
                m == "CALIB" || m == "CAL_PAUSE" || m == "RUN_SLOW" -> 0xFFFFD600.toInt()
        m == "COAST" -> 0xFF00FFFF.toInt()
        else -> 0xFF9E9E9E.toInt()
    }

    private fun renderTable(t: TableData, tv: TextView) {
        if (t.rows.isEmpty()) { tv.text = ""; return }
        val sb = StringBuilder(t.title).append('\n')
        for (r in t.rows) {
            sb.append(String.format(Locale.US, "%8d  %8.2f л%n", r.raw, r.liters))
        }
        tv.text = sb.toString()
    }

    // ---------- Выбор устройства ----------

    private fun showDeviceDialog() {
        val devs = bt.pairedDevices()
        if (devs.isEmpty()) {
            Toast.makeText(this, "Устройств нет — подождите 15–20 с (идёт скан)", Toast.LENGTH_SHORT).show()
            return
        }
        val names = devs.map { d ->
            val n = try { d.name } catch (_: SecurityException) { "?" }
            "$n  [${d.address}]"
        }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("Выберите модуль")
            .setItems(names) { _, which -> bt.connect(devs[which]) }
            .setNegativeButton("Закрыть", null)
            .show()
    }

    private fun requestPerms(): Boolean {
        val perms = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S)
            arrayOf(Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_SCAN)
        else
            arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
        val missing = perms.filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }
        return if (missing.isNotEmpty()) {
            permLauncher.launch(missing.toTypedArray())
            true
        } else false
    }

    // ---------- Экспорт CSV ----------

    private fun exportCsv() {
        val st = bt.state.value
        val tables = listOf(st.table1, st.table2).filter { it.rows.isNotEmpty() }
        if (tables.isEmpty()) {
            Toast.makeText(this, "Таблицы пусты", Toast.LENGTH_SHORT).show()
            return
        }
        val sb = StringBuilder()
        for (t in tables) {
            sb.append(t.title).append('\n')
            sb.append("raw;liters\n")
            for (r in t.rows) {
                sb.append(r.raw.toString()).append(';')
                    .append(String.format(Locale.US, "%.2f", r.liters)).append('\n')
            }
            sb.append('\n')
        }
        try {
            val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val f = File(cacheDir, "tar_$stamp.csv")
            f.writeText(sb.toString())
            val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", f)
            val intent = Intent(Intent.ACTION_SEND)
            intent.type = "text/csv"
            intent.putExtra(Intent.EXTRA_STREAM, uri)
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            startActivity(Intent.createChooser(intent, "Экспорт CSV"))
        } catch (e: Exception) {
            Toast.makeText(this, "Ошибка экспорта: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }
}

import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.lifecycleScope
import com.example.tankstation.bt.BtService
import com.example.tankstation.model.TableData
import com.example.tankstation.model.UiState
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private lateinit var bt: BtService

    private lateinit var tvConn: TextView
    private lateinit var tvError: TextView
    private lateinit var tvState: TextView
    private lateinit var tvCur: TextView
    private lateinit var tvDose: TextView
    private lateinit var tvTotal: TextView
    private lateinit var tvVol: TextView
    private lateinit var tvD1: TextView
    private lateinit var tvD2: TextView
    private lateinit var tvTblCount: TextView
    private lateinit var tvTable1: TextView
    private lateinit var tvTable2: TextView
    private lateinit var tvLog: TextView
    private lateinit var btnConnect: Button
    private lateinit var etDose: EditText
    private lateinit var etPause: EditText

    private val permLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        bt = BtService(this)

        tvConn = findViewById(R.id.tvConn)
        tvError = findViewById(R.id.tvError)
        tvState = findViewById(R.id.tvState)
        tvCur = findViewById(R.id.tvCur)
        tvDose = findViewById(R.id.tvDose)
        tvTotal = findViewById(R.id.tvTotal)
        tvVol = findViewById(R.id.tvVol)
        tvD1 = findViewById(R.id.tvD1)
        tvD2 = findViewById(R.id.tvD2)
        tvTblCount = findViewById(R.id.tvTblCount)
        tvTable1 = findViewById(R.id.tvTable1)
        tvTable2 = findViewById(R.id.tvTable2)
        tvLog = findViewById(R.id.tvLog)
        btnConnect = findViewById(R.id.btnConnect)
        etDose = findViewById(R.id.etDose)
        etPause = findViewById(R.id.etPause)

        requestPerms()

        btnConnect.setOnClickListener {
            if (bt.state.value.btConnected) bt.disconnect()
            else if (!requestPerms()) showDeviceDialog()
        }
        findViewById<Button>(R.id.btnStart).setOnClickListener { bt.send("START") }
        findViewById<Button>(R.id.btnStop).setOnClickListener { bt.send("STOP") }
        findViewById<Button>(R.id.btnMode).setOnClickListener { bt.send("MODE") }
        findViewById<Button>(R.id.btnUp).setOnClickListener { bt.send("UP") }
        findViewById<Button>(R.id.btnDown).setOnClickListener { bt.send("DOWN") }
        findViewById<Button>(R.id.btnSendTable).setOnClickListener { bt.send("STARTLONG") }
        findViewById<Button>(R.id.btnWipe).setOnClickListener { bt.send("WIPE") }
        findViewById<Button>(R.id.btnLog).setOnClickListener {
            tvLog.visibility =
                if (tvLog.visibility == View.VISIBLE) View.GONE else View.VISIBLE
        }
        findViewById<Button>(R.id.btnSetDose).setOnClickListener {
            val v = etDose.text.toString().replace(',', '.').toDoubleOrNull()
            if (v != null && v >= 0.5 && v <= 1000.0) {
                bt.send(String.format(Locale.US, "DOSE:%.2f", v))
            } else Toast.makeText(this, "Доза: от 0.5 до 1000 л", Toast.LENGTH_SHORT).show()
        }
        findViewById<Button>(R.id.btnSetPause).setOnClickListener {
            val v = etPause.text.toString().replace(',', '.').toDoubleOrNull()
            if (v != null && v >= 0.0 && v <= 3600.0) {
                bt.send(String.format(Locale.US, "PAUSE:%.1f", v))
            } else Toast.makeText(this, "Пауза: от 0 до 3600 с", Toast.LENGTH_SHORT).show()
        }
        findViewById<Button>(R.id.btnExportCsv).setOnClickListener { exportCsv() }

        lifecycleScope.launch {
            bt.state.collect { st -> renderState(st) }
        }
        lifecycleScope.launch {
            bt.rawStatus.collect { renderStatus(it) }
        }
    }

    override fun onDestroy() {
        bt.shutdown()
        super.onDestroy()
    }

    // ---------- Отрисовка ----------

    private fun renderState(st: UiState) {
        tvConn.text = when {
            st.btConnected -> "Подключено: ${st.btDeviceName}"
            st.reconnecting -> "Переподключение..."
            else -> "Не подключено"
        }
        tvConn.setTextColor(
            if (st.btConnected) 0xFF00E676.toInt() else 0xFF9E9E9E.toInt()
        )
        btnConnect.text = if (st.btConnected) "Отключить" else "Подключить"
        tvError.text = st.lastError ?: ""

        renderTable(st.table1, tvTable1)
        renderTable(st.table2, tvTable2)

        tvLog.text = if (st.log.isEmpty()) "" else st.log.joinToString("\n")
    }

    // Разбор строки ST,... — формат из прошивки btSendStatus()
    private fun renderStatus(line: String) {
        if (!line.startsWith("ST,")) return
        val parts = line.split(",")
        val mode = parts.getOrNull(1) ?: "IDLE"
        var cur = "0.00"; var dose = "0.00"; var total = "0.00"
        var d1 = "—"; var d2 = "—"; var v = "—"; var tbl = "0"
        for (i in 2 until parts.size) {
            val p = parts[i]
            val eq = p.indexOf('=')
            if (eq <= 0) continue
            val k = p.substring(0, eq).trim()
            val vv = p.substring(eq + 1).trim()
            when (k) {
                "cur" -> cur = vv
                "dose" -> dose = vv
                "total" -> total = vv
                "D1" -> d1 = if (vv == "65535") "—" else vv
                "D2" -> d2 = if (vv == "65535") "—" else vv
                "V" -> v = vv
                "tbl" -> tbl = vv
            }
        }
        tvState.text = "Режим: ${statusName(mode)}"
        tvState.setTextColor(statusColor(mode))
        tvCur.text = "Тек. доза: $cur л"
        tvDose.text = "Посл. доза: $dose л"
        tvTotal.text = "Сумма: $total л"
        tvVol.text = "V = $v л"
        tvD1.text = "ДУТ1: $d1"
        tvD2.text = "ДУТ2: $d2"
        tvTblCount.text = "Точек: $tbl"
    }

    private fun statusName(m: String) = when (m) {
        "IDLE" -> "ГОТОВ"
        "RUN_FAST" -> "БЫСТРО"
        "RUN_SLOW" -> "МЕДЛЕННО"
        "COAST" -> "ХВОСТ"
        "PAUSE_TIMER" -> "ПАУЗА"
        "PAUSED_DOSE" -> "ПАУЗА ДОЗЫ"
        "PAUSED_TIMER" -> "ПАУЗА ОТСЧ."
        "TOPUP" -> "ДОЛИВ"
        "POUR" -> "ПРОЛИВ"
        "CALIB" -> "КАЛИБРОВКА"
        "CAL_PAUSE" -> "КАЛ. ПАУЗА"
        "CALIB_DUT" -> "КАЛ. ДУТ"
        "PURGE" -> "ПРОДУВКА"
        "PURGE_WAIT" -> "ПРОДУВКА ОЖИД."
        "WAIT_POINT" -> "ОЖИД. ТОЧКИ"
        "ALARM_DOSE" -> "АВАРИЯ!"
        "ALARM_CAL" -> "АВАРИЯ КАЛ."
        else -> m
    }

    private fun statusColor(m: String): Int = when {
        m.startsWith("ALARM") -> 0xFFFF1744.toInt()
        m == "RUN_FAST" -> 0xFF00E676.toInt()
        m == "PAUSE_TIMER" || m == "PAUSED_DOSE" || m == "PAUSED_TIMER" ||
                m == "CALIB" || m == "CAL_PAUSE" || m == "RUN_SLOW" -> 0xFFFFD600.toInt()
        m == "COAST" -> 0xFF00FFFF.toInt()
        else -> 0xFF9E9E9E.toInt()
    }

    private fun renderTable(t: TableData, tv: TextView) {
        if (t.rows.isEmpty()) { tv.text = ""; return }
        val sb = StringBuilder(t.title).append('\n')
        for (r in t.rows) {
            sb.append(String.format(Locale.US, "%8s  %8.2f л%n", r.raw.toString(), r.lit))
        }
        tv.text = sb.toString()
    }

    // ---------- Выбор устройства ----------

    private fun showDeviceDialog() {
        val devs = bt.pairedDevices()
        if (devs.isEmpty()) {
            Toast.makeText(this, "Устройств нет — подождите 15–20 с (идёт скан)", Toast.LENGTH_SHORT).show()
            return
        }
        val names = devs.map { d ->
            val n = try { d.name } catch (_: SecurityException) { "?" }
            "$n  [${d.address}]"
        }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("Выберите модуль")
            .setItems(names) { _, which -> bt.connect(devs[which]) }
            .setNegativeButton("Закрыть", null)
            .show()
    }

    private fun requestPerms(): Boolean {
        val perms = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S)
            arrayOf(Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_SCAN)
        else
            arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
        val missing = perms.filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }
        return if (missing.isNotEmpty()) {
            permLauncher.launch(missing.toTypedArray())
            true
        } else false
    }

    // ---------- Экспорт CSV ----------

    private fun exportCsv() {
        val st = bt.state.value
        val tables = listOf(st.table1, st.table2).filter { it.rows.isNotEmpty() }
        if (tables.isEmpty()) {
            Toast.makeText(this, "Таблицы пусты", Toast.LENGTH_SHORT).show()
            return
        }
        val sb = StringBuilder()
        for (t in tables) {
            sb.append(t.title).append('\n')
            sb.append("raw;liters\n")
            for (r in t.rows) {
                sb.append(r.raw.toString()).append(';')
                    .append(String.format(Locale.US, "%.2f", r.lit)).append('\n')
            }
            sb.append('\n')
        }
        try {
            val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val f = File(cacheDir, "tar_$stamp.csv")
            f.writeText(sb.toString())
            val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", f)
            val intent = Intent(Intent.ACTION_SEND)
            intent.type = "text/csv"
            intent.putExtra(Intent.EXTRA_STREAM, uri)
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            startActivity(Intent.createChooser(intent, "Экспорт CSV"))
        } catch (e: Exception) {
            Toast.makeText(this, "Ошибка экспорта: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }
}
