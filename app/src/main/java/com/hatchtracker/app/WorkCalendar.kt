package com.hatchtracker.app

import java.time.LocalDate
import java.time.YearMonth
import java.time.DayOfWeek
import java.security.MessageDigest

internal enum class WorkDayStatus { EMPTY, RECORDED, DRAFT, COMPLETE, NO_WORK }
internal enum class WorkDayMark { COMPLETE, NO_WORK }
internal data class DayClosure(val mark:WorkDayMark,val signature:String)
internal data class WorkDay(val day:LocalDate,val records:List<Hatch>,val drafts:List<HatchDraft>,val status:WorkDayStatus){
    val closed get()=status==WorkDayStatus.COMPLETE||status==WorkDayStatus.NO_WORK
}
internal object WorkCalendar {
    fun cells(month:YearMonth,firstDay:DayOfWeek=DayOfWeek.SATURDAY):List<LocalDate?>{
        val start=month.atDay(1)
        val offset=(start.dayOfWeek.value-firstDay.value+7)%7
        val count=((offset+month.lengthOfMonth()+6)/7)*7
        return List(count){i->(i-offset+1).takeIf{it in 1..month.lengthOfMonth()}?.let{month.atDay(it)}}
    }
    fun signature(records:List<Hatch>):String{
        val hash=MessageDigest.getInstance("SHA-256")
        records.sortedBy{it.id}.forEach{hash.update(HatchDraft.fingerprint(it).toByteArray(Charsets.UTF_8))}
        return hash.digest().joinToString(""){"%02x".format(it)}
    }
    fun draftDays(w:Workspace,draft:HatchDraft):Set<LocalDate> =
        if(draft.committed(w))emptySet() else listOfNotNull(
            runCatching{LocalDate.parse(draft.day)}.getOrNull(),
            draft.editId?.let{id->w.records.firstOrNull{it.id==id}?.day}
        ).toSet()
    fun day(w:Workspace,drafts:List<HatchDraft>,day:LocalDate,closure:DayClosure?):WorkDay{
        val rows=w.records.filter{it.day==day}.sortedBy{it.number}
        val pending=drafts.filter{day in draftDays(w,it)}
        val valid=pending.isEmpty()&&closure?.signature==signature(rows)
        val status=when{
            pending.isNotEmpty()->WorkDayStatus.DRAFT
            valid&&closure?.mark==WorkDayMark.COMPLETE&&rows.isNotEmpty()->WorkDayStatus.COMPLETE
            valid&&closure?.mark==WorkDayMark.NO_WORK&&rows.isEmpty()->WorkDayStatus.NO_WORK
            rows.isNotEmpty()->WorkDayStatus.RECORDED
            else->WorkDayStatus.EMPTY
        }
        return WorkDay(day,rows,pending,status)
    }
    fun close(day:WorkDay,mark:WorkDayMark,today:LocalDate):DayClosure{
        require(!day.day.isAfter(today)){"Cannot close a future day"}
        require(day.drafts.isEmpty()){"Finish or discard drafts first"}
        require(if(mark==WorkDayMark.COMPLETE)day.records.isNotEmpty() else day.records.isEmpty()){"Work status conflicts with records"}
        return DayClosure(mark,signature(day.records))
    }
    /** A smart reminder is suppressed only when the user has closed a valid day.
     * The always mode also respects explicit completion/no-work. Unknown local state is fail-safe. */
    fun reminderDue(config:DailyReminderConfig,scheduled:LocalDate,today:LocalDate,status:WorkDayStatus?):Boolean=
        config.enabled&&scheduled==today&&DailyReminderPlan.selected(config,today)&&status!=null&&status!=WorkDayStatus.COMPLETE&&status!=WorkDayStatus.NO_WORK&&(!config.onlyEmpty||status==WorkDayStatus.EMPTY||status==WorkDayStatus.DRAFT)
}
