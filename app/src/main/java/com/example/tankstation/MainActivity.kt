package com.example.tankstation

import android.Manifest
import android.bluetooth.BluetoothDevice
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.text.SpannableStringBuilder
import android.text.style.ForegroundColorSpan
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
import com.example.tankstation.model.TableRow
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

// ================== Переводы интерфейса приложения ==================
// Язык синхронизируется со станцией: ST,...,lg=N и SC,LANG,pos,cur
object L {
    var lang = 0
    private val m = mapOf(
        "connect" to arrayOf("Подключить", "Connect", "Polacz", "Косу"),
        "disconnect" to arrayOf("Отключить", "Disconnect", "Rozlacz", "Ажырату"),
        "start" to arrayOf("СТАРТ", "START", "START", "СТАРТ"),
        "stop" to arrayOf("СТОП", "STOP", "STOP", "СТОП"),
        "menu" to arrayOf("МЕНЮ", "MENU", "MENU", "МЕЗІР"),
        "send" to arrayOf("Выгрузить таблицу (BT)", "Send table (BT)", "Wyslij tab. (BT)", "Кесте жiber (BT)"),
        "export" to arrayOf("Экспорт CSV", "Export CSV", "Eksport CSV", "CSV экспорт"),
        "wipe" to arrayOf("Очистить таблицу", "Wipe table", "Wyczysc tab.", "Кестені тазалау"),
        "log" to arrayOf("Журнал", "Log", "Dziennik", "Журнал"),
        "mode_lbl" to arrayOf("Режим:", "Mode:", "Tryb:", "Режим:"),
        "pause_lbl" to arrayOf("Пауза:", "Pause:", "Pauza:", "Куту:"),
        "curdose" to arrayOf("Тек. доза:", "Dose:", "Dawka:", "Доза:"),
        "sum" toArrayOf("Сумма:", "Total:", "Suma:", "Барлыгы:") as Any, // placeholder replaced below
        "dut1" to arrayOf("ДУТ1:", "FSL1:", "Czuj1:", "ДУТ1:"),
        "dut2" to arrayOf("ДУТ2:", "FSL2:", "Czuj2:", "ДУТ2:"),
        "points" to arrayOf("Точек:", "Points:", "Punktow:", "Нуктелер:"),
        "lit" to arrayOf("л", "L", "l", "л"),
        "sec" to arrayOf("с", "s", "s", "с"),
        "m_dose" to arrayOf("Доза:", "Dose:", "Dawka:", "Доза:"),
        "m_pause" to arrayOf("Пауза:", "Pause:", "Pauza:", "Куту:"),
        "m_purge" to arrayOf("Откачка:", "Purge:", "Odsysanie:", "Сору:"),
        "m_dut" to arrayOf("ДУТ:", "FSL:", "Czujnik:", "ДУТ:"),
        "m_cdut" to arrayOf("Калибровка ДУТ", "FSL calibr.", "Kalibracja czuj.", "ДУТ калибрлеу"),
        "m_ccnt" to arrayOf("Калибровка счёт.", "Counter calibr.", "Kalibr. licznika", "Санагыш калибр."),
        "run" to arrayOf("РАБ", "RUN", "PRACA", "ЖУМЫС"),
        "wait" to arrayOf("ЖДЁТ", "WAIT", "CZEKA", "КУТУ"),
        "off" to arrayOf("ВЫКЛ", "OFF", "WYLACZ", "ОШИРУЛИ"),
        "t_cal" to arrayOf("КАЛИБРОВКА", "CALIBRATION", "KALIBRACJA", "КАЛИБРЛЕУ"),
        "t_stop" to arrayOf("СТОП", "STOP", "STOP", "СТОП"),
        "t_pour" to arrayOf("ПРОЛИВ", "POUR", "LANIE", "КУЮ"),
        "t_pause" to arrayOf("ПАУЗА", "PAUSE", "PAUZA", "КУТУ"),
        "t_dut" to arrayOf("КАЛИБРОВКА ДУТ", "FSL CALIBRATION", "KALIBR. CZUJNIKA", "ДУТ КАЛИБРЛЕУ"),
        "t_calf" to arrayOf("КАЛИБРОВКА С ТОПЛИВОМ", "CALIB WITH FUEL", "KALIBR. Z PALIWEM", "КАЛИБР. ЖАНАРМЕН"),
        "t_calnf" to arrayOf("КАЛИБРОВКА БЕЗ ТОПЛИВА", "CALIB NO FUEL", "KALIBR. BEZ PAL.", "КАЛИБР. ЖАНАРСЫЗ"),
        "t_lang" to arrayOf("ЯЗЫК", "LANGUAGE", "JEZYK", "ТИЛ"),
        "t_alarm" to arrayOf("АВАРИЯ!", "ALARM!", "ALARM!", "ДАГДАРЫС!"),
        "c_vol" to arrayOf("Объём:", "Vol:", "Objet:", "Колем:"),
        "c_ipl" to arrayOf("Имп/л:", "Imp/l:", "Imp/l:", "Имп/л:"),
        "c_pause" to arrayOf("Пауза:", "Pause:", "Pauza:", "Куту:"),
        "c_save" to arrayOf("Сохранить", "Save", "Zapisz", "Сактау"),
        "c_alarmin" to arrayOf("Авария через: %s с", "Alarm in: %s s", "Alarm za: %s s", "Дагдарыс: %s с"),
        "c_imp" to arrayOf("Имп: %s", "Imp: %s", "Imp: %s", "Имп: %s"),
        "h_resume" to arrayOf("СТАРТ-продолжить  СТОП-конец", "START-resume  STOP-end", "START-contin  STOP-koniec", "СТАРТ-жалг.  СТОП-аяк"),
        "h_field" to arrayOf("СТАРТ-пролив  МОДА-поле", "START-pour  MODE-field", "START-lanie  MODA-pole", "СТАРТ-кую  МОДА-парам"),
        "d_id" to arrayOf("ID:", "ID:", "ID:", "ID:"),
        "d_avg" to arrayOf("Уср:", "Avg:", "Usr:", "Орт:"),
        "d_cf" to arrayOf("Калибр. с топливом", "Calib. with fuel", "Kalibr. z paliwem", "Калибр. жанармен"),
        "d_cnf" to arrayOf("Калибр. без топлива", "Calib. no fuel", "Kalibr. bez pal.", "Калибр. жанарсыз"),
        "d_fill" to arrayOf("НАПОЛНИТЕ ДАТЧИК", "FILL SENSOR", "NAPELNIJ CZUJNIK", "СЕНСОР ТОЛДЫРУ"),
        "d_empty" to arrayOf("ОПУСТОШИТЕ ДАТЧИК", "EMPTY SENSOR", "OPROZNIJ CZUJNIK", "СЕНСОР БОСАТУ"),
        "d_q" to arrayOf("Датчик пуст?", "Sensor empty?", "Czujnik pusty?", "Сенсор бос па?"),
        "d_wait" to arrayOf("F = ждём...", "F = wait...", "F = czekam...", "F = кутем."),
        "d_saved" to arrayOf("%s ЗАПИСАН", "%s SAVED", "%s ZAPIS.", "%s ЖАЗЫЛДЫ"),
        "d_err" to arrayOf("%s ОШИБКА", "%s ERROR", "%s BLAD", "%s КАТЕ"),
        "d_retry" to arrayOf("СТАРТ-повтор  СТОП-выход", "START-retry  STOP-exit", "START-ponow  STOP-wyjsc", "СТАРТ-кайта  СТОП-шиг"),
        "d_yesno" to arrayOf("СТАРТ=да  СТОП=отмена", "START=yes  STOP=cancel", "START=tak  STOP=anuluj", "СТАРТ=иа  СТОП=жок"),
        "d_conflict" to arrayOf("конфликт адресов", "addr conflict", "konflikt adr.", "адр. конфликт"),
        "d_nolink" to arrayOf("нет связи", "no link", "brak lacza", "байл. жок"),
        "a_nopulse" to arrayOf("НЕТ ИМПУЛЬСОВ", "NO PULSES", "BRAK IMPULSOW", "ИМПУЛЬС ЖОК"),
        "a_up" to arrayOf("ВВЕРХ = БЫСТРО", "UP = FAST", "GORA = SZYBKO", "ЖОГАРЫ = ЖЫЛДАМ"),
        "a_down" to arrayOf("ВНИЗ = МЕДЛЕННО", "DOWN = SLOW", "DOL = WOLNO", "ТОМЕН = БАЯУ"),
        "a_stop" to arrayOf("СТОП = ОТМЕНА", "STOP = CANCEL", "STOP = ANULUJ", "СТОП = БОЛД."),
        "h_lang" to arrayOf("СТАРТ-выбрать  СТОП-выход", "START-sel  STOP-exit", "START-wyb  STOP-wyj", "СТАРТ-танда  СТОП-шиг"),
        // статусы
        "st_IDLE" to arrayOf("ГОТОВ", "READY", "GOTOWY", "ДАЙЫН"),
        "st_RUN_FAST" to arrayOf("БЫСТРО", "FAST", "SZYBKO", "ЖЫЛДАМ"),
        "st_RUN_SLOW" to arrayOf("МЕДЛЕННО", "SLOW", "WOLNO", "БАЯУ"),
        "st_COAST" to arrayOf("ХВОСТ", "TAIL", "KONC.", "СОН"),
        "st_PAUSE_TIMER" to arrayOf("ПАУЗА", "PAUSE", "PAUZA", "КУТУ"),
        "st_PAUSED_DOSE" to arrayOf("ПАУЗА ДОЗЫ", "DOSE PAUSE", "PAUZA DAWKI", "ДОЗА КУТУ"),
        "st_PAUSED_TIMER" to arrayOf("ПАУЗА ОТСЧ.", "TIMER PAUSE", "PAUZA ODL.", "САНАУ КУТУ"),
        "st_TOPUP" to arrayOf("ДОЛИВ", "TOPUP", "DOLEW", "КУЮ"),
        "st_POUR" to arrayOf("ПРОЛИВ", "POUR", "LANIE", "КУЮ"),
        "st_CALIB" to arrayOf("КАЛИБРОВКА", "CALIBRATION", "KALIBRACJA", "КАЛИБРЛЕУ"),
        "st_CAL_PAUSE" to arrayOf("КАЛ. ПАУЗА", "CAL. PAUSE", "KALIBR. PAUZA", "КАЛИБР. КУТУ"),
        "st_CALIB_DUT" to arrayOf("КАЛ. ДУТ", "FSL CAL.", "KALIBR. CZUJ.", "ДУТ КАЛИБР."),
        "st_PURGE" to arrayOf("ПРОДУВКА", "PURGE", "PRZEPYW.", "СОРУ"),
        "st_PURGE_WAIT" to arrayOf("ПРОДУВКА ОЖИД.", "PURGE WAIT", "CZEKA PRZEP.", "СОРУ КУТУ"),
        "st_WAIT_POINT" to arrayOf("ОЖИД. ТОЧКИ", "WAIT POINT", "CZEKA PUNKT", "НУКТЕ КУТУ"),
        "st_ALARM_DOSE" to arrayOf("АВАРИЯ!", "ALARM!", "ALARM!", "ДАГДАРЫС!"),
        "st_ALARM_CAL" to arrayOf("АВАРИЯ КАЛ.", "CALIB ALARM", "ALARM KALIBR.", "КАЛИБР. ДАГДАРЫС"),
        // диалоги
        "dlg_empty" to arrayOf("Таблицы пусты", "Tables empty", "Tabele puste", "Кестелер бос"),
        "dlg_err" to arrayOf("Ошибка экспорта: %s", "Export error: %s", "Blad eksportu: %s", "Экспорт катесі: %s"),
        "dlg_brand_t" to arrayOf("Марка", "Brand", "Marka", "Марка"),
        "dlg_brand_h" to arrayOf("Марка машины", "Car brand", "Marka auta", "Козді маркасы"),
        "dlg_plate_t" to arrayOf("Гос номер", "Plate No.", "Nr tablicy", "Мемл. номер"),
        "dlg_plate_h" to arrayOf("Гос номер", "Plate No.", "Nr tablicy", "Мемл. номер"),
        "dlg_ok" to arrayOf("ОК", "OK", "OK", "ОК"),
        "dlg_cancel" to arrayOf("Отмена", "Cancel", "Anuluj", "Болдырмау"),
        "dlg_pick" to arrayOf("Выберите модуль", "Select module", "Wybierz modul", "Модуль танданыз"),
        "dlg_close" to arrayOf("Закрыть", "Close", "Zamknij", "Жабу"),
        "dlg_nodev" to arrayOf("Устройств нет — подождите 15–20 с (идёт скан)", "No devices — wait 15-20 s (scanning)", "Brak urzadzen — czekaj 15-20 s", "Курылгы жок — 15-20 с кут"),
        "conn_on" to arrayOf("Подключено: %s", "Connected: %s", "Polaczono: %s", "Косылды: %s"),
        "conn_recon" to arrayOf("Переподключение...", "Reconnecting...", "Ponowne laczenie...", "Кайта косылуда..."),
        "conn_off" to arrayOf("Не подключено", "Not connected", "Nie polaczono", "Косылмаган")
    )
    fun s(key: String, vararg args: Any): String {
        val a = m[key] ?: return key
        val raw = a[L.lang.coerceIn(0, 3)]
        return if (args.isEmpty()) raw else String.format(Locale.US, raw, *args)
    }
}

