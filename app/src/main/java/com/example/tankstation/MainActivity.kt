package com.example.tankstation

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.widget.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.example.tankstation.bt.BtService
import com.example.tankstation.model.TableData
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import java.io.File

class MainActivity : AppCompatActivity() {

    private lateinit var bt: BtService
    private val prefs by lazy { getSharedPreferences("tank_prefs", Context.MODE_PRIVATE) }

    private lateinit var btnConnect: Button
    private lateinit var tvConn: TextView
    private lateinit var tvState: TextView
    private lateinit var tvCur: TextView
    private lateinit var tvDose: TextView
    private lateinit var tvTotal: TextView
    private lateinit var tvD1: TextView
    private lateinit var tvD2: TextView
    private lateinit var tvVol: TextView
    private lateinit var tvTblCount: TextView
    private lateinit var etDose: EditText
    private lateinit var etPause: EditText
    private lateinit var btnStart: Button
    private lateinit var btnStop: Button
    private lateinit var btnUp: Button
    private lateinit var btnDown: Button
    private lateinit var btnMode: Button
    private lateinit var btnSetDose: Button
    private lateinit var btnSetPause: Button
    private lateinit var btnSendTable: Button
    private lateinit var btnExportCsv: Button
    private lateinit var btnWipe: Button
    private lateinit var btnLog: Button
    private lateinit var tvTable1: TextView
    private lateinit var tvTable2: TextView

    private val permLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        if (result.values.all { it }) showDevicePicker()
        else Toast.makeText(this, "Нужны разрешения Bluetooth", Toast.LENGTH_LONG).show()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        bt = BtService(this)

        btnConnect    = findViewById(R.id.btnConnect)
        tvConn        = findViewById(R.id.tvConn)
        tvState       = findViewById(R.id.tvState)
        tvCur         = findViewById(R.id.tvCur)
        tvDose        = findViewById(R.id.tvDose)
        tvTotal       = findViewById(R.id.tvTotal)
        tvD1          = findViewById(R.id.tvD1)
        tvD2          = findViewById(R.id.tvD2)
        tvVol         = findViewById(R.id.tvVol)
        tvTblCount    = findViewById(R.id.tvTblCount)
        etDose        = findViewById(R.id.etDose)
        etPause       = findViewById(R.id.etPause)
        btnStart      = findViewById(R.id.btnStart)
        btnStop       = findViewById(R.id.btnStop)
        btnUp         = findViewById(R.id.btnUp)
        btnDown       = findViewById(R.id.btnDown)
        btnMode       = findViewById(R.id.btnMode)
        btnSetDose    = findViewById(R.id.btnSetDose)
        btnSetPause   = findViewById(R.id.btnSetPause)
        btnSendTable  = findViewById(R.id.btnSendTable)
        btnExportCsv  = findViewById(R.id.btnExportCsv)
        btnWipe       = findViewById(R.id.btnWipe)
        btnLog        = findViewById(R.id.btnLog)
        tvTable1      = findViewById(R.id.tvTable1)
        tvTable2      = findViewById(R.id.tvTable2)

        etDose.setText(prefs.getString("dose", "10.0"))
        etPause.setText(prefs.getString("pause", "10.0"))

        btnConnect.setOnClickListener { requestBtAndPick() }
        btnStart.setOnClickListener { bt.send("START") }
        btnStop.setOnClickListener { bt.send("STOP") }
        btnUp.setOnClickListener { bt.send("UP") }
        btnDown.setOnClickListener { bt.send("DOWN") }
        btnMode.setOnClickListener { bt.send("MODE") }

        btnSetDose.setOnClickListener {
            val v = etDose.text.toString().toFloatOrNull() ?: return@setOnClickListener
            prefs.edit().putString("dose", v.toString()).apply()
            bt.send("DOSE:$v")
        }
        btnSetPause.setOnClickListener {
            val v = etPause.text.toString().toFloatOrNull() ?: return@setOnClickListener
            prefs.edit().putString("pause", v.toString()).apply()
            bt.send("PAUSE:$v")
        }

        btnSendTable.setOnClickListener { bt.send("STARTLONG") }
        btnExportCsv.setOnClickListener { exportCsv() }

        btnWipe.setOnClickListener {
            AlertDialog.Builder(this)
                .setTitle("Очистить таблицу?")
                .setMessage("Все точки тарировки и суммарный объём будут удалены.")
                .setPositiveButton("Очистить") { _, _ -> bt.send("WIPE") }
                .setNegativeButton("Отмена", null)
                .show()
        }

