package com.hatchtracker.app
import org.junit.Test
import org.junit.Assert.*
import java.time.LocalDate
class ReportPeriodsTest {
    @Test fun previousMonthAcrossYear(){assertEquals(LocalDate.parse("2025-12-01") to LocalDate.parse("2025-12-31"),ReportPeriods.previous(LocalDate.parse("2026-01-01"),"month"))}
    @Test fun leapYear(){assertEquals(LocalDate.parse("2024-02-01") to LocalDate.parse("2024-02-29"),ReportPeriods.previous(LocalDate.parse("2024-03-01"),"month"))}
    @Test fun previousWeek(){assertEquals(LocalDate.parse("2026-11-23") to LocalDate.parse("2026-11-29"),ReportPeriods.previous(LocalDate.parse("2026-12-01"),"week"))}
}
