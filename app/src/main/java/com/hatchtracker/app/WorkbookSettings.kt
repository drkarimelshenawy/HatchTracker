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
    var preview by remember{mutableStateOf<ByteArray?>(null)}
    var legacy by remember{mutableStateOf(false)}
    var remote by remember{mutableStateOf<MasterWorkbook.RemotePreview?>(null)}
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
            engine.exportLocal(store.read(),uri)
            SyncWorker.enqueue(context)
        }
    }
    FormGroup(tr("ملف Excel الأساسي","Primary Excel workbook")){
        Button(enabled=!busy,onClick={busy=true;scope.launch{try{preview=withContext(Dispatchers.IO){engine.materialize(store.read())}}catch(e:Exception){message=UserFacingErrors.message(e.message.orEmpty(),ar)}finally{busy=false}}},modifier=Modifier.fillMaxWidth()){Text(tr("معاينة Excel","Preview Excel"))}
        OutlinedButton(enabled=!busy,onClick={busy=true;message="";scope.launch{try{
            val f=withContext(Dispatchers.IO){ReportShare.stage(context,"HatchTracker.xlsx",engine.materialize(store.read()))}
            val uri=androidx.core.content.FileProvider.getUriForFile(context,context.packageName+".files",f)
            context.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri,MasterWorkbook.MIME).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
        }catch(e:Exception){message=tr("تعذر عرض ملف Excel. تأكد من وجود تطبيق لعرضه.","Could not open Excel; install a compatible viewer.")}finally{busy=false}}},modifier=Modifier.fillMaxWidth()){Text(tr("فتح بواسطة Excel","Open with Excel"))}
        Text(tr("العرض والمشاركة لا يغيران ملف العمل.","Viewing and sharing do not modify the work file."),style=MaterialTheme.typography.bodySmall)
        OutlinedButton(enabled=!busy,onClick={busy=true;scope.launch{try{val f=withContext(Dispatchers.IO){ReportShare.stage(context,"HatchTracker.xlsx",engine.materialize(store.read()))};ReportShare.share(context,f,MasterWorkbook.MIME)}catch(e:Exception){message=UserFacingErrors.message(e.message.orEmpty(),ar)}finally{busy=false}}},modifier=Modifier.fillMaxWidth()){Text(tr("مشاركة نسخة Excel","Share Excel copy"))}
        OutlinedButton(enabled=!busy,onClick={picker.launch("HatchTracker.xlsx")},modifier=Modifier.fillMaxWidth()){Text(tr("حفظ نسخة Excel","Save Excel copy"))}
        OutlinedButton(enabled=!busy,onClick={busy=true;scope.launch{try{val uri=withContext(Dispatchers.IO){LocalSmartStorage(context).folderUri()}?:error("Folder permission required");context.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri,"vnd.android.document/directory").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))}catch(e:Exception){message=tr("افتح HatchTracker من تطبيق الملفات أو اسمح بالوصول من إعدادات النسخ.","Open HatchTracker in Files or grant access in backup settings.")}finally{busy=false}}},modifier=Modifier.fillMaxWidth()){Text(tr("فتح مجلد العمل المحلي","Open local work folder"))}
        if(SmartStoragePrefs.driveLinked(context))OutlinedButton(enabled=!busy,onClick={busy=true;scope.launch{try{val link=withContext(Dispatchers.IO){DriveSmartStorage.open(context).folderLink()}?:error("Folder unavailable");context.startActivity(Intent(Intent.ACTION_VIEW,android.net.Uri.parse(link)))}catch(e:Exception){message=tr("تعذر فتح مجلد Drive.","Could not open Drive folder.")}finally{busy=false}}},modifier=Modifier.fillMaxWidth()){Text(tr("فتح مجلد Google Drive","Open Google Drive folder"))}
        TextButton(onClick={legacy=!legacy}){Text(tr("الربط السابق وخيارات إضافية","Previous links and more options"))}
        if(legacy){
            Text(if(binding==null)tr("لا يوجد ملف خارجي مرتبط","No external workbook linked") else tr("ملف مرتبط؛ الوصول يتحقق عند المزامنة","Workbook linked; access verified on sync"))
            if(pending)Text(tr("توجد كتابة معلقة محفوظة محليًا","A pending write is retained locally"))
            if(binding!=null&&!engine.matchesSelection(LocalStore(context).read().excel))Text(tr("تغيرت وجهة التخزين. الملف السابق محفوظ ولن يكتب التطبيق فوقه تلقائيًا.","Storage destination changed. The previous workbook is retained and will not be overwritten automatically."))
            Text(when(status){"local"->tr("تم تحديث النسخة المحلية","Local workbook updated");"provider"->tr("تم التحقق لدى المزود؛ الرفع السحابي غير مؤكد","Provider readback verified; cloud upload not confirmed");"pending"->tr("توجد عمليات معلقة أو ملف غير مرتبط","Pending work or workbook not linked");"running"->tr("جارٍ الحفظ","Saving");else->tr("لم يتم التحقق بعد","Not verified yet")})
            Button(enabled=!busy,onClick={run{engine.materialize(store.read())}},modifier=Modifier.fillMaxWidth()){Text(tr("إنشاء / تحديث النسخة المحلية","Create / refresh local workbook"))}
            if(binding==null&&LocalStore(context).read().excel.target==StorageTarget.DRIVE)OutlinedButton(enabled=!busy,onClick={run{engine.bindSelectedTree(store.read(),LocalStore(context).read().excel);SyncWorker.enqueue(context)}},modifier=Modifier.fillMaxWidth()){Text(tr("إنشاء أو ربط الملف في المجلد المختار","Create or link in selected folder"))}
            if(binding!=null)OutlinedButton(enabled=!busy&&engine.matchesSelection(LocalStore(context).read().excel),onClick={run{engine.sync(store.read(),LocalStore(context).read().excel)
                SyncWorker.enqueue(context)}},modifier=Modifier.fillMaxWidth()){Text(tr("مزامنة / إعادة المحاولة","Sync / retry"))}
            if(binding!=null)OutlinedButton(enabled=!busy&&!pending&&engine.matchesSelection(LocalStore(context).read().excel),onClick={busy=true;message="";scope.launch{try{remote=withContext(Dispatchers.IO){engine.previewRemote(LocalStore(context).read().excel)}}catch(e:Exception){message=e.localizedMessage?:tr("تعذر جلب التعديلات","Could not retrieve changes")}finally{busy=false}}},modifier=Modifier.fillMaxWidth()){Text(tr("جلب التعديلات من الملف المرتبط","Review changes from linked workbook"))}
            OutlinedButton(enabled=!busy,onClick={picker.launch("HatchTracker.xlsx")},modifier=Modifier.fillMaxWidth()){Text(tr("حفظ نسخة مستقلة من Excel","Save independent Excel copy"))}
            if(binding!=null&&pending&&!engine.matchesSelection(LocalStore(context).read().excel))OutlinedButton(enabled=!busy,onClick={detach=true},modifier=Modifier.fillMaxWidth()){Text(tr("حفظ الكتابة المعلقة وفصل المرجع القديم","Archive pending write and detach old binding"))}
            if(binding!=null&&!pending)OutlinedButton(enabled=!busy,onClick={detach=true},modifier=Modifier.fillMaxWidth()){Text(tr("فصل المرجع القديم (دون حذف الملف)","Detach old reference (keep file)"))}
            Text(tr("يمكن استعادة بيانات ملف متوافق من خيار الاستعادة. لا تستبدل ملفًا مستخدمًا.","Restore a compatible workbook using the recovery option. Do not replace a used workbook."),style=MaterialTheme.typography.bodySmall)
        }
            if(busy)LinearProgressIndicator(Modifier.fillMaxWidth())
            if(message.isNotEmpty())Text(message,style=MaterialTheme.typography.bodySmall)
    }
    preview?.let{WorkbookPreviewDialog(it,ar){preview=null}}
    remote?.let{reviewed->AlertDialog(onDismissRequest={remote=null},title={Text(tr("استقبال النسخة المشتركة؟","Receive shared workbook?"))},text={Text(tr("السجلات المحلية: ","Local records: ")+reviewed.before.records.size+"\n"+tr("السجلات الواردة: ","Incoming records: ")+reviewed.incoming.records.size+"\n"+tr("لن يُعدل الملف الخارجي. تُحفظ نسخة محلية سابقة. تأكد أن الجهاز الآخر انتهى من الحفظ.","The external file will not be modified. A previous local snapshot is retained. Confirm the other device has finished saving."))},confirmButton={TextButton(enabled=!busy,onClick={remote=null;run{engine.acceptRemote(LocalStore(context).read().excel,reviewed,store)}}){Text(tr("استقبال النسخة","Receive copy"))}},dismissButton={TextButton(onClick={remote=null}){Text(tr("إلغاء","Cancel"))}})}
    if(detach)AlertDialog(onDismissRequest={detach=false},title={Text(tr("فصل الملف السابق؟","Detach previous workbook?"))},
        text={Text(if(pending)tr("سيتم الاحتفاظ بنسخة الكتابة المعلقة والنسخة السابقة داخل التطبيق. لن يتم تعديل الملف الخارجي أو حذفه. اختر مجلدًا مختلفًا للربط الجديد.","The pending write and previous bytes will be archived inside the app. The external file will not be changed or deleted. Use a different folder for the new binding.") else tr("سيتم فصل المرجع فقط دون حذف الملف. في حالة وجود سجلات اختر وجهة مختلفة لمنع إعادة الربط التلقائي.","Only detach the reference; the file will be retained. For a populated workspace select a different destination to avoid automatic rebinding."))},
        confirmButton={TextButton(enabled=!busy,onClick={detach=false;run{if(engine.hasPending())engine.archivePendingAndDetach() else engine.forgetBinding();SyncWorker.enqueue(context)}}){Text(tr("حفظ وفصل","Archive and detach"))}},
        dismissButton={TextButton(onClick={detach=false}){Text(tr("إلغاء","Cancel"))}})
}
