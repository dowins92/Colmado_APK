package com.example.colmado.platform

/** Inicio (00:00, hora local) del día de [epochMillis], desplazado [offsetDays] días. */
expect fun localDayStart(epochMillis: Long, offsetDays: Int = 0): Long

/** Inicio (día 1, 00:00, hora local) del mes de [epochMillis], desplazado [offsetMonths] meses. */
expect fun localMonthStart(epochMillis: Long, offsetMonths: Int = 0): Long