class MainActivity : AppCompatActivity() {

    private lateinit var bt: BtService
    private val uiScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    private lateinit var tvConn: TextView
    private lateinit var tvError: TextView
    private lateinit var tvState: TextView
    private lateinit var tvPause: TextView
    private lateinit var tvCur: TextView
    private lateinit var tvTotal: TextView
    private lateinit var tvVol: TextView
    private lateinit var tvD1: TextView
    private lateinit var tvD2: TextView
    private lateinit var tvTblCount: TextView
    private lateinit var tvTable1: TextView
    private lateinit var tvTable2: TextView
    private lateinit var tvLog: TextView
    private lateinit var btnConnect: Button
    private lateinit var graph: GraphView

    private lateinit var llMirror: LinearLayout
    private lateinit var tvMrTitle: TextView
    private val tvMr = ArrayList<TextView>(6)

    private var menuPosCur = -1
    private var dutPosCur = -1
    private var calFieldCur = -1
    private var langPosCur = -1
    private var lastScr = ""

    private var carBrand: String = ""
    private var carPlate: String = ""

    private val C_FG = 0xFFFFFFFF.toInt()
    private val C_WARN = 0xFFFFD600.toInt()
    private val C_ALARM_R = 0xFFFF1744.toInt()
    private val C_OK_G = 0xFF00E676.toInt()
    private val C_DIM_G = 0xFF9E9E9E.toInt()
    private val C_ACC = 0xFF00FFFF.toInt()
    private val C_SEL_BG = 0xFF2E2E36.toInt()
    private val C_ROW_BG = 0xFF101014.toInt()

