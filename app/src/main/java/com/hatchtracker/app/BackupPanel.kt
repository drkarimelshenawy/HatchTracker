package com.hatchtracker.app
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.*

@Composable fun BackupPanel(store:WorkspaceStore,ar:Boolean){
    fun tr(a:String,b:String)=if(ar)a else b
    val ctx=LocalContext.current;val scope=rememberCoroutineScope()
    val engine=remember{BackupArchive(ctx)}
    var busy by remember{mutableStateOf(false)}
    var message by remember{mutableStateOf("")}
    var preview by remember{mutableStateOf<BackupArchive.Preview?>(null)}
    DisposableEffect(preview){val old=preview;onDispose{old?.close()}}
    val export=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")){uri->
        if(uri!=null){busy=true;scope.launch{try{withContext(Dispatchers.IO){
            val w=store.read()
            SafeExport.requireEmpty(ctx,uri)
            (ctx.contentResolver.openOutputStream(uri,"wt")?:error("No output stream")).use{engine.create(w,it)}
            val verified=(ctx.contentResolver.openInputStream(uri)?:error("No readback")).use{engine.inspect(it)}
            try{check(verified.workspace==WorkspaceCodec.validate(w)){"Backup readback differs"}}finally{verified.close()}
        };message=tr("تم إنشاء النسخة والتحقق من محتواها؛ الرفع السحابي غير مؤكد.","Backup created and verified; cloud upload not confirmed.")}
        catch(e:Exception){message=e.localizedMessage?:"Backup failed"}finally{busy=false}}}
    }
    val restorePicker=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){uri->
        if(uri!=null){busy=true;scope.launch{try{preview=withContext(Dispatchers.IO){
            (ctx.contentResolver.openInputStream(uri)?:error("No input stream")).use{engine.inspect(it)}
        }}catch(e:Exception){message=e.localizedMessage?:"Invalid backup"}finally{busy=false}}}
    }
    OutlinedCard(Modifier.fillMaxWidth()){Column(Modifier.padding(14.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
        Text(tr("النسخ الاحتياطي الكامل","Full backup"),style=MaterialTheme.typography.titleMedium)
        Text(tr("يشمل البيانات والمرفقات. الملف غير مشفر؛ احفظه في مكان خاص.","Includes data and attachments. Not encrypted; keep it in private storage."))
        Button(enabled=!busy,onClick={export.launch("HatchTracker-Backup-"+java.time.LocalDate.now()+".zip")},modifier=Modifier.fillMaxWidth()){Text(tr("إنشاء نسخة احتياطية","Create backup"))}
        OutlinedButton(enabled=!busy,onClick={restorePicker.launch(arrayOf("application/zip","application/octet-stream"))},modifier=Modifier.fillMaxWidth()){Text(tr("استعادة نسخة احتياطية","Restore backup"))}
        if(busy)LinearProgressIndicator(Modifier.fillMaxWidth())
        if(message.isNotBlank())Text(message)
    }}
    preview?.let{p->AlertDialog(onDismissRequest={if(!busy)preview=null},title={Text(tr("استعادة النسخة؟","Restore backup?"))},
        text={Text(tr("عدد السجلات: ","Records: ")+p.workspace.records.size+"\n"+tr("المرفقات: ","Attachments: ")+p.workspace.attachments.size+"\n"+tr("الاستعادة لمساحة فارغة فقط.","Restore into an empty workspace only."))},
        confirmButton={TextButton(enabled=!busy,onClick={busy=true;scope.launch{try{withContext(Dispatchers.IO){engine.restore(p,store)};message=tr("تمت الاستعادة محليًا","Restored locally");preview=null}catch(e:Exception){message=e.localizedMessage?:"Restore failed"}finally{busy=false}}}){Text(tr("استعادة","Restore"))}},
        dismissButton={TextButton(enabled=!busy,onClick={preview=null}){Text(tr("إلغاء","Cancel"))}})}
}
