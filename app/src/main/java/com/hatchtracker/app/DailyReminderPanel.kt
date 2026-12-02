package com.hatchtracker.app

import android.Manifest
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import java.time.*
import java.time.format.DateTimeFormatter
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable internal fun DailyReminderPanel(ar:Boolean,compact:Boolean=false,foreground:Boolean=true){
    val c=LocalContext.current
    fun tr(a:String,b:String)=if(ar)a else b
    var cfg by remember{mutableStateOf(DailyReminder.read(c))}
    var allowed by remember{mutableStateOf(DailyReminder.allowed(c))}
    var next by remember{mutableLongStateOf(DailyReminder.nextDisplay(c))}
    var feedback by remember{mutableStateOf("")}
    var chooseTime by remember{mutableStateOf(false)}
    fun reload(){cfg=DailyReminder.read(c);allowed=DailyReminder.allowed(c);next=DailyReminder.nextDisplay(c)}
    LaunchedEffect(foreground,ar){if(foreground){DailyReminder.refresh(c);reload()}}
    val permission=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()){granted->
        reload()
        if(!granted)feedback=tr("اسمح بالإشعارات من إعدادات Android ليصلك التذكير.","Allow notifications in Android settings to receive reminders.")
    }
    fun requestPermission(){
        DailyReminder.channel(c)
        if(Build.VERSION.SDK_INT>=33&&androidx.core.content.ContextCompat.checkSelfPermission(c,Manifest.permission.POST_NOTIFICATIONS)!=android.content.pm.PackageManager.PERMISSION_GRANTED)
            permission.launch(Manifest.permission.POST_NOTIFICATIONS)
        else if(!DailyReminder.allowed(c)){
            runCatching{c.startActivity(Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE,c.packageName).putExtra(Settings.EXTRA_CHANNEL_ID,DailyReminder.CHANNEL))}
        }
    }
    fun save(value:DailyReminderConfig){
        try{DailyReminder.save(c,value);reload();feedback=""}
        catch(_:Exception){feedback=tr("تعذر حفظ إعدادات التذكير.","Could not save reminder settings.")}
    }
    val locale=Locale.forLanguageTag(if(ar)"ar-EG" else "en-US")
    fun timeLabel(m:Int)=LocalTime.of(m/60,m%60).format(DateTimeFormatter.ofPattern("h:mm a",locale))
    FormGroup(tr("تذكير تسجيل العمل اليومي","Daily work reminder")){
        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){
            Column(Modifier.weight(1f)){
                Text(tr("التذكير اليومي","Daily reminder"),style=MaterialTheme.typography.titleSmall)
                Text(tr("إشعار من التطبيق على الهاتف، بدون إنترنت.","Local phone notification, no internet required."),style=MaterialTheme.typography.bodySmall)
            }
            Switch(checked=cfg.enabled,onCheckedChange={v->save(cfg.copy(enabled=v));if(v)requestPermission()})
        }
        if(cfg.enabled){
            HatchDivider()
            OutlinedButton(onClick={chooseTime=true},modifier=Modifier.fillMaxWidth()){Text(tr("موعد التذكير: ","Reminder time: ")+timeLabel(cfg.minute))}
            if(chooseTime){
                val state=rememberTimePickerState(initialHour=cfg.minute/60,initialMinute=cfg.minute%60,is24Hour=android.text.format.DateFormat.is24HourFormat(c))
                AlertDialog(onDismissRequest={chooseTime=false},title={Text(tr("موعد التذكير","Reminder time"))},text={Box(Modifier.fillMaxWidth(),contentAlignment=Alignment.Center){TimeInput(state)}},
                    confirmButton={TextButton(onClick={save(cfg.copy(minute=state.hour*60+state.minute));chooseTime=false}){Text(tr("حفظ","Save"))}},
                    dismissButton={TextButton(onClick={chooseTime=false}){Text(tr("إلغاء","Cancel"))}})
            }
            if(!compact){
                Text(tr("أيام التذكير","Reminder days"),style=MaterialTheme.typography.titleSmall)
                val labels=if(ar)listOf("س","ح","ن","ث","ر","خ","ج") else listOf("Sat","Sun","Mon","Tue","Wed","Thu","Fri")
                val bits=listOf(5,6,0,1,2,3,4)
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(4.dp)){
                    labels.forEachIndexed{i,label->val bit=1 shl bits[i];val selected=cfg.days and bit!=0
                        FilterChip(selected=selected,onClick={val days=cfg.days xor bit;if(days!=0)save(cfg.copy(days=days))},label={Text(label)})
                    }
                }
                Text(tr("متى يصلك التذكير؟","When to remind"),style=MaterialTheme.typography.titleSmall)
                listOf(true to tr("إذا لم تسجل بيانات اليوم أو توجد مسودة","If no work is recorded or a draft remains"),false to tr("دائمًا في الموعد المحدد","Always at the selected time")).forEach{(mode,label)->
                    Row(verticalAlignment=Alignment.CenterVertically){RadioButton(selected=cfg.onlyEmpty==mode,onClick={save(cfg.copy(onlyEmpty=mode))});Text(label,Modifier.weight(1f),style=MaterialTheme.typography.bodyMedium)}
                }
                var menu by remember{mutableStateOf(false)}
                Box{
                    OutlinedButton(onClick={menu=true},modifier=Modifier.fillMaxWidth()){Text(tr("مدة التأجيل: ","Snooze: ")+cfg.snoozeMinutes+tr(" دقيقة"," min")+" ▾")}
                    DropdownMenu(expanded=menu,onDismissRequest={menu=false}){listOf(15,30,60,120).forEach{m->DropdownMenuItem(text={Text(m.toString()+tr(" دقيقة"," min"))},onClick={save(cfg.copy(snoozeMinutes=m));menu=false})}}
                }
                if(next>0)Text(tr("الفحص المجدول القادم: ","Next scheduled check: ")+Instant.ofEpochMilli(next).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("EEE, d MMM • h:mm a",locale)),style=MaterialTheme.typography.bodySmall)
                Text(tr("قد يتأخر الموعد قليلًا حسب توفير البطارية.","Android battery restrictions may delay delivery."),style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                OutlinedButton(onClick={feedback=if(DailyReminder.post(c,true))tr("تم إرسال إشعار تجريبي.","Test notification sent.") else tr("الإشعارات غير مسموح بها.","Notifications are not allowed.");reload()},modifier=Modifier.fillMaxWidth()){Text(tr("تجربة الإشعار","Test notification"))}
                TextButton(onClick={feedback=if(runCatching{DailyReminder.finishToday(c)}.isSuccess)tr("تم إنهاء تذكيرات اليوم فقط.","Today's reminders are finished.") else tr("أضف سجلًا وأكمل المسودات أولًا، أو اختر لا يوجد عمل من التقويم.","Save work and resolve drafts first, or mark no work in the calendar.");reload()}){Text(tr("تم تسجيل العمل اليوم","Work recorded today"))}
            }
            if(!allowed){
                Text(tr("التذكير مفعّل لكن صلاحية الإشعارات غير متاحة.","Reminder enabled, but notification permission is unavailable."),color=MaterialTheme.colorScheme.error,style=MaterialTheme.typography.bodySmall)
                TextButton(onClick={requestPermission()}){Text(tr("السماح بالإشعارات","Allow notifications"))}
                TextButton(onClick={runCatching{c.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE,c.packageName))}}){Text(tr("إعدادات إشعارات Android","Android notification settings"))}
            }
        }
        if(feedback.isNotBlank())Text(feedback,style=MaterialTheme.typography.bodySmall)
    }
}
