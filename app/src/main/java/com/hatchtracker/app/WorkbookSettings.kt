package com.hatchtracker.app

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable fun WorkbookSettings(store:WorkspaceStore,ar:Boolean){
    val context=LocalContext.current
    val engine=remember{MasterWorkbook(context)}
    val scope=rememberCoroutineScope()
    var busy by remember{mutableStateOf(false)}
    var binding by remember{mutableStateOf(engine.bound())}
    var pending by remember{mutableStateOf(engine.hasPending())}
    var message by remember{mutableStateOf("")}
    var status by remember{mutableStateOf(SyncWorker.status(context))}
    var detach by remember{mutableStateOf(false)}
    LaunchedEffect(Unit){while(true){status=SyncWorker.status(context);binding=engine.bound();pending=engine.hasPending();kotlinx.coroutines.delay(1500)}}
    fun tr(a:String,b:String)=if(ar)a else b
    fun run(work:suspend ()->Unit){
        if(busy)return
        busy=true;message=""
        scope.launch{try{withContext(Dispatchers.IO){work()}
            message=tr("اكتملت العملية. راجع حالة التخزين؛ الرفع السحابي غير مؤكد.","Operation completed. See storage status; cloud upload not confirmed.")
        }catch(e:Exception){message=e.localizedMessage?:tr("تعذرت العملية","Operation failed")}
        finally{binding=engine.bound();pending=engine.hasPending();busy=false}}
    }
    val picker=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(MasterWorkbook.MIME)){uri->
        if(uri!=null)run{
            context.contentResolver.takePersistableUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            engine.exportLocal(store.read(),uri)
            SyncWorker.enqueue(context)
        }
    }
    OutlinedCard(Modifier.fillMaxWidth()){
        Column(Modifier.padding(14.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
            Text(tr("ملف Excel الأساسي","Primary Excel workbook"),style=MaterialTheme.typography.titleMedium)
            Text(if(binding==null)tr("لا يوجد ملف خارجي مرتبط","No external workbook linked") else tr("ملف مرتبط؛ الوصول يتحقق عند المزامنة","Workbook linked; access verified on sync"))
            if(pending)Text(tr("توجد كتابة معلقة محفوظة محليًا","A pending write is retained locally"))
            if(binding!=null&&!engine.matchesSelection(LocalStore(context).read().excel))Text(tr("تغيرت وجهة التخزين. الملف السابق محفوظ ولن يكتب التطبيق فوقه تلقائيًا.","Storage destination changed. The previous workbook is retained and will not be overwritten automatically."))
            Text(when(status){"local"->tr("تم تحديث النسخة المحلية","Local workbook updated");"provider"->tr("تم التحقق لدى المزود؛ الرفع السحابي غير مؤكد","Provider readback verified; cloud upload not confirmed");"pending"->tr("توجد عمليات معلقة أو ملف غير مرتبط","Pending work or workbook not linked");"running"->tr("جارٍ الحفظ","Saving");else->tr("لم يتم التحقق بعد","Not verified yet")})
            Button(enabled=!busy,onClick={run{engine.materialize(store.read())}},modifier=Modifier.fillMaxWidth()){Text(tr("إنشاء / تحديث النسخة المحلية","Create / refresh local workbook"))}
            if(binding==null&&LocalStore(context).read().excel.target==StorageTarget.DRIVE)OutlinedButton(enabled=!busy,onClick={run{engine.bindSelectedTree(store.read(),LocalStore(context).read().excel);SyncWorker.enqueue(context)}},modifier=Modifier.fillMaxWidth()){Text(tr("إنشاء أو ربط الملف في المجلد المختار","Create or link in selected folder"))}
            else if(binding==null)OutlinedButton(enabled=!busy,onClick={picker.launch("HatchTracker.xlsx")},modifier=Modifier.fillMaxWidth()){Text(tr("حفظ نسخة Excel في الهاتف","Save Excel copy to phone"))}
            else OutlinedButton(enabled=!busy&&engine.matchesSelection(LocalStore(context).read().excel),onClick={run{engine.sync(store.read(),LocalStore(context).read().excel)
                SyncWorker.enqueue(context)}},modifier=Modifier.fillMaxWidth()){Text(tr("مزامنة / إعادة المحاولة","Sync / retry"))}
            if(binding!=null&&pending&&!engine.matchesSelection(LocalStore(context).read().excel))OutlinedButton(enabled=!busy,onClick={detach=true},modifier=Modifier.fillMaxWidth()){Text(tr("حفظ الكتابة المعلقة وفصل المرجع القديم","Archive pending write and detach old binding"))}
            if(binding!=null&&!pending)OutlinedButton(enabled=!busy,onClick={detach=true},modifier=Modifier.fillMaxWidth()){Text(tr("فصل المرجع القديم (دون حذف الملف)","Detach old reference (keep file)"))}
            Text(tr("يمكن استعادة بيانات ملف متوافق من خيار الاستعادة. لا تستبدل ملفًا مستخدمًا.","Restore a compatible workbook using the recovery option. Do not replace a used workbook."),style=MaterialTheme.typography.bodySmall)
            if(message.isNotEmpty())Text(message)
        }
    }
    if(detach)AlertDialog(onDismissRequest={detach=false},title={Text(tr("فصل الملف السابق؟","Detach previous workbook?"))},
        text={Text(if(pending)tr("سيتم الاحتفاظ بنسخة الكتابة المعلقة والنسخة السابقة داخل التطبيق. لن يتم تعديل الملف الخارجي أو حذفه. اختر مجلدًا مختلفًا للربط الجديد.","The pending write and previous bytes will be archived inside the app. The external file will not be changed or deleted. Use a different folder for the new binding.") else tr("سيتم فصل المرجع فقط دون حذف الملف. في حالة وجود سجلات اختر وجهة مختلفة لمنع إعادة الربط التلقائي.","Only detach the reference; the file will be retained. For a populated workspace select a different destination to avoid automatic rebinding."))},
        confirmButton={TextButton(enabled=!busy,onClick={detach=false;run{if(engine.hasPending())engine.archivePendingAndDetach() else engine.forgetBinding();SyncWorker.enqueue(context)}}){Text(tr("حفظ وفصل","Archive and detach"))}},
        dismissButton={TextButton(onClick={detach=false}){Text(tr("إلغاء","Cancel"))}})
}
