package com.hatchtracker.app

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import android.text.format.Formatter

private fun updateLabel(ar:Boolean,a:String,b:String)=if(ar)a else b
private fun updateStatus(ar:Boolean,s:HatchUpdateSession.Stage):String{
    fun tr(a:String,b:String)=updateLabel(ar,a,b)
    return when(s){
        HatchUpdateSession.Stage.IDLE->""
        HatchUpdateSession.Stage.CHECKING->tr("جارٍ التحقق من وجود تحديث…","Checking for an update…")
        HatchUpdateSession.Stage.AVAILABLE->tr("يتوفر إصدار جديد معتمد.","A new approved version is available.")
        HatchUpdateSession.Stage.DOWNLOADING->tr("جارٍ تنزيل التحديث…","Downloading update…")
        HatchUpdateSession.Stage.READY->tr("تم التحقق من سلامة الملف والتوقيع. جاهز للتثبيت.","Integrity and signature verified. Ready to install.")
        HatchUpdateSession.Stage.VERIFYING_INSTALL->tr("جارٍ التحقق من استمرار إتاحة التحديث وسلامة الملف…","Rechecking release availability and APK integrity…")
        HatchUpdateSession.Stage.PERMISSION->tr("اسمح لـ HatchTracker بطلب تثبيت التطبيقات، ثم ارجع واضغط تثبيت التحديث.","Allow HatchTracker to request app installation, then return and tap Install update.")
        HatchUpdateSession.Stage.INSTALLER->tr("أكمل التثبيت من نافذة Android. يُؤكد نجاح التحديث بعد تشغيل الإصدار الجديد.","Complete installation in Android. Success is confirmed only after the new version runs.")
        HatchUpdateSession.Stage.CANCELLED->tr("تم إلغاء التنزيل. يمكنك إعادة المحاولة.","Download cancelled. You can retry.")
        HatchUpdateSession.Stage.ERROR->tr("تعذر إتمام التحديث. تحقق من الاتصال والمساحة وإتاحة الإصدار ثم أعد المحاولة.","Update could not be completed. Check connection, storage and availability, then retry.")
        HatchUpdateSession.Stage.NONE->tr("لا يوجد تحديث أحدث متاح حاليًا.","No newer update currently available.")
        HatchUpdateSession.Stage.STOPPED->tr("تم إيقاف توزيع التحديث.","Update distribution is stopped.")
        HatchUpdateSession.Stage.UNAVAILABLE->tr("تعذر التحقق من التحديثات حاليًا. بياناتك المحلية متاحة.","Unable to check updates right now. Your local data remains available.")
    }
}
@Composable internal fun AppCoreUpdatePanel(ar:Boolean,session:HatchUpdateSession){
    fun tr(a:String,b:String)=updateLabel(ar,a,b)
    if(!AppCoreInstallation.configured()){
        Text(tr("خدمة التحديث غير متاحة في هذه النسخة.","Update service is unavailable in this build."));return
    }
    Button(enabled=session.stage!=HatchUpdateSession.Stage.CHECKING,onClick={session.check(true)},modifier=Modifier.fillMaxWidth()){Text(if(session.busy)tr("عرض التحديث","Show update") else tr("تحقق الآن","Check now"))}
    val status=updateStatus(ar,session.stage)
    if(status.isNotBlank())Text(status)
    if(session.release!=null&&!session.visible)OutlinedButton(onClick={session.reopen()},modifier=Modifier.fillMaxWidth()){Text(tr("تفاصيل التحديث","Update details"))}
    if(session.stage==HatchUpdateSession.Stage.CHECKING)LinearProgressIndicator(Modifier.fillMaxWidth())
}

