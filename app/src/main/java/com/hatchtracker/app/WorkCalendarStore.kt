package com.hatchtracker.app

import android.content.Context
import android.content.SharedPreferences
import java.time.LocalDate

/** Local calendar annotations, not work records, not included in cloud/backup or totals. */
internal class WorkCalendarStore(context:Context){
    private val prefs=context.getSharedPreferences("work-calendar-v1",Context.MODE_PRIVATE)
    fun read(day:LocalDate):DayClosure?=prefs.getString(day.toString(),null)?.let{raw->
        val parts=raw.split(":",limit=2)
        require(parts.size==2&&parts[1].matches(Regex("[0-9a-f]{64}"))){"Invalid calendar marker"}
        DayClosure(WorkDayMark.valueOf(parts[0]),parts[1])
    }
    fun save(day:LocalDate,closure:DayClosure?){
        val edit=prefs.edit()
        if(closure==null)edit.remove(day.toString()) else edit.putString(day.toString(),closure.mark.name+":"+closure.signature)
        check(edit.commit()){"Calendar status write failed"}
    }
    fun observe(change:()->Unit):()->Unit{
        val listener=SharedPreferences.OnSharedPreferenceChangeListener{_,_->change()}
        prefs.registerOnSharedPreferenceChangeListener(listener)
        return {prefs.unregisterOnSharedPreferenceChangeListener(listener)}
    }
}
