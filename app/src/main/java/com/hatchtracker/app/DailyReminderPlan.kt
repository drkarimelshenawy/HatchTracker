package com.hatchtracker.app

import java.time.*

internal data class DailyReminderConfig(
    val enabled:Boolean=false,val minute:Int=20*60,val days:Int=127,
    val onlyEmpty:Boolean=true,val snoozeMinutes:Int=60
){
    init{require(minute in 0..1439&&days in 1..127&&snoozeMinutes in listOf(15,30,60,120))}
}
internal object DailyReminderPlan {
    fun selected(c:DailyReminderConfig,day:LocalDate)=c.days and (1 shl (day.dayOfWeek.value-1))!=0
    fun next(c:DailyReminderConfig,now:ZonedDateTime,handled:String):ZonedDateTime?{
        if(!c.enabled)return null
        return (0..7).asSequence().map{now.toLocalDate().plusDays(it.toLong())}
            .filter{selected(c,it)&&it.toString()!=handled}
            .map{it.atTime(c.minute/60,c.minute%60).atZone(now.zone)}
            .firstOrNull{it.isAfter(now)}
    }
    fun snooze(now:ZonedDateTime,minutes:Int):ZonedDateTime?=now.plusMinutes(minutes.toLong()).takeIf{it.toLocalDate()==now.toLocalDate()}
    fun shouldNotify(c:DailyReminderConfig,scheduledDay:LocalDate,today:LocalDate,completed:String,hasRecords:Boolean?):Boolean =
        c.enabled&&scheduledDay==today&&selected(c,today)&&completed!=today.toString()&&(!c.onlyEmpty||hasRecords==false)
}