    private val LANG_NAMES = arrayOf("Русский", "English", "Polski", "Казакша")

    private val permLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        bt = BtService(this)

        tvConn = findViewById(R.id.tvConn)
        tvError = findViewById(R.id.tvError)
        tvState = findViewById(R.id.tvState)
        tvPause = findViewById(R.id.tvPause)
        tvCur = findViewById(R.id.tvCur)
        tvTotal = findViewById(R.id.tvTotal)
        tvVol = findViewById(R.id.tvVol)
        tvD1 = findViewById(R.id.tvD1)
        tvD2 = findViewById(R.id.tvD2)
        tvTblCount = findViewById(R.id.tvTblCount)
        tvTable1 = findViewById(R.id.tvTable1)
        tvTable2 = findViewById(R.id.tvTable2)
        tvLog = findViewById(R.id.tvLog)
        btnConnect = findViewById(R.id.btnConnect)
        graph = findViewById(R.id.graphView)

        llMirror = findViewById(R.id.llMirror)
        tvMrTitle = findViewById(R.id.tvMrTitle)
        tvMr.add(findViewById(R.id.tvMr0))
        tvMr.add(findViewById(R.id.tvMr1))
        tvMr.add(findViewById(R.id.tvMr2))
        tvMr.add(findViewById(R.id.tvMr3))
        tvMr.add(findViewById(R.id.tvMr4))
        tvMr.add(findViewById(R.id.tvMr5))

