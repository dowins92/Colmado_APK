package com.example.colmado.platform

// Sin zona horaria local en esta plataforma todavía: se usan días UTC.
private const val DAY = 86_400_000L

actual fun localDayStart(epochMillis: Long, offsetDays: Int): Long = (epochMillis / DAY + offsetDays) * DAY

actual fun localMonthStart(epochMillis: Long, offsetMonths: Int): Long = localDayStart(epochMillis, offsetMonths * 30)
