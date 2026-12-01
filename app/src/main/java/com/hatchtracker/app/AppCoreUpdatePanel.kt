package com.hatchtracker.app
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.*
import java.io.File

@Composable fun AppCoreUpdatePanel(ar:Boolean){
    fun tr(a:String,b:String)=if(ar)a else b
    val context=LocalContext.current
    val engine=remember{UpdateClient(context)}
    val scope=rememberCoroutineScope()
    var offered by remember{mutableStateOf<UpdateClient.Published?>(null)}
    var running by remember{mutableStateOf(false)}
    var message by remember{mutableStateOf("")}
    var progress by remember{mutableFloatStateOf(0f)}
    var downloading by remember{mutableStateOf(false)}
    var job by remember{mutableStateOf<Job?>(null)}
    if(!AppCoreInstallation.configured()){
        Text(tr("تكامل AppCore غير مفعّل في نسخة الاختبار المحلية.","AppCore integration is not enabled in this local QA build."))
        return
    }
    androidx.activity.compose.BackHandler(enabled=running){if(downloading)job?.cancel()}
    Button(enabled=!running,onClick={
        running=true;offered=null;message=""
        job=scope.launch{try{
            val result=withContext(Dispatchers.IO){engine.check()}
            message=when{
                result==null->tr("لا توجد سياسة تحديث منشورة لهذا التطبيق.","No published release policy for this app.")
                result.release.stopped->tr("تم إيقاف توزيع التحديث.","Update distribution is stopped.")
                result.release.versionCode<=engine.installedCode()->tr("لا يوجد إصدار أحدث في السياسة المنشورة.","No newer published version.")
                AppCoreContract.eligible(result.release,engine.installedCode(),System.currentTimeMillis(),engine.channel)->{offered=result;tr("يتوفر تحديث","Update available")}
                else->tr("سياسة التحديث غير متاحة أو غير صالحة.","Release policy unavailable or invalid.")
            }
        }catch(e:CancellationException){throw e}catch(e:Exception){message=tr("تعذر التحقق من AppCore. البيانات المحلية متاحة.","AppCore check unavailable. Local data remains accessible.")}
        finally{running=false}}
    },modifier=Modifier.fillMaxWidth()){Text(tr("تحقق الآن","Check now"))}
    if(message.isNotBlank())Text(message)
    offered?.let{p->
        Text(p.version,style=MaterialTheme.typography.titleLarge)
        if(p.notes.isNotBlank())Text(p.notes)
        Button(enabled=!running,onClick={
            if(!context.packageManager.canRequestPackageInstalls()){
                message=tr("اسمح بتثبيت التطبيقات من هذا المصدر ثم أعد المحاولة.","Allow installs from this source, then retry.")
                context.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,Uri.parse("package:"+context.packageName)))
            }else{
                running=true;downloading=true;progress=0f
                job=scope.launch{try{
                    val file=withContext(Dispatchers.IO){engine.download(p){n,total->
                        scope.launch{progress=(n.toDouble()/total.toDouble()).toFloat()}
                    }}
                    val uri=FileProvider.getUriForFile(context,context.packageName+".files",file)
                    ensureActive()
                    require(withContext(Dispatchers.IO){engine.check()}==p){"Release distribution changed before installation"}
                    context.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri,"application/vnd.android.package-archive").apply{clipData=android.content.ClipData.newRawUri(file.name,uri);addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)})
                    message=tr("تم التحقق من الحزمة. أكمل التثبيت من نافذة النظام.","APK verified. Complete installation in Android.")
                }catch(e:CancellationException){message=tr("تم إلغاء التنزيل","Download cancelled");throw e}
                catch(e:Exception){message=e.localizedMessage?:tr("تعذر تنزيل التحديث","Update download failed")}
                finally{running=false;downloading=false}}
            }
        },modifier=Modifier.fillMaxWidth()){Text(tr("تنزيل التحديث","Download update"))}
    }
    if(downloading){LinearProgressIndicator(progress={progress},modifier=Modifier.fillMaxWidth());Text((progress*100).toInt().toString()+"%");TextButton(onClick={job?.cancel()}){Text(tr("إلغاء","Cancel"))}}
    else if(running)LinearProgressIndicator(Modifier.fillMaxWidth())
}