        for (i in 0 until 6) {
            tvMr[i].setOnClickListener { onRowTap(i) }
        }

        applyStationStyle()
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

    // ---------- Стиль и переводы ----------

    private fun dp(v: Float): Int = (v * resources.displayMetrics.density + 0.5f).toInt()

    private fun applyStationStyle() {
        val mono = Typeface.MONOSPACE
        val textIds = listOf(
            R.id.tvConn, R.id.tvError, R.id.tvState, R.id.tvPause, R.id.tvCur,
            R.id.tvTotal, R.id.tvVol, R.id.tvD1, R.id.tvD2, R.id.tvTblCount,
            R.id.tvTable1, R.id.tvTable2, R.id.tvLog,
            R.id.tvMrTitle, R.id.tvMr0, R.id.tvMr1, R.id.tvMr2,
            R.id.tvMr3, R.id.tvMr4, R.id.tvMr5
        )
        for (id in textIds) {
            val v = findViewById<TextView>(id) ?: continue
            v.typeface = mono
            v.setTextColor(C_FG)
        }
        val btnIds = listOf(
            R.id.btnConnect, R.id.btnStart, R.id.btnStop, R.id.btnMode,
            R.id.btnUp, R.id.btnDown, R.id.btnSendTable, R.id.btnWipe,
            R.id.btnLog, R.id.btnExportCsv
        )
        for (id in btnIds) {
            val b = findViewById<Button>(id) ?: continue
            b.typeface = mono
            b.isAllCaps = false
            val gd = GradientDrawable().apply {
                cornerRadius = dp(10f).toFloat()
                setColor(0xFF16161C.toInt())
                setStroke(dp(1.5f), C_ACC)
            }
            b.background = gd
            b.setTextColor(C_ACC)
            b.setPadding(dp(10f), dp(6f), dp(10f), dp(6f))
        }
        applyLangTexts()

        val panel = GradientDrawable().apply {
            cornerRadius = dp(8f).toFloat()
            setColor(C_ROW_BG)
            setStroke(dp(1f), 0xFF3A3A44.toInt())
        }
        llMirror.background = panel
        tvMrTitle.typeface = mono
        tvMrTitle.textSize = 14f
        for (i in 0 until 6) {
            tvMr[i].typeface = mono
            tvMr[i].textSize = 12f                 // компактнее — 6 строк влезают
            tvMr[i].includeFontPadding = false
            tvMr[i].setPadding(dp(8f), dp(2f), dp(8f), dp(2f))
            tvMr[i].setBackgroundColor(C_ROW_BG)
        }
    }

    // Тексты кнопок и заголовков — на текущем языке
    private fun applyLangTexts() {
        btnConnect.text = L.s(if (bt.state.value.btConnected) "disconnect" else "connect")
        findViewById<Button>(R.id.btnStart).text = L.s("start")
        findViewById<Button>(R.id.btnStop).text = L.s("stop")
        findViewById<Button>(R.id.btnMode).text = L.s("menu")
        findViewById<Button>(R.id.btnSendTable).text = L.s("send")
        findViewById<Button>(R.id.btnExportCsv).text = L.s("export")
        findViewById<Button>(R.id.btnWipe).text = L.s("wipe")
        findViewById<Button>(R.id.btnLog).text = L.s("log")
        // стрелки оставляем символами
        findViewById<Button>(R.id.btnUp).text = "←"
        findViewById<Button>(R.id.btnDown).text = "→"
    }

    // ---------- Тап по строке зеркала ----------