@Composable internal fun HatchUpdateDialog(ar:Boolean,session:HatchUpdateSession){
    val release=session.release?:return
    if(!session.visible)return
    fun tr(a:String,b:String)=updateLabel(ar,a,b)
    val context=LocalContext.current
    val progress by session.transfer.collectAsState()
    val dark=MaterialTheme.colorScheme.background.luminance()<0.25f
    Dialog(onDismissRequest={session.hide()},properties=DialogProperties(usePlatformDefaultWidth=false)){
        Surface(modifier=Modifier.fillMaxWidth().padding(horizontal=20.dp).widthIn(max=440.dp),shape=MaterialTheme.shapes.large,color=MaterialTheme.colorScheme.surface,tonalElevation=4.dp){
            Column(Modifier.padding(18.dp).heightIn(max=620.dp).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(12.dp)){
                Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)){
                    Image(painterResource(if(dark)R.drawable.hatch_icon_dark else R.drawable.hatch_icon_light),null,Modifier.size(48.dp))
                    Text("HatchTracker",style=MaterialTheme.typography.titleLarge)
                }
                Text(tr("تحديث جديد متاح","New update available"),style=MaterialTheme.typography.headlineSmall)
                DetailLine(tr("الإصدار الحالي","Installed version"),BuildConfig.VERSION_NAME)
                DetailLine(tr("الإصدار الجديد","New version"),release.version)
                DetailLine(tr("حجم التحديث","Update size"),Formatter.formatFileSize(context,release.release.size))
                if(release.notes.isNotBlank()){
                    HorizontalDivider()
                    Text(tr("ما الجديد؟","What's new?"),style=MaterialTheme.typography.titleSmall)
                    Text(release.notes,style=MaterialTheme.typography.bodyMedium)
                }
                HorizontalDivider()
                val status=if(session.stage==HatchUpdateSession.Stage.DOWNLOADING&&progress.total>0&&progress.received>=progress.total)
                    tr("اكتمل التنزيل، جارٍ فحص سلامة الملف والتوقيع…","Download complete; verifying integrity and signature…") else updateStatus(ar,session.stage)
                if(status.isNotBlank())Text(status,style=MaterialTheme.typography.bodyMedium,color=if(session.stage in setOf(HatchUpdateSession.Stage.ERROR,HatchUpdateSession.Stage.UNAVAILABLE))MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
                if(session.stage==HatchUpdateSession.Stage.DOWNLOADING){
                    if(progress.total>0&&progress.received<progress.total){
                        LinearProgressIndicator(progress={(progress.received.toDouble()/progress.total).coerceIn(0.0,1.0).toFloat()},modifier=Modifier.fillMaxWidth())
                        Text("${progress.received*100/progress.total}% • "+Formatter.formatFileSize(context,progress.received)+" / "+Formatter.formatFileSize(context,progress.total))
                    }else LinearProgressIndicator(Modifier.fillMaxWidth())
                    OutlinedButton(onClick={session.cancel()},modifier=Modifier.fillMaxWidth()){Text(tr("إلغاء التنزيل","Cancel download"))}
                }else if(session.busy)LinearProgressIndicator(Modifier.fillMaxWidth())
                if(!session.busy){
                    if(session.stage==HatchUpdateSession.Stage.PERMISSION)Button(onClick={session.openPermission()},modifier=Modifier.fillMaxWidth().heightIn(min=48.dp)){Text(tr("فتح إذن التثبيت","Open installation permission"))}
                    if(session.file!=null)Button(onClick={session.install()},modifier=Modifier.fillMaxWidth().heightIn(min=48.dp)){Text(tr("تثبيت التحديث","Install update"))}
                    else Button(onClick={session.download()},modifier=Modifier.fillMaxWidth().heightIn(min=48.dp)){Text(if(session.stage in setOf(HatchUpdateSession.Stage.CANCELLED,HatchUpdateSession.Stage.ERROR))tr("إعادة المحاولة","Retry download") else tr("تحديث الآن","Update now"))}
                }
                TextButton(onClick={session.hide()},modifier=Modifier.fillMaxWidth().heightIn(min=48.dp)){Text(if(session.busy)tr("متابعة استخدام التطبيق","Keep using the app") else tr("لاحقًا","Later"))}
            }
        }
    }
}
