package com.example.tankstation.model

data class Telemetry(
    val state: String = "IDLE",
    val cur: Float = 0f,
    val dose: Float = 0f,
    val total: Float = 0f,
    val d1: Int? = null,
    val d2: Int? = null,
    val volume: Float? = null,
    val tblCount: Int = 0,
)

data class TableRow(val raw: Int, val liters: Float)

data class TableData(
    val title: String = "",
    val rows: List<TableRow> = emptyList(),
)

data class UiState(
    val btConnected: Boolean = false,
    val btDeviceName: String = "",
    val reconnecting: Boolean = false,
    val telemetry: Telemetry = Telemetry(),
    val table1: TableData = TableData(),
    val table2: TableData = TableData(),
    val lastError: String? = null,
    val log: List<String> = emptyList(),
)
