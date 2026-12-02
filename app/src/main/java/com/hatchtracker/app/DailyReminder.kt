package com.hatchtracker.app

import android.Manifest
import android.app.*
import android.content.*
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import java.time.*
import java.util.concurrent.Executors

/** Local, per-device opt-in. No FCM, account or network dependency. */
internal object DailyReminder {
    const val CHANNEL="ht_daily_work_reminder"
    const val OPEN="com.hatchtracker.app.OPEN_DAILY_WORK"
    const val ALARM="com.hatchtracker.app.DAILY_WORK_ALARM"
    const val SNOOZE="com.hatchtracker.app.DAILY_WORK_SNOOZE"
    const val DONE="com.hatchtracker.app.DAILY_WORK_DONE"
    const val NO_WORK="com.hatchtracker.app.DAILY_WORK_NO_WORK"
    private const val ID=7716
    private const val TEST_ID=7717
    private const val FLAGS=PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    private fun prefs(c:Context)=c.getSharedPreferences("daily-work-reminder",Context.MODE_PRIVATE)
    private fun manager(c:Context)=c.getSystemService(NotificationManager::class.java)
    private fun alarm(c:Context)=c.getSystemService(AlarmManager::class.java)
    fun read(c:Context):DailyReminderConfig=with(prefs(c)){
        DailyReminderConfig(getBoolean("enabled",false),getInt("minute",1200).coerceIn(0,1439),getInt("days",127).coerceIn(1,127),getBoolean("onlyEmpty",true),getInt("snooze",60).takeIf{it in listOf(15,30,60,120)}?:60)
    }
    fun offered(c:Context)=prefs(c).getBoolean("offered",false)
    fun markOffered(c:Context){prefs(c).edit().putBoolean("offered",true).apply()}
    fun channel(c:Context){
        val ar=LocalStore(c).read().arabic
        manager(c).createNotificationChannel(NotificationChannel(CHANNEL,if(ar)"تذكير العمل اليومي" else "Daily work reminder",NotificationManager.IMPORTANCE_DEFAULT))
    }
    fun allowed(c:Context):Boolean=NotificationManagerCompat.from(c).areNotificationsEnabled()&&
        (Build.VERSION.SDK_INT<33||ContextCompat.checkSelfPermission(c,Manifest.permission.POST_NOTIFICATIONS)==PackageManager.PERMISSION_GRANTED)&&
        manager(c).getNotificationChannel(CHANNEL)?.importance!=NotificationManager.IMPORTANCE_NONE
    private fun pending(c:Context,action:String,request:Int,day:String="",whenMs:Long=0,token:Long=0)=
        PendingIntent.getBroadcast(c,request,Intent(c,DailyReminderReceiver::class.java).setAction(action)
            .putExtra("day",day).putExtra("when",whenMs).putExtra("token",token),FLAGS)
    private fun cancelAlarm(c:Context,request:Int){val p=PendingIntent.getBroadcast(c,request,Intent(c,DailyReminderReceiver::class.java).setAction(ALARM),PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE);if(p!=null){alarm(c).cancel(p);p.cancel()}}
    private fun cancel(c:Context){cancelAlarm(c,1);cancelAlarm(c,2);manager(c).cancel(ID);manager(c).cancel(TEST_ID);prefs(c).edit().remove("next").remove("snoozeAt").remove("noticeToken").commit()}
    @Synchronized fun save(c:Context,v:DailyReminderConfig){
        val old=read(c)
        check(prefs(c).edit().putBoolean("enabled",v.enabled).putInt("minute",v.minute).putInt("days",v.days)
            .putBoolean("onlyEmpty",v.onlyEmpty).putInt("snooze",v.snoozeMinutes).putBoolean("offered",true).commit())
        if(old!=v){cancel(c);refresh(c,true)}
    }
    fun nextDisplay(c:Context):Long=prefs(c).getLong("next",0L)
    private fun workDay(c:Context,day:LocalDate):WorkDay {
        val w=WorkspaceStore(c).read()
        return WorkCalendar.day(w,HatchDraftStore(c).list(),day,WorkCalendarStore(c).read(day))
    }
    @Synchronized fun setDayMark(c:Context,day:LocalDate,mark:WorkDayMark?){
        val closure=mark?.let{WorkCalendar.close(workDay(c,day),it,LocalDate.now())}
        WorkCalendarStore(c).save(day,closure)
        if(day==LocalDate.now()){
            val p=prefs(c)
            p.edit().remove("completed").commit()
            if(mark!=null){
                cancelAlarm(c,2);manager(c).cancel(ID)
                p.edit().remove("snoozeAt").remove("noticeToken").commit()
            }
            refresh(c,true)
        }
    }
    @Synchronized fun refresh(c:Context,force:Boolean=false){
        val cfg=read(c)
        if(!cfg.enabled){cancel(c);return}
        channel(c)
        val p=prefs(c);val now=ZonedDateTime.now()
        val current=p.getLong("next",0L)
        if(force||current==0L){
            cancelAlarm(c,1)
            val next=DailyReminderPlan.next(cfg,now,p.getString("handled","").orEmpty())
            p.edit().putLong("next",next?.toInstant()?.toEpochMilli()?:0).commit()
            if(next!=null){val ms=next.toInstant().toEpochMilli();alarm(c).setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,ms,pending(c,ALARM,1,next.toLocalDate().toString(),ms))}
        }
        if(force){
            val ms=p.getLong("snoozeAt",0)
            val target=Instant.ofEpochMilli(ms).atZone(now.zone)
            cancelAlarm(c,2)
            if(ms>now.toInstant().toEpochMilli()&&target.toLocalDate()==now.toLocalDate()&&p.getString("completed","")!=now.toLocalDate().toString()&&runCatching{!workDay(c,now.toLocalDate()).closed}.getOrDefault(false)){
                alarm(c).setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,ms,pending(c,ALARM,2,target.toLocalDate().toString(),ms,2))
            }else p.edit().remove("snoozeAt").commit()
        }
    }
    @Synchronized fun alarmFired(c:Context,i:Intent){
        val p=prefs(c);val cfg=read(c);val snoozed=i.getLongExtra("token",0)==2L
        val key=if(snoozed)"snoozeAt" else "next"
        val expected=p.getLong(key,0);val due=i.getLongExtra("when",-1)
        if(expected==0L||expected!=due||!cfg.enabled)return
        val day=runCatching{LocalDate.parse(i.getStringExtra("day"))}.getOrNull()
        val now=LocalDate.now()
        p.edit().remove(key).apply{if(!snoozed&&day==now)putString("handled",now.toString())}.commit()
        if(!snoozed)refresh(c)
        if(day==null||day!=now||!allowed(c))return
        val state=runCatching{workDay(c,now)}.getOrNull()
        if(p.getString("completed","")!=now.toString()&&WorkCalendar.reminderDue(cfg,day,now,state?.status))post(c,false,state)
    }
    @Synchronized fun action(c:Context,i:Intent){
        val p=prefs(c);val today=LocalDate.now().toString()
        if(!read(c).enabled||i.getStringExtra("day")!=today||i.getLongExtra("token",-1)!=p.getLong("noticeToken",0))return
        if(i.action==DONE||i.action==NO_WORK){
            runCatching{setDayMark(c,LocalDate.now(),if(i.action==DONE)WorkDayMark.COMPLETE else WorkDayMark.NO_WORK)}
            return
        }
        manager(c).cancel(ID);p.edit().remove("noticeToken").commit()
        if(i.action==SNOOZE){
            val next=DailyReminderPlan.snooze(ZonedDateTime.now(),read(c).snoozeMinutes)
            if(next!=null){
                val ms=next.toInstant().toEpochMilli()
                p.edit().putLong("snoozeAt",ms).commit()
                alarm(c).setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,ms,pending(c,ALARM,2,today,ms,2))
            }
        }
    }
    @Synchronized fun post(c:Context,test:Boolean,state:WorkDay?=null):Boolean{
        channel(c);if(!allowed(c))return false
        val ar=LocalStore(c).read().arabic
        fun tr(a:String,b:String)=if(ar)a else b
        val day=LocalDate.now().toString();val token=System.currentTimeMillis()
        val route=PendingIntent.getActivity(c,if(test)12 else 11,Intent(c,MainActivity::class.java).setAction(OPEN).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),FLAGS)
        val body=if(test)tr("إشعار تجريبي للتذكير اليومي.","Daily reminder test notification.") else tr("لا تنسَ تسجيل بيانات عمل اليوم.","Don't forget to record today's work.")
        val n=NotificationCompat.Builder(c,CHANNEL).setSmallIcon(R.drawable.ht_notification)
            .setContentTitle(tr("تذكير بتسجيل العمل اليومي","Daily work reminder")).setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body)).setAutoCancel(true).setContentIntent(route)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE).setCategory(NotificationCompat.CATEGORY_REMINDER)
        if(!test){
            pToken(c,token)
            n.addAction(0,tr("تسجيل الآن","Record now"),route)
                .addAction(0,tr("تذكيري لاحقًا","Remind later"),pending(c,SNOOZE,3,day,token=token))
            if(state!=null&&state.drafts.isEmpty()){
                if(state.records.isEmpty())n.addAction(0,tr("لا يوجد عمل اليوم","No work today"),pending(c,NO_WORK,4,day,token=token))
                else n.addAction(0,tr("تم تسجيل العمل","Work recorded"),pending(c,DONE,5,day,token=token))
            }
        }
        return try{manager(c).notify(if(test)TEST_ID else ID,n.build());true}catch(_:SecurityException){false}
    }
    private fun pToken(c:Context,token:Long){prefs(c).edit().putLong("noticeToken",token).commit()}
    @Synchronized fun finishToday(c:Context){setDayMark(c,LocalDate.now(),WorkDayMark.COMPLETE)}
}
class DailyReminderReceiver:BroadcastReceiver(){
    companion object {private val executor=Executors.newSingleThreadExecutor()}
    override fun onReceive(context:Context,intent:Intent){
        val pending=goAsync();val c=context.applicationContext
        executor.execute{try{
            when(intent.action){
                DailyReminder.ALARM->DailyReminder.alarmFired(c,intent)
                DailyReminder.SNOOZE,DailyReminder.DONE,DailyReminder.NO_WORK->DailyReminder.action(c,intent)
                Intent.ACTION_BOOT_COMPLETED,Intent.ACTION_MY_PACKAGE_REPLACED,Intent.ACTION_TIME_CHANGED,Intent.ACTION_TIMEZONE_CHANGED->DailyReminder.refresh(c,true)
            }
        }finally{pending.finish()}}
    }
}
