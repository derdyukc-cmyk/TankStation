package com.example.tankstation

import android.Manifest
import android.bluetooth.BluetoothDevice
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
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
import kotlinx.coroutines.delay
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

    // Зеркало меню/калибровки
    private lateinit var llMirror: LinearLayout
    private lateinit var tvMrTitle: TextView
    private val tvMr = ArrayList<TextView>(5)

    // Состояние зеркального меню для тапов
    private var menuPosCur = -1
    private var lastScr = ""

    private val C_FG = 0xFFFFFFFF.toInt()
    private val C_WARN_Y = 0xFFFFD600.toInt()
    private val C_ALARM_R = 0xFFFF1744.toInt()
    private val C_OK_G = 0xFF00E676.toInt()
    private val C_DIM_G = 0xFF9E9E9E.toInt()
    private val C_ACC = 0xFF00FFFF.toInt()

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

        llMirror = findViewById(R.id.llMirror)
        tvMrTitle = findViewById(R.id.tvMrTitle)
        tvMr.add(findViewById(R.id.tvMr0))
        tvMr.add(findViewById(R.id.tvMr1))
        tvMr.add(findViewById(R.id.tvMr2))
        tvMr.add(findViewById(R.id.tvMr3))
        tvMr.add(findViewById(R.id.tvMr4))

        // Тап по строке зеркального меню = выбор пункта
        for (i in 0 until 5) {
            tvMr[i].setOnClickListener { onMenuRowTap(i) }
        }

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
        uiScope.launch {
            bt.rawScreen.collect { renderScreen(it) }
        }
    }

    override fun onDestroy() {
        bt.shutdown()
        uiScope.cancel()
        super.onDestroy()
    }

    // ---------- Тап по пункту зеркального меню ----------

    private fun onMenuRowTap(i: Int) {
        if (lastScr != "MENU") return
        if (!bt.state.value.btConnected) return
        val p = menuPosCur
        if (p < 0) return
        if (i == p) { bt.send("START"); return }   // тап по выделенному = подтвердить
        uiScope.launch {
            if (i > p) {
                // Едем вниз: MODE нужное число раз
                repeat(i - p) {
                    bt.send("MODE")
                    delay(120)
                }
            } else {
                // Едем вверх: MODE через конец закрывает меню, поэтому
                // закрываем, открываем заново (позиция 0) и едем до пункта
                bt.send("MODE")   // закрыть меню
                delay(200)
                bt.send("MODE")   // открыть меню, позиция 0
                delay(200)
                repeat(i) {
                    bt.send("MODE")
                    delay(120)
                }
            }
        }
    }

    // ---------- Зеркало экрана станции ----------

    private fun showMirror(title: String, color: Int) {
        llMirror.visibility = View.VISIBLE
        tvMrTitle.text = title
        tvMrTitle.setTextColor(color)
    }

    private fun setMr(i: Int, text: String, color: Int) {
        tvMr[i].text = text
        tvMr[i].setTextColor(color)
    }

    private fun tempStr(t: Int): String = (if (t >= 0) "+" else "") + t.toString()

    private fun renderScreen(line: String) {
        if (!line.startsWith("SC,")) return
        val p = line.split(",")
        lastScr = p.getOrNull(1) ?: "MAIN"
        when (lastScr) {
            "MAIN" -> { llMirror.visibility = View.GONE }

            "MENU" -> {
                val pos = (p.getOrNull(2) ?: "0").toIntOrNull() ?: 0
                menuPosCur = pos
                val dose = p.getOrNull(3) ?: "10.0"
                val pause = p.getOrNull(4) ?: "10.0"
                val purge = (p.getOrNull(5) ?: "0").toIntOrNull() ?: 0
                val dutm = (p.getOrNull(6) ?: "0").toIntOrNull() ?: 0
                showMirror("МЕНЮ", C_ACC)
                val purgeName = if (purge == 2) "РАБ" else if (purge == 1) "ЖДЁТ" else "ВЫКЛ"
                val dutName = when (dutm) { 0 -> "ID1"; 1 -> "ID2"; else -> "ID1+ID2" }
                val items = arrayOf(
                    "Доза:    $dose л",
                    "Пауза:   $pause с",
                    "Откачка: $purgeName",
                    "ДУТ:     $dutName",
                    "Калибровка ДУТ >"
                )
                for (i in items.indices) {
                    val sel = (i == pos)
                    setMr(i, (if (sel) "> " else "  ") + items[i],
                          if (sel) C_WARN_Y else C_FG)
                }
            }

            "CAL" -> {
                val field = (p.getOrNull(2) ?: "0").toIntOrNull() ?: 0
                val pouring = (p.getOrNull(3) ?: "0") == "1"
                val calPause = (p.getOrNull(4) ?: "0") == "1"
                val refVol = p.getOrNull(5) ?: "1.0"
                val pp = p.getOrNull(6) ?: "450.0"
                val pauseSec = p.getOrNull(7) ?: "30"
                val imp = p.getOrNull(8) ?: "0"
                val leftS = p.getOrNull(9) ?: "0"
                val title = "КАЛИБРОВКА " + when {
                    calPause -> "ПАУЗА"
                    pouring -> "ПРОЛИВ"
                    else -> "СТОП"
                }
                showMirror(title, C_ACC)
                setMr(0, (if (field == 0) "> " else "  ") + "Объём: $refVol л",
                      if (field == 0) C_WARN_Y else C_FG)
                setMr(1, (if (field == 1) "> " else "  ") + "Имп/л: $pp",
                      if (field == 1) C_WARN_Y else C_FG)
                setMr(2, (if (field == 2) "> " else "  ") + "Пауза: $pauseSec с",
                      if (field == 2) C_WARN_Y else C_FG)
                if (calPause) setMr(3, "Авария через: $leftS с", C_WARN_Y)
                else setMr(3, "Имп: $imp", C_DIM_G)
                setMr(4, if (calPause) "СТАРТ-продолжить СТОП-конец"
                         else "СТАРТ-пролив  МОДА-далее", C_DIM_G)
            }

            "DUT" -> {
                val st = (p.getOrNull(2) ?: "0").toIntOrNull() ?: 0
                val pos = (p.getOrNull(3) ?: "0").toIntOrNull() ?: 0
                val editId = (p.getOrNull(4) ?: "1").toIntOrNull() ?: 1
                val addr = (p.getOrNull(5) ?: "1").toIntOrNull() ?: 1
                val scode = (p.getOrNull(6) ?: "3").toIntOrNull() ?: 3
                val avgPreset = (p.getOrNull(7) ?: "0").toIntOrNull() ?: 0
                val avgType = (p.getOrNull(8) ?: "1").toIntOrNull() ?: 1
                val avgTime = (p.getOrNull(9) ?: "3").toIntOrNull() ?: 3
                val avgValid = (p.getOrNull(10) ?: "0") == "1"
                val result = (p.getOrNull(11) ?: "0").toIntOrNull() ?: 0
                val freq = (p.getOrNull(12) ?: "0").toLongOrNull() ?: 0L
                val temp = (p.getOrNull(13) ?: "0").toIntOrNull() ?: 0
                val fresh = (p.getOrNull(14) ?: "0") == "1"

                val presetNames = arrayOf("SMA 3с", "SMA 5с", "SMA 10с", "EMA 5с", "EMA 10с", "EMA 20с")
                val preset = if (avgPreset in presetNames.indices) presetNames[avgPreset] else "SMA 3с"
                val avgTxt = if (avgValid)
                    " [ДУТ:" + (if (avgType == 1) "SMA" else "EMA") + " " + avgTime + "с]"
                else " [ДУТ:?]"

                when (st) {
                    0 -> {
                        showMirror("КАЛИБРОВКА ДУТ", C_ALARM_R)
                        val status = when (scode) {
                            1 -> "ERR ID$addr конфликт адресов"
                            0 -> "OK ID$addr T=" + tempStr(temp) + " F=" + freq
                            2 -> "ERR ID$addr T=" + tempStr(temp) + " F=" + freq
                            else -> "ERR ID$addr нет связи"
                        }
                        setMr(0, status, C_ALARM_R)
                        setMr(1, (if (pos == 0) "> " else "  ") + "ID: $editId  (ДУТ=$addr)",
                              if (pos == 0) C_WARN_Y else C_FG)
                        setMr(2, (if (pos == 1) "> " else "  ") + "Уср: $preset$avgTxt",
                              if (pos == 1) C_WARN_Y else C_FG)
                        setMr(3, (if (pos == 2) "> " else "  ") + "Калибр. с топливом",
                              if (pos == 2) C_WARN_Y else C_FG)
                        setMr(4, (if (pos == 3) "> " else "  ") + "Калибр. без топлива",
                              if (pos == 3) C_WARN_Y else C_FG)
                    }
                    1 -> {
                        showMirror("КАЛИБРОВКА С ТОПЛИВОМ", C_ACC)
                        setMr(0, "НАПОЛНИТЕ ДАТЧИК", C_WARN_Y)
                        setMr(1, if (fresh) "F = $freq Гц" else "F = ждём...",
                              if (fresh) C_OK_G else C_ALARM_R)
                        setMr(2, "СТАРТ=да  СТОП=отмена", C_DIM_G)
                        setMr(3, "", C_FG)
                        setMr(4, "", C_FG)
                    }
                    2 -> {
                        showMirror("КАЛИБРОВКА С ТОПЛИВОМ", C_ACC)
                        setMr(0, "ОПУСТОШИТЕ ДАТЧИК", C_WARN_Y)
                        setMr(1, if (fresh) "F = $freq Гц" else "F = ждём...",
                              if (fresh) C_OK_G else C_ALARM_R)
                        setMr(2, "СТАРТ=да  СТОП=отмена", C_DIM_G)
                        setMr(3, "", C_FG)
                        setMr(4, "", C_FG)
                    }
                    4 -> {
                        showMirror("КАЛИБРОВКА БЕЗ ТОПЛИВА", C_ACC)
                        setMr(0, "Датчик пуст?", C_WARN_Y)
                        setMr(1, if (fresh) "F0 = $freq Гц" else "F0 = ждём...",
                              if (fresh) C_OK_G else C_ALARM_R)
                        setMr(2, "СТАРТ=да  СТОП=отмена", C_DIM_G)
                        setMr(3, "", C_FG)
                        setMr(4, "", C_FG)
                    }
                    else -> {
                        showMirror("КАЛИБРОВКА ДУТ", C_ACC)
                        val ok = (result == 0)
                        setMr(0, if (ok) "F_min ЗАПИСАН" else "F_min ОШИБКА",
                              if (ok) C_OK_G else C_ALARM_R)
                        setMr(1, if (ok) "F_max ЗАПИСАН" else "F_max ОШИБКА",
                              if (ok) C_OK_G else C_ALARM_R)
                        setMr(2, "СТАРТ-повтор СТОП-выход", C_DIM_G)
                        setMr(3, "", C_FG)
                        setMr(4, "", C_FG)
                    }
                }
            }

            "ALARM" -> {
                showMirror("АВАРИЯ!", C_ALARM_R)
                setMr(0, "НЕТ ИМПУЛЬСОВ", C_FG)
                setMr(1, "ВВЕРХ = БЫСТРО", C_OK_G)
                setMr(2, "ВНИЗ = МЕДЛЕННО", C_OK_G)
                setMr(3, "СТОП = ОТМЕНА", C_WARN_Y)
                setMr(4, "", C_FG)
            }

            else -> llMirror.visibility = View.GONE
        }
    }

    // ---------- Телеметрия ----------

    private fun renderState(st: UiState) {
        tvConn.text = when {
            st.btConnected -> "Подключено: ${st.btDeviceName}"
            st.reconnecting -> "Переподключение..."
            else -> "Не подключено"
        }
        tvConn.setTextColor(if (st.btConnected) C_OK_G else C_DIM_G)
        btnConnect.text = if (st.btConnected) "Отключить" else "Подключить"
        tvError.text = st.lastError ?: ""

        renderTable(st.table1, tvTable1)
        renderTable(st.table2, tvTable2)

        tvLog.text = if (st.log.isEmpty()) "" else st.log.joinToString("\n")
    }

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
        m.startsWith("ALARM") -> C_ALARM_R
        m == "RUN_FAST" -> C_OK_G
        m == "PAUSE_TIMER" || m == "PAUSED_DOSE" || m == "PAUSED_TIMER" ||
                m == "CALIB" || m == "CAL_PAUSE" || m == "RUN_SLOW" -> C_WARN_Y
        m == "COAST" -> C_ACC
        else -> C_DIM_G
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