    private fun onRowTap(i: Int) {
        if (!bt.state.value.btConnected) return
        when (lastScr) {
            "MENU" -> {
                val p = menuPosCur
                if (p < 0) return
                if (i == p) { bt.send("START"); return }
                uiScope.launch {
                    if (i > p) {
                        repeat(i - p) { bt.send("MODE"); delay(120) }
                    } else {
                        bt.send("MODE")
                        delay(200)
                        bt.send("MODE")
                        delay(200)
                        repeat(i) { bt.send("MODE"); delay(120) }
                    }
                }
            }
            "DUT" -> {
                if (i == 0) return
                val target = i - 1
                val p = dutPosCur
                if (p < 0) return
                if (target == p) { bt.send("START"); return }
                uiScope.launch {
                    repeat((target - p + 4) % 4) { bt.send("MODE"); delay(120) }
                }
            }
            "CAL" -> {
                if (i < 1 || i > 4) return
                val target = i - 1
                val p = calFieldCur
                if (p < 0) return
                if (target == p) { bt.send("START"); return }
                uiScope.launch {
                    repeat((target - p + 4) % 4) { bt.send("MODE"); delay(120) }
                }
            }
            "LANG" -> {
                val p = langPosCur
                if (p < 0 || i > 3) return
                if (i == p) { bt.send("START"); return }
                uiScope.launch {
                    repeat((i - p + 4) % 4) { bt.send("MODE"); delay(120) }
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
        tvMr[i].setBackgroundColor(C_ROW_BG)
    }

    private fun setMrRow(i: Int, cursor: Boolean, label: String, value: String? = null,
                         valueColor: Int = C_OK_G) {
        val sb = SpannableStringBuilder()
        sb.append(if (cursor) "> " else "  ")
        val ls = sb.length
        sb.append(label)
        sb.setSpan(ForegroundColorSpan(if (cursor) C_WARN else C_FG), ls, sb.length, 0)
        if (value != null) {
            sb.append(" ")
            val vs = sb.length
            sb.append(value)
            sb.setSpan(ForegroundColorSpan(valueColor), vs, sb.length, 0)
        }
        tvMr[i].text = sb
        tvMr[i].setTextColor(C_FG)
        tvMr[i].setBackgroundColor(if (cursor) C_SEL_BG else C_ROW_BG)
    }

    private fun tempStr(t: Int): String = (if (t >= 0) "+" else "") + t.toString()

    private fun renderScreen(line: String) {
        if (!line.startsWith("SC,")) return
        val p = line.split(",")
        lastScr = p.getOrNull(1) ?: "MAIN"
        when (lastScr) {
            "MAIN" -> {
                llMirror.visibility = View.INVISIBLE
                menuPosCur = -1; dutPosCur = -1; calFieldCur = -1; langPosCur = -1
            }

            "MENU" -> {
                val pos = (p.getOrNull(2) ?: "0").toIntOrNull() ?: 0
                menuPosCur = pos; dutPosCur = -1; calFieldCur = -1; langPosCur = -1
                val dose = p.getOrNull(3) ?: "10.0"
                val pause = p.getOrNull(4) ?: "10.0"
                val purge = (p.getOrNull(5) ?: "0").toIntOrNull() ?: 0
                val dutm = (p.getOrNull(6) ?: "0").toIntOrNull() ?: 0
                showMirror(L.s("menu"), C_ACC)
                val purgeName = if (purge == 2) L.s("run") else if (purge == 1) L.s("wait") else L.s("off")
                val dutName = when (dutm) { 0 -> "ID1"; 1 -> "ID2"; else -> "ID1+ID2" }
                setMrRow(0, pos == 0, L.s("m_dose"), "$dose ${L.s("lit")}")
                setMrRow(1, pos == 1, L.s("m_pause"), "$pause ${L.s("sec")}")
                setMrRow(2, pos == 2, L.s("m_purge"), purgeName)
                setMrRow(3, pos == 3, L.s("m_dut"), dutName)
                setMrRow(4, pos == 4, L.s("m_cdut"), ">", C_DIM_G)
                setMrRow(5, pos == 5, L.s("m_ccnt"), ">", C_DIM_G)
            }

            "CAL" -> {
                val field = (p.getOrNull(2) ?: "0").toIntOrNull() ?: 0
                calFieldCur = field; menuPosCur = -1; dutPosCur = -1; langPosCur = -1
                val pouring = (p.getOrNull(3) ?: "0") == "1"
                val calPause = (p.getOrNull(4) ?: "0") == "1"
                val refVol = p.getOrNull(5) ?: "1.0"
                val pp = p.getOrNull(6) ?: "450.0"
                val pauseSec = p.getOrNull(7) ?: "30"
                val imp = p.getOrNull(8) ?: "0"
                val leftS = p.getOrNull(9) ?: "0"
                val title = L.s("t_cal") + " " + when {
                    calPause -> L.s("t_pause")
                    pouring -> L.s("t_pour")
                    else -> L.s("t_stop")
                }
                showMirror(title, C_ACC)
                setMrRow(0, field == 0, L.s("c_vol"), "$refVol ${L.s("lit")}")
                setMrRow(1, field == 1, L.s("c_ipl"), pp)
                setMrRow(2, field == 2, L.s("c_pause"), "$pauseSec ${L.s("sec")}")
                setMrRow(3, field == 3, L.s("c_save"), null)
                if (calPause) setMr(4, "  " + L.s("c_alarmin", leftS), C_WARN)
                else setMr(4, "  " + L.s("c_imp", imp), C_DIM_G)
                setMr(5, "  " + if (calPause) L.s("h_resume") else L.s("h_field"), C_DIM_G)
            }

            "DUT" -> {
                val st = (p.getOrNull(2) ?: "0").toIntOrNull() ?: 0
                val pos = (p.getOrNull(3) ?: "0").toIntOrNull() ?: 0
                dutPosCur = if (st == 0) pos else -1
                menuPosCur = -1; calFieldCur = -1; langPosCur = -1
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
                    " [" + L.s("m_dut").removeSuffix(":") + ":" +
                            (if (avgType == 1) "SMA" else "EMA") + " " + avgTime + L.s("sec") + "]"
                else " [${L.s("m_dut").removeSuffix(":")}:?]"

                when (st) {
                    0 -> {
                        showMirror(L.s("t_dut"), C_ALARM_R)
                        val status = when (scode) {
                            1 -> "ERR ID$addr ${L.s("d_conflict")}"
                            0 -> "OK ID$addr T=" + tempStr(temp) + " F=" + freq
                            2 -> "ERR ID$addr T=" + tempStr(temp) + " F=" + freq
                            else -> "ERR ID$addr ${L.s("d_nolink")}"
                        }
                        setMr(0, status, C_ALARM_R)
                        setMrRow(1, pos == 0, L.s("d_id"), "$editId  (${L.s("m_dut").removeSuffix(":")}=$addr)")
                        setMrRow(2, pos == 1, L.s("d_avg"), "$preset$avgTxt")
                        setMrRow(3, pos == 2, L.s("d_cf"), null)
                        setMrRow(4, pos == 3, L.s("d_cnf"), null)
                    }
                    1 -> {
                        showMirror(L.s("t_calf"), C_ACC)
                        setMr(0, "  " + L.s("d_fill"), C_WARN)
                        setMr(1, if (fresh) "  F = $freq Гц" else "  " + L.s("d_wait"),
                              if (fresh) C_OK_G else C_ALARM_R)
                        setMr(2, "  " + L.s("d_yesno"), C_DIM_G)
                        setMr(3, "", C_FG)
                        setMr(4, "", C_FG)
                    }
                    2 -> {
                        showMirror(L.s("t_calf"), C_ACC)
                        setMr(0, "  " + L.s("d_empty"), C_WARN)
                        setMr(1, if (fresh) "  F = $freq Гц" else "  " + L.s("d_wait"),
                              if (fresh) C_OK_G else C_ALARM_R)
                        setMr(2, "  " + L.s("d_yesno"), C_DIM_G)
                        setMr(3, "", C_FG)
                        setMr(4, "", C_FG)
                    }
                    4 -> {
                        showMirror(L.s("t_calnf"), C_ACC)
                        setMr(0, "  " + L.s("d_q"), C_WARN)
                        setMr(1, if (fresh) "  F0 = $freq Гц" else "  " + L.s("d_wait"),
                              if (fresh) C_OK_G else C_ALARM_R)
                        setMr(2, "  " + L.s("d_yesno"), C_DIM_G)
                        setMr(3, "", C_FG)
                        setMr(4, "", C_FG)
                    }
                    else -> {
                        showMirror(L.s("t_dut"), C_ACC)
                        val ok = (result == 0)
                        setMr(0, "  " + L.s(if (ok) "d_saved" else "d_err", "F_min"),
                              if (ok) C_OK_G else C_ALARM_R)
                        setMr(1, "  " + L.s(if (ok) "d_saved" else "d_err", "F_max"),
                              if (ok) C_OK_G else C_ALARM_R)
                        setMr(2, "  " + L.s("d_retry"), C_DIM_G)
                        setMr(3, "", C_FG)
                        setMr(4, "", C_FG)
                    }
                }
                setMr(5, "", C_FG)
            }

            "LANG" -> {
                val pos = (p.getOrNull(2) ?: "0").toIntOrNull() ?: 0
                val curLang = (p.getOrNull(3) ?: "0").toIntOrNull() ?: 0
                L.lang = curLang.coerceIn(0, 3)
                applyLangTexts()
                langPosCur = pos
                menuPosCur = -1; dutPosCur = -1; calFieldCur = -1
                showMirror(L.s("t_lang"), C_ACC)
                for (i in LANG_NAMES.indices) {
                    setMrRow(i, i == pos, LANG_NAMES[i], if (i == curLang) "*" else null)
                }
                setMr(4, "", C_FG)
                setMr(5, "  " + L.s("h_lang"), C_DIM_G)
            }

            "ALARM" -> {
                showMirror(L.s("t_alarm"), C_ALARM_R)
                setMr(0, "  " + L.s("a_nopulse"), C_FG)
                setMr(1, "  " + L.s("a_up"), C_OK_G)
                setMr(2, "  " + L.s("a_down"), C_OK_G)
                setMr(3, "  " + L.s("a_stop"), C_WARN)
                setMr(4, "", C_FG)
                setMr(5, "", C_FG)
            }

            else -> llMirror.visibility = View.INVISIBLE
        }
    }

    // ---------- Телеметрия ----------

    private fun renderState(st: UiState) {
        tvConn.text = when {
            st.btConnected -> L.s("conn_on", st.btDeviceName)
            st.reconnecting -> L.s("conn_recon")
            else -> L.s("conn_off")
        }
        tvConn.setTextColor(if (st.btConnected) C_OK_G else C_DIM_G)
        btnConnect.text = L.s(if (st.btConnected) "disconnect" else "connect")
        tvError.setTextColor(C_ALARM_R)
        tvError.text = st.lastError ?: ""

        renderTable(st.table1, tvTable1)
        renderTable(st.table2, tvTable2)

        graph.data1 = st.table1.rows
        graph.data2 = st.table2.rows
        graph.invalidate()

        tvLog.setTextColor(C_DIM_G)
        tvLog.text = if (st.log.isEmpty()) "" else st.log.joinToString("\n")
    }

    private fun renderStatus(line: String) {
        if (!line.startsWith("ST,")) return
        val parts = line.split(",")
        val mode = parts.getOrNull(1) ?: "IDLE"
        var cur = "0.00"; var total = "0.00"
        var d1 = "—"; var d2 = "—"; var v = "—"; var tbl = "0"
        var pr = -1L
        var lg = -1
        for (i in 2 until parts.size) {
            val p = parts[i]
            val eq = p.indexOf('=')
            if (eq <= 0) continue
            val k = p.substring(0, eq).trim()
            val vv = p.substring(eq + 1).trim()
            when (k) {
                "cur" -> cur = vv
                "total" -> total = vv
                "D1" -> d1 = if (vv == "65535") "—" else vv
                "D2" -> d2 = if (vv == "65535") "—" else vv
                "V" -> v = vv
                "tbl" -> tbl = vv
                "pr" -> pr = vv.toLongOrNull() ?: -1L
                "lg" -> { val n = vv.toIntOrNull() ?: -1; if (n in 0..3 && n != L.lang) { L.lang = n; applyLangTexts() } }
            }
        }
        tvState.text = "${L.s("mode_lbl")} ${L.s("st_$mode", )}"
        tvState.setTextColor(statusColor(mode))
        tvPause.text = if (pr >= 0) "${L.s("pause_lbl")} $pr ${L.s("sec")}" else "${L.s("pause_lbl")} —"
        tvCur.text = "${L.s("curdose")} $cur ${L.s("lit")}"
        tvCur.setTextColor(C_ACC)
        tvTotal.text = "${L.s("sum")} $total ${L.s("lit")}"
        tvVol.text = "V = $v ${L.s("lit")}"
        tvD1.text = "${L.s("dut1")} $d1"
        tvD2.text = "${L.s("dut2")} $d2"
        tvTblCount.text = "${L.s("points")} $tbl"
    }

    private fun statusColor(m: String): Int = when {
        m.startsWith("ALARM") -> C_ALARM_R
        m == "RUN_FAST" -> C_OK_G
        m == "PAUSE_TIMER" || m == "PAUSED_DOSE" || m == "PAUSED_TIMER" ||
                m == "CALIB" || m == "CAL_PAUSE" || m == "RUN_SLOW" -> C_WARN
        m == "COAST" -> C_ACC
        else -> C_DIM_G
    }

    private fun renderTable(t: TableData, tv: TextView) {
        if (t.rows.isEmpty()) { tv.text = ""; return }
        val sb = StringBuilder(t.title).append('\n')
        for (r in t.rows) {
            sb.append(String.format(Locale.US, "%8d  %8.2f %s%n", r.raw, r.liters, L.s("lit")))
        }
        tv.text = sb.toString()
    }

    // ---------- Выбор устройства ----------

    private fun showDeviceDialog() {
        val devs = bt.pairedDevices()
        if (devs.isEmpty()) {
            Toast.makeText(this, L.s("dlg_nodev"), Toast.LENGTH_SHORT).show()
            return
        }
        val names = devs.map { d ->
            val n = try { d.name } catch (_: SecurityException) { "?" }
            "$n  [${d.address}]"
        }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle(L.s("dlg_pick"))
            .setItems(names) { _, which -> bt.connect(devs[which]) }
            .setNegativeButton(L.s("dlg_close"), null)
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
        if (st.table1.rows.isEmpty() && st.table2.rows.isEmpty()) {
            Toast.makeText(this, L.s("dlg_empty"), Toast.LENGTH_SHORT).show()
            return
        }
        askBrand(st)
    }

    private fun askBrand(st: UiState) {
        val et = EditText(this).apply { hint = L.s("dlg_brand_h") }
        AlertDialog.Builder(this)
            .setTitle(L.s("dlg_brand_t"))
            .setView(et)
            .setPositiveButton(L.s("dlg_ok")) { _, _ ->
                carBrand = et.text.toString().trim()
                askPlate(st)
            }
            .setNegativeButton(L.s("dlg_cancel"), null)
            .show()
    }

    private fun askPlate(st: UiState) {
        val et = EditText(this).apply { hint = L.s("dlg_plate_h") }
        AlertDialog.Builder(this)
            .setTitle(L.s("dlg_plate_t"))
            .setView(et)
            .setPositiveButton(L.s("dlg_ok")) { _, _ ->
                val plate = et.text.toString().trim()
                    .uppercase().replace(" ", "")
                carPlate = plate
                doExport(st)
            }
            .setNegativeButton(L.s("dlg_cancel"), null)
            .show()
    }

    private fun fileNamePart(s: String): String =
        s.replace(Regex("[\\\\/:*?\"<>|]"), "").trim().replace(' ', '_')

    private fun doExport(st: UiState) {
        val has1 = st.table1.rows.isNotEmpty()
        val has2 = st.table2.rows.isNotEmpty()
        val idPart = when {
            has1 && has2 -> "ID1-ID2"
            has2 -> "ID2"
            else -> "ID1"
        }
        val tankTable = if (has1) st.table1 else st.table2
        val liters = tankTable.rows.last().liters.toDouble()
        val litStr = String.format(Locale.US, "%.1f", liters)
        val b = fileNamePart(carBrand)
        val pl = fileNamePart(carPlate)
        val stamp = SimpleDateFormat("dd.MM.yy", Locale.US).format(Date())
        val sb = StringBuilder()
        val all = ArrayList<TableData>()
        if (has1) all.add(st.table1)
        if (has2) all.add(st.table2)
        for (t in all) {
            for (r in t.rows) {
                sb.append(r.raw.toString()).append(' ')
                    .append(String.format(Locale.US, "%.2f", r.liters)).append('\n')
            }
        }
        try {
            val parts = listOfNotNull(
                "${litStr}л",
                b.ifEmpty { null },
                pl.ifEmpty { null },
                idPart,
                stamp
            )
            val name = parts.joinToString("_") + ".csv"
            val f = File(cacheDir, name)
            f.writeText(sb.toString())
            val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", f)
            val intent = Intent(Intent.ACTION_SEND)
            intent.type = "text/csv"
            intent.putExtra(Intent.EXTRA_STREAM, uri)
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            startActivity(Intent.createChooser(intent, L.s("export")))
        } catch (e: Exception) {
            Toast.makeText(this, L.s("dlg_err", e.message ?: ""), Toast.LENGTH_SHORT).show()
        }
    }
}

// ================== График тарировки ==================
class GraphView @JvmOverloads constructor(
    context: Context,
    attrs: android.util.AttributeSet? = null
) : View(context, attrs) {

    private val pGrid = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF2A2A30.toInt(); strokeWidth = 1f; style = Paint.Style.STROKE
    }
    private val pText = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF9E9E9E.toInt(); textSize = 24f
    }
    private val p1 = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF00FFFF.toInt(); strokeWidth = 3f; style = Paint.Style.STROKE
    }
    private val p2 = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFFFEB3B.toInt(); strokeWidth = 3f; style = Paint.Style.STROKE
    }
    private val pDot1 = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF00FFFF.toInt() }
    private val pDot2 = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFEB3B.toInt() }

    var data1: List<TableRow> = emptyList()
    var data2: List<TableRow> = emptyList()

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        canvas.drawColor(0xFF101014.toInt())

        val padL = 56f; val padB = 26f; val padT = 12f; val padR = 12f
        val cw = w - padL - padR
        val ch = h - padT - padB
        if (cw <= 10 || ch <= 10) return

        var maxRaw = 100f
        var maxLit = 1f
        for (r in data1) {
            if (r.raw > maxRaw) maxRaw = r.raw.toFloat()
            if (r.liters > maxLit) maxLit = r.liters
        }
        for (r in data2) {
            if (r.raw > maxRaw) maxRaw = r.raw.toFloat()
            if (r.liters > maxLit) maxLit = r.liters
        }
        maxRaw *= 1.1f
        maxLit *= 1.1f
        if (maxRaw <= 0f) maxRaw = 100f
        if (maxLit <= 0f) maxLit = 1f

        fun fx(v: Int): Float = padL + v / maxRaw * cw
        fun fy(v: Float): Float = padT + (1f - v / maxLit) * ch

        for (i in 0..4) {
            val ly = padT + ch * i / 4f
            canvas.drawLine(padL, ly, w - padR, ly, pGrid)
            val lbl = String.format(Locale.US, "%.1f", maxLit * (4 - i) / 4f)
            canvas.drawText(lbl, 4f, ly + 9f, pText)
        }
        canvas.drawText("0", padL - 4f, h - 6f, pText)
        canvas.drawText(String.format(Locale.US, "%.0f", maxRaw), w - padR - 32f, h - 6f, pText)

        fun drawSeries(rows: List<TableRow>, line: Paint, dot: Paint) {
            if (rows.isEmpty()) return
            val sorted = rows.sortedBy { it.raw }
            if (sorted.size > 1) {
                val path = Path()
                path.moveTo(fx(sorted[0].raw), fy(sorted[0].liters))
                for (i in 1 until sorted.size) {
                    path.lineTo(fx(sorted[i].raw), fy(sorted[i].liters))
                }
                canvas.drawPath(path, line)
            }
            for (r in sorted) {
                canvas.drawCircle(fx(r.raw), fy(r.liters), 4.5f, dot)
            }
        }
        drawSeries(data1, p1, pDot1)
        drawSeries(data2, p2, pDot2)
    }
}
