package com.example.tankstation

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.tankstation.bt.BtService
import com.example.tankstation.model.UiState
import kotlinx.coroutines.launch

// Цвета как на TFT станции
val C_BG = Color(0xFF000000)
val C_FG = Color(0xFFFFFFFF)
val C_ACCENT = Color(0xFF00FFFF)
val C_WARN = Color(0xFFFFD600)
val C_ALARM = Color(0xFFFF1744)
val C_OK = Color(0xFF00E676)
val C_DIM = Color(0xFF9E9E9E)
val C_GRID = Color(0xFF39E7C0)
val C_PANEL = Color(0xFF101014)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val bt = BtService(this)
        setContent { StationScreen(bt) }
    }
}

fun statusColor(mode: String): Color = when {
    mode.startsWith("ALARM") -> C_ALARM
    mode == "RUN_FAST" || mode == "RUN_SLOW" -> C_OK
    mode.startsWith("PAUSE") || mode == "CAL_PAUSE" -> C_WARN
    else -> C_FG
}

fun statusName(mode: String): String = when (mode) {
    "IDLE" -> "IDLE"
    "RUN_FAST" -> "БЫСТРО"
    "RUN_SLOW" -> "МЕДЛЕННО"
    "COAST" -> "СЛИВ"
    "PAUSE_TIMER" -> "ПАУЗА"
    "PAUSED_DOSE" -> "ПАУЗА ДОЗЫ"
    "PAUSED_TIMER" -> "ПАУЗА ОТСЧ."
    "TOPUP" -> "ДОЛИВ"
    "POUR" -> "ПРОЛИВ"
    "CALIB" -> "КАЛИБРОВКА"
    "CAL_PAUSE" -> "КАЛ. ПАУЗА"
    "CALIB_DUT" -> "КАЛ. ДУТ"
    "PURGE", "PURGE_WAIT" -> "ПРОДУВКА"
    "WAIT_POINT" -> "ОЖИД. ТОЧКИ"
    "ALARM_DOSE" -> "АВАРИЯ!"
    "ALARM_CAL" -> "АВАРИЯ КАЛ."
    else -> mode
}

@Composable
fun StationScreen(bt: BtService) {
    val state by bt.state.collectAsState()
    val scope = rememberCoroutineScope()
    var showLog by remember { mutableStateOf(false) }
    var showDevices by remember { mutableStateOf(false) }

    Surface(color = C_BG, modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(6.dp)
        ) {
            // ===== Шапка: соединение =====
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    if (state.btConnected) "● ${state.btDeviceName}"
                    else if (state.reconnecting) "Переподключение..."
                    else "Не подключено",
                    color = if (state.btConnected) C_OK else C_DIM,
                    fontSize = 13.sp,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    if (state.btConnected) "ОТКЛЮЧИТЬ" else "ПОДКЛЮЧИТЬ",
                    color = C_ACCENT,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .clickable {
                            if (state.btConnected) bt.disconnect()
                            else showDevices = true
                        }
                        .padding(6.dp)
                )
                Text(
                    "ЛОГ",
                    color = C_DIM,
                    fontSize = 14.sp,
                    modifier = Modifier
                        .clickable { showLog = !showLog }
                        .padding(6.dp)
                )
            }

            state.lastError?.let {
                Text(it, color = C_ALARM, fontSize = 12.sp)
            }

            if (showLog) {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(120.dp)
                        .background(C_PANEL, RoundedCornerShape(8.dp))
                        .padding(6.dp)
                ) {
                    items(state.log.size) { i ->
                        Text(state.log[i], color = C_DIM, fontSize = 11.sp,
                             fontFamily = FontFamily.Monospace)
                    }
                }
                Spacer(Modifier.height(4.dp))
            } else {
                // ===== Зеркало экрана станции =====
                TftMirror(state, Modifier.weight(1f))
            }

            // ===== Пульт кнопок (как на станции) =====
            ControlPanel(
                on = { bt.send(it) },
                enabled = state.btConnected
            )
        }
    }

    if (showDevices) {
        val devices = remember { bt.pairedDevices() }
        AlertDialog(
            onDismissRequest = { showDevices = false },
            title = { Text("Выберите модуль", color = C_FG) },
            text = {
                Column {
                    if (devices.isEmpty()) Text("Пусто. Подождите скан или сопрягите модуль.", color = C_DIM)
                    devices.forEach { d ->
                        val name = try { d.name } catch (_: SecurityException) { "?" }
                        val addr = try { d.address } catch (_: SecurityException) { "?" }
                        Text(
                            "$name  [$addr]",
                            color = C_ACCENT,
                            fontSize = 16.sp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    showDevices = false
                                    bt.connect(d)
                                }
                                .padding(10.dp)
                        )
                    }
                }
            },
            confirmButton = {
                Text("Закрыть", color = C_ACCENT,
                     modifier = Modifier.clickable { showDevices = false }.padding(6.dp))
            },
            containerColor = C_PANEL
        )
    }
}

