package com.example.tankstation.bt

import com.example.tankstation.model.Telemetry
import com.example.tankstation.model.TableRow

object Protocol {

    fun parseStatus(line: String, prev: Telemetry): Telemetry? {
        if (!line.startsWith("ST,")) return null
        val parts = line.removePrefix("ST,").split(',')
        if (parts.isEmpty()) return null

        var t = prev.copy(state = parts[0])
        for (p in parts.drop(1)) {
            val eq = p.indexOf('=')
            if (eq < 0) continue
            val key = p.substring(0, eq)
            val value = p.substring(eq + 1)
            when (key) {
                "cur"   -> t = t.copy(cur = value.toFloatOrNull() ?: t.cur)
                "dose"  -> t = t.copy(dose = value.toFloatOrNull() ?: t.dose)
                "total" -> t = t.copy(total = value.toFloatOrNull() ?: t.total)
                "D1"    -> t = t.copy(d1 = if (value == "65535") null else value.toIntOrNull())
                "D2"    -> t = t.copy(d2 = if (value == "65535") null else value.toIntOrNull())
                "V"     -> t = t.copy(volume = if (value == "-" || value.isEmpty()) null
                                          else value.toFloatOrNull())
                "tbl"   -> t = t.copy(tblCount = value.toIntOrNull() ?: t.tblCount)
            }
        }
        return t
    }

    fun isTableStart(line: String) = line.startsWith("TABL_")
    fun isTableEnd(line: String) = line == "END_TABLE"

    fun parseTableRow(line: String): TableRow? {
        val parts = line.trim().split(Regex("\\s+"))
        if (parts.size < 2) return null
        val raw = parts[0].toIntOrNull() ?: return null
        val lit = parts[1].replace(',', '.').toFloatOrNull() ?: return null
        return TableRow(raw, lit)
    }
}
