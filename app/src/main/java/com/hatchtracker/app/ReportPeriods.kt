package com.hatchtracker.app
import java.time.LocalDate
import java.time.DayOfWeek
object ReportPeriods {
    fun previous(today:LocalDate,period:String):Pair<LocalDate,LocalDate> = when(period){
        "day" -> today.minusDays(2).let{it to it}
        "week" -> today.with(DayOfWeek.MONDAY).let{it.minusWeeks(1) to it.minusDays(1)}
        "month" -> today.withDayOfMonth(1).let{it.minusMonths(1) to it.minusDays(1)}
        "year" -> today.withDayOfYear(1).let{it.minusYears(1) to it.minusDays(1)}
        else -> throw IllegalArgumentException("Unknown period")
    }
}
