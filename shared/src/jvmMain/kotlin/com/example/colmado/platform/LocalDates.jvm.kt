package com.example.colmado.platform

actual fun localDayStart(epochMillis: Long, offsetDays: Int): Long = java.util.Calendar.getInstance().run {
    timeInMillis = epochMillis
    set(java.util.Calendar.HOUR_OF_DAY, 0); set(java.util.Calendar.MINUTE, 0); set(java.util.Calendar.SECOND, 0); set(java.util.Calendar.MILLISECOND, 0)
    add(java.util.Calendar.DAY_OF_MONTH, offsetDays)
    timeInMillis
}

actual fun localMonthStart(epochMillis: Long, offsetMonths: Int): Long = java.util.Calendar.getInstance().run {
    timeInMillis = localDayStart(epochMillis, 0)
    set(java.util.Calendar.DAY_OF_MONTH, 1)
    add(java.util.Calendar.MONTH, offsetMonths)
    timeInMillis
}