// ===== Экран-зеркало TFT =====
@Composable
fun TftMirror(state: UiState, modifier: Modifier) {
    val t = state.telemetry
    Column(modifier = modifier.fillMaxWidth()) {
        // Строка режима — цветом как на станции
        Text(
            "Режим: ${statusName(t.mode)}",
            color = statusColor(t.mode),
            fontSize = 26.sp,
            fontWeight = FontWeight.Bold
        )

        Row(modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.weight(1f)) {
                DataLine("Тек. доза", t.cur)
                DataLine("Посл. доза", t.dose)
                DataLine("Сумма", t.total)
            }
            Column(Modifier.weight(1f)) {
                DataLine("ДУТ1", t.dut1)
                DataLine("ДУТ2", t.dut2)
                DataLine("Точек", t.tbl)
            }
        }

        Text(
            "V = ${t.v} л",
            color = C_ACCENT,
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold
        )

        Spacer(Modifier.height(4.dp))

        // Таблицы тарировки — как на TFT
        val list = remember(state.table1, state.table2) {
            buildList {
                if (state.table1.rows.isNotEmpty()) add(state.table1)
                if (state.table2.rows.isNotEmpty()) add(state.table2)
            }
        }
        if (list.isEmpty()) {
            Text("Таблицы тарировки пусты", color = C_DIM, fontSize = 13.sp)
        } else {
            LazyColumn(
                state = rememberLazyListState(),
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .background(C_PANEL, RoundedCornerShape(8.dp))
                    .padding(4.dp)
            ) {
                list.forEach { table ->
                    item {
                        Text(table.title, color = C_GRID,
                             fontSize = 14.sp, fontWeight = FontWeight.Bold,
                             modifier = Modifier.padding(vertical = 2.dp))
                    }
                    items(table.rows.size) { i ->
                        val r = table.rows[i]
                        Text(
                            String.format("%6d  %8.2f л", r.raw, r.lit),
                            color = C_FG,
                            fontSize = 14.sp,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun DataLine(label: String, value: String) {
    Row {
        Text("$label: ", color = C_DIM, fontSize = 15.sp)
        Text(value, color = C_FG, fontSize = 15.sp, fontWeight = FontWeight.Bold)
    }
}

// ===== Пульт: СТОП сверху красная, СТАРТ снизу зелёная,
// МОДА посередине синяя, стрелка вправо сверху справа,
// стрелка влево снизу слева =====
@Composable
fun ControlPanel(on: (String) -> Unit, enabled: Boolean) {
    val alpha = if (enabled) 1f else 0.4f

    @Composable
    fun Btn(text: String, cmd: String, color: Color, modifier: Modifier, fontSize: Int = 20) {
        Box(
            modifier = modifier
                .alpha(alpha)
                .height(56.dp)
                .background(color.copy(alpha = 0.25f), RoundedCornerShape(12.dp))
                .border(2.dp, color, RoundedCornerShape(12.dp))
                .clickable(enabled = enabled) { on(cmd) },
            contentAlignment = Alignment.Center
        ) {
            Text(text, color = color, fontSize = fontSize.sp, fontWeight = FontWeight.Bold)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Spacer(Modifier.weight(1f))
            Btn("СТОП", "STOP", C_ALARM, Modifier.weight(2f))
            Spacer(Modifier.width(6.dp))
            Btn("→", "UP", C_ACCENT, Modifier.weight(1f), fontSize = 24)
        }
        Row(modifier = Modifier.fillMaxWidth()) {
            Spacer(Modifier.weight(1f))
            Btn("МОДА", "MODE", Color(0xFF2979FF), Modifier.weight(2f), fontSize = 18)
            Spacer(Modifier.weight(1f))
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Btn("←", "DOWN", C_ACCENT, Modifier.weight(1f), fontSize = 24)
            Spacer(Modifier.width(6.dp))
            Btn("СТАРТ", "START", C_OK, Modifier.weight(2f))
            Spacer(Modifier.weight(1f))
        }
    }
}