        btnLog.setOnClickListener {
            val log = bt.state.value.log.joinToString("\n")
            AlertDialog.Builder(this)
                .setTitle("Лог")
                .setMessage(if (log.isBlank()) "Пусто" else log)
                .setPositiveButton("OK", null)
                .show()
        }

        observeState()
    }

    private fun requestBtAndPick() {
        val perms = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S)
            arrayOf(Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_SCAN)
        else
            arrayOf(Manifest.permission.BLUETOOTH, Manifest.permission.BLUETOOTH_ADMIN,
                    Manifest.permission.ACCESS_FINE_LOCATION)
        permLauncher.launch(perms)
    }

    @SuppressLint("MissingPermission")
    private fun showDevicePicker() {
        val devices = bt.pairedDevices()
        if (devices.isEmpty()) {
            Toast.makeText(this, "Нет сопряжённых устройств. Сопрягите HC-05 в настройках Bluetooth.", Toast.LENGTH_LONG).show()
            return
        }
        val names = devices.map { "${it.name ?: "?"}\n${it.address}" }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("Выберите HC-05")
            .setItems(names) { _, which -> bt.connect(devices[which]) }
            .setNegativeButton("Отмена", null)
            .show()
    }

    private fun observeState() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                bt.state.collectLatest { s ->
                    tvConn.text = when {
                        s.reconnecting -> "Переподключение..."
                        s.btConnected -> "Подключено: ${s.btDeviceName}"
                        else -> "Не подключено"
                    }
                    btnConnect.text = if (s.btConnected) "Отключить" else "Подключить"
                    btnConnect.setOnClickListener {
                        if (s.btConnected) bt.disconnect() else requestBtAndPick()
                    }

                    val t = s.telemetry
                    tvState.text = "Режим: ${t.state}"
                    tvCur.text   = String.format("Тек. доза: %.2f л", t.cur)
                    tvDose.text  = String.format("Посл. доза: %.2f л", t.dose)
                    tvTotal.text = String.format("Сумма: %.2f л", t.total)
                    tvD1.text    = "ДУТ1: ${t.d1 ?: "—"}"
                    tvD2.text    = "ДУТ2: ${t.d2 ?: "—"}"
                    tvVol.text   = "V = ${t.volume?.let { String.format("%.1f л", it) } ?: "—"}"
                    tvTblCount.text = "Точек: ${t.tblCount}"

                    tvTable1.text = buildTableText(s.table1)
                    tvTable2.text = buildTableText(s.table2)

                    s.lastError?.let { err ->
                        Toast.makeText(this@MainActivity, err, Toast.LENGTH_SHORT).show()
                        bt.clearError()
                    }
                }
            }
        }
    }

    private fun buildTableText(t: TableData): String {
        if (t.rows.isEmpty()) return "${t.title}: нет данных"
        val sb = StringBuilder("${t.title}:\n")
        t.rows.take(200).forEachIndexed { i, r ->
            sb.append(String.format("%3d. %5d → %6.1f\n", i + 1, r.raw, r.liters))
        }
        if (t.rows.size > 200) sb.append("... и ещё ${t.rows.size - 200}\n")
        return sb.toString()
    }

    private fun exportCsv() {
        val s = bt.state.value
        val t1 = s.table1.rows
        val t2 = s.table2.rows
        if (t1.isEmpty() && t2.isEmpty()) {
            Toast.makeText(this, "Нет данных для экспорта", Toast.LENGTH_SHORT).show()
            return
        }

        val csv = StringBuilder()
        if (t1.isNotEmpty()) {
            csv.append("DUT1_RAW,DUT1_LITERS\n")
            t1.forEach { csv.append("${it.raw},${it.liters}\n") }
        }
        if (t2.isNotEmpty()) {
            if (t1.isNotEmpty()) csv.append("\n")
            csv.append("DUT2_RAW,DUT2_LITERS\n")
            t2.forEach { csv.append("${it.raw},${it.liters}\n") }
        }

        try {
            val file = File(cacheDir, "tank_table.csv")
            file.writeText(csv.toString(), Charsets.UTF_8)

            val uri: Uri = FileProvider.getUriForFile(
                this, "$packageName.fileprovider", file
            )
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "text/csv"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(intent, "Сохранить CSV"))
        } catch (e: Exception) {
            Toast.makeText(this, "Ошибка экспорта: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        bt.shutdown()
    }
}
