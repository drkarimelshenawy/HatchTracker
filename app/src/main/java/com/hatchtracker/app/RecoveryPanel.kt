package com.hatchtracker.app
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
@Composable fun RecoveryPanel(store:WorkspaceStore,ar:Boolean){
    fun tr(a:String,b:String)=if(ar)a else b
    val ctx=LocalContext.current;val scope=rememberCoroutineScope()
    var busy by remember{mutableStateOf(false)}
    var preview by remember{mutableStateOf<Workspace?>(null)}
    var message by remember{mutableStateOf("")}
    var sourceSelection by remember{mutableStateOf<StorageChoice?>(null)}
    val engine=remember{MasterWorkbook(ctx)}
    val picker=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){uri->
        if(uri!=null){busy=true;message="";sourceSelection=null;scope.launch{try{
            preview=withContext(Dispatchers.IO){
                val bytes=(ctx.contentResolver.openInputStream(uri)?:error("No stream")).use{i->
                    val out=ByteArrayOutputStream();val b=ByteArray(16384)
                    while(true){val n=i.read(b);if(n<0)break;check(out.size()+n<=64*1024*1024){"File too large"};out.write(b,0,n)}
                    out.toByteArray()
                }
                WorkbookRecovery.restore(bytes)
            }
        }catch(e:Exception){message=e.localizedMessage?:"Import failed"}finally{busy=false}}}
    }
    FormGroup(tr("استعادة البيانات","Recovery")){
        Text(tr("استعادة سجل محفوظ من ملف Excel متوافق في مساحة فارغة.","Recover a compatible workbook into an empty workspace."),style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
        val choice=LocalStore(ctx).read().excel
        if(choice.target==StorageTarget.DRIVE)Button(enabled=!busy,onClick={busy=true;message="";sourceSelection=null;scope.launch{try{preview=withContext(Dispatchers.IO){engine.previewSelectedTree(choice)};sourceSelection=choice}catch(e:Exception){message=e.localizedMessage?:"Folder recovery failed"}finally{busy=false}}},modifier=Modifier.fillMaxWidth()){Text(tr("استعادة من المجلد المختار","Restore from selected folder"))}
        OutlinedButton(enabled=!busy,onClick={picker.launch(arrayOf(MasterWorkbook.MIME))},modifier=Modifier.fillMaxWidth()){Text(tr("استعادة من ملف Excel متوافق","Restore compatible Excel workbook"))}
        if(busy)LinearProgressIndicator(Modifier.fillMaxWidth())
        if(message.isNotBlank())Text(message,style=MaterialTheme.typography.bodySmall)
    }
    preview?.let{w->AlertDialog(onDismissRequest={preview=null},title={Text(tr("استعادة البيانات؟","Restore workspace?"))},
        text={Text(tr("السجلات: ","Records: ")+w.records.size+"\n"+tr("الأصناف والعملاء والطرق: ","Catalog entries: ")+w.items.size+"\n"+tr("مراجع المرفقات: ","Attachment references: ")+w.attachments.size+"\n"+tr("الاستعادة في مساحة فارغة فقط؛ الملفات نفسها تحتاج إعادة ربط.","Empty workspace only; attachment files require relinking."))},
        confirmButton={TextButton(enabled=!busy,onClick={preview=null;busy=true;scope.launch{try{withContext(Dispatchers.IO){sourceSelection?.let{choice->check(LocalStore(ctx).read().excel==choice){"Storage destination changed; reopen recovery"};check(engine.previewSelectedTree(choice)==w){"Workbook changed; reopen recovery"}};store.restoreEmpty(w)};message=tr("تمت استعادة البيانات المحلية","Local data restored")}catch(e:Exception){message=e.localizedMessage?:"Restore failed"}finally{busy=false}}}){Text(tr("استعادة","Restore"))}},
        dismissButton={TextButton(onClick={preview=null}){Text(tr("إلغاء","Cancel"))}})}
}
