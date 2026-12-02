package com.hatchtracker.app

import org.junit.Assert.*
import org.junit.Test
import java.time.*
import java.math.BigDecimal

class WorkCalendarTest {
    private val date=LocalDate.parse("2026-12-02")
    private val base=Workspace.seeded().save(CatalogItem("c",CatalogKind.CUSTOMER,"Customer"))
        .save(CatalogItem("m",CatalogKind.METHOD,"SC")).save(CatalogItem("h",CatalogKind.HATCH,"Delta"))
    private fun row(id:String,n:Int=1,day:LocalDate=date)=Hatch(id,day,n,"c",100,"m",mapOf("product-1" to BigDecimal("2.5")),hatchId="h")
    @Test fun correctCalendarCellsForEveryMonthAndLeapYear(){
        for(year in 2024..2028)for(month in 1..12){
            val ym=YearMonth.of(year,month)
            val cells=WorkCalendar.cells(ym)
            assertEquals(0,cells.size%7);assertTrue(cells.size in 28..42)
            assertEquals((1..ym.lengthOfMonth()).map{ym.atDay(it)},cells.filterNotNull())
            assertEquals((ym.atDay(1).dayOfWeek.value-DayOfWeek.SATURDAY.value+7)%7,cells.indexOfFirst{it!=null})
        }
        assertEquals(29,WorkCalendar.cells(YearMonth.of(2024,2)).filterNotNull().size)
        assertEquals(28,WorkCalendar.cells(YearMonth.of(2026,2)).filterNotNull().size)
    }
    @Test fun explicitCompletionNotAutomaticAndChangesReopen(){
        val w=base.save(row("a"))
        val day=WorkCalendar.day(w,emptyList(),date,null)
        assertEquals(WorkDayStatus.RECORDED,day.status)
        val closure=WorkCalendar.close(day,WorkDayMark.COMPLETE,date)
        assertEquals(WorkDayStatus.COMPLETE,WorkCalendar.day(w,emptyList(),date,closure).status)
        assertEquals(WorkDayStatus.RECORDED,WorkCalendar.day(w.save(row("b",2)),emptyList(),date,closure).status)
        assertEquals(WorkDayStatus.RECORDED,WorkCalendar.day(w.save(row("a").copy(notes="edited")),emptyList(),date,closure).status)
        assertEquals(WorkDayStatus.EMPTY,WorkCalendar.day(base,emptyList(),date,closure).status)
        assertEquals(WorkDayStatus.RECORDED,WorkCalendar.day(w,emptyList(),date,null).status)
    }
    @Test fun noWorkNeverOverridesRecordsOrDrafts(){
        val empty=WorkCalendar.day(base,emptyList(),date,null)
        val mark=WorkCalendar.close(empty,WorkDayMark.NO_WORK,date)
        assertEquals(WorkDayStatus.NO_WORK,WorkCalendar.day(base,emptyList(),date,mark).status)
        val w=base.save(row("a"))
        assertEquals(WorkDayStatus.RECORDED,WorkCalendar.day(w,emptyList(),date,mark).status)
        assertThrows(IllegalArgumentException::class.java){WorkCalendar.close(WorkCalendar.day(w,emptyList(),date,null),WorkDayMark.NO_WORK,date)}
        val draft=HatchDraft.start(base,null,date).copy(notes="pending")
        val d=WorkCalendar.day(base,listOf(draft),date,mark)
        assertEquals(WorkDayStatus.DRAFT,d.status)
        assertThrows(IllegalArgumentException::class.java){WorkCalendar.close(d,WorkDayMark.NO_WORK,date)}
        assertThrows(IllegalArgumentException::class.java){WorkCalendar.close(empty,WorkDayMark.COMPLETE,date)}
        assertThrows(IllegalArgumentException::class.java){WorkCalendar.close(empty,WorkDayMark.NO_WORK,date.minusDays(1))}
    }
    @Test fun movedEditDraftAffectsBothDatesButCommittedDraftDoesNot(){
        val record=row("a");val w=base.save(record)
        val draft=HatchDraft.start(w,record,date).copy(day=date.plusDays(1).toString())
        assertEquals(setOf(date,date.plusDays(1)),WorkCalendar.draftDays(w,draft))
        assertEquals(WorkDayStatus.DRAFT,WorkCalendar.day(w,listOf(draft),date,null).status)
        val fresh=HatchDraft.start(w,null,date)
        val saved=w.save(row(fresh.recordId,2))
        assertTrue(WorkCalendar.draftDays(saved,fresh).isEmpty())
    }
    @Test fun reminderModesAndClosedDays(){
        val cfg=DailyReminderConfig(enabled=true)
        assertTrue(WorkCalendar.reminderDue(cfg,date,date,WorkDayStatus.EMPTY))
        assertTrue(WorkCalendar.reminderDue(cfg,date,date,WorkDayStatus.DRAFT))
        assertFalse(WorkCalendar.reminderDue(cfg,date,date,WorkDayStatus.RECORDED))
        val always=cfg.copy(onlyEmpty=false)
        assertTrue(WorkCalendar.reminderDue(always,date,date,WorkDayStatus.RECORDED))
        for(c in listOf(cfg,always)){
            assertFalse(WorkCalendar.reminderDue(c,date,date,WorkDayStatus.COMPLETE))
            assertFalse(WorkCalendar.reminderDue(c,date,date,WorkDayStatus.NO_WORK))
            assertFalse(WorkCalendar.reminderDue(c,date,date,null))
            assertFalse(WorkCalendar.reminderDue(c,date.minusDays(1),date,WorkDayStatus.EMPTY))
        }
    }
    @Test fun calendarMarksNeverChangeWorkspaceOrTotals(){
        val w=base.save(row("a")).save(row("b",2))
        val before=WorkspaceCodec.encode(w,true)
        val day=WorkCalendar.day(w,emptyList(),date,null)
        val closure=WorkCalendar.close(day,WorkDayMark.COMPLETE,date)
        assertEquals(2,WorkCalendar.day(w,emptyList(),date,closure).records.size)
        assertEquals(200L,w.summarize(w.records).birds)
        assertArrayEquals(before,WorkspaceCodec.encode(w,true))
    }
}
