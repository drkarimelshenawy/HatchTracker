package com.hatchtracker.app
import org.junit.Test
import org.junit.Assert.*
import java.time.*
class DailyReminderPlanTest{
    private val now=ZonedDateTime.parse("2026-12-02T17:00:00+02:00[Africa/Cairo]")
    private val c=DailyReminderConfig(enabled=true)
    @Test fun disabledHasNoSchedule(){assertNull(DailyReminderPlan.next(c.copy(enabled=false),now,""))}
    @Test fun dailyTimeAndHandledDate(){assertEquals(20,DailyReminderPlan.next(c,now,"")!!.hour);assertEquals(now.toLocalDate().plusDays(1),DailyReminderPlan.next(c,now,now.toLocalDate().toString())!!.toLocalDate())}
    @Test fun onlySelectedWeekdays(){val friday=1 shl 4;assertEquals(DayOfWeek.FRIDAY,DailyReminderPlan.next(c.copy(days=friday),now,"")!!.dayOfWeek)}
    @Test fun snoozeDoesNotCrossMidnight(){assertEquals(now.plusMinutes(30),DailyReminderPlan.snooze(now,30));assertNull(DailyReminderPlan.snooze(now.withHour(23).withMinute(45),30))}
    @Test fun smartAndAlways(){val d=now.toLocalDate();assertTrue(DailyReminderPlan.shouldNotify(c,d,d,"",false));assertFalse(DailyReminderPlan.shouldNotify(c,d,d,"",true));assertFalse(DailyReminderPlan.shouldNotify(c,d,d,"",null));assertTrue(DailyReminderPlan.shouldNotify(c.copy(onlyEmpty=false),d,d,"",true));assertFalse(DailyReminderPlan.shouldNotify(c,d,d,d.toString(),false));assertFalse(DailyReminderPlan.shouldNotify(c,d.minusDays(1),d,"",false))}
    @Test fun zoneAndDst(){val before=ZonedDateTime.parse("2027-03-28T00:30:00+01:00[Europe/Berlin]");val next=DailyReminderPlan.next(c.copy(minute=150),before,"")!!;assertEquals(3,next.hour);assertEquals(30,next.minute)}
}
