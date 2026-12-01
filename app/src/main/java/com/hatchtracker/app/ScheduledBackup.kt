package com.hatchtracker.app

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.work.*
import java.util.concurrent.TimeUnit
import java.time.LocalDate
import java.io.IOException

/** Optional daily immutable backup to a separately chosen SAF folder (local or Drive).
 * Never overwrite a nonempty document or delete backups. No account tokens in archives.
 * A successful provider readback is not evidence of remote cloud delivery. */
internal object ScheduledBackup {
    private const val PERIOD="hatchtracker-full-backup-periodic"
    private const val NOW="hatchtracker-full-backup-now"
    private val lock=Any()
    private fun prefs(c:Context)=c.getSharedPreferences("scheduled-backup",Context.MODE_PRIVATE)
    fun tree(c:Context)=prefs(c).getString("tree",null)
    fun status(c:Context)=prefs(c).getString("status","").orEmpty()
    fun last(c:Context)=prefs(c).getString("lastDate","").orEmpty()
    fun select(c:Context,uri:Uri){
        check(c.contentResolver.persistedUriPermissions.any{it.uri==uri&&it.isReadPermission&&it.isWritePermission}){"Persistent read/write access required"}
        if(tree(c)!=uri.toString())check(prefs(c).edit().putString("tree",uri.toString()).remove("lastDate").remove("lastHash").putString("status","pending").commit())
        install(c);enqueue(c)
    }
    fun disable(c:Context){
        check(prefs(c).edit().remove("tree").putString("status","disabled").commit())
        WorkManager.getInstance(c).cancelUniqueWork(PERIOD)
        WorkManager.getInstance(c).cancelUniqueWork(NOW)
    }
    fun install(c:Context){
        if(tree(c)==null)return
        WorkManager.getInstance(c).enqueueUniquePeriodicWork(PERIOD,ExistingPeriodicWorkPolicy.KEEP,PeriodicWorkRequestBuilder<FullBackupWorker>(24,TimeUnit.HOURS).setBackoffCriteria(BackoffPolicy.EXPONENTIAL,30,TimeUnit.SECONDS).build())
    }
    fun enqueue(c:Context){
        if(tree(c)==null)return
        WorkManager.getInstance(c).enqueueUniqueWork(NOW,ExistingWorkPolicy.KEEP,OneTimeWorkRequestBuilder<FullBackupWorker>().setBackoffCriteria(BackoffPolicy.EXPONENTIAL,30,TimeUnit.SECONDS).build())
    }
    fun run(c:Context):Boolean=synchronized(lock){
        val selected=tree(c)?:return@synchronized true
        val p=prefs(c)
        val resolver=c.contentResolver
        val uri=Uri.parse(selected)
        check(resolver.persistedUriPermissions.any{it.uri==uri&&it.isReadPermission&&it.isWritePermission}){"Backup folder permission unavailable"}
        val store=WorkspaceStore(c);val w=store.read()
        // Portable digest excludes device-specific provider receipts.
        val portable=WorkspaceCodec.validate(w)
        val hash=SafJournal.sha(WorkspaceCodec.encode(portable,true))
        val day=LocalDate.now().toString()
        if(p.getString("lastHash",null)==hash){check(p.edit().putString("status","verified").commit());return@synchronized true}
        if(last(c)==day){check(p.edit().putString("status","next-day").commit());return@synchronized true}
        val engine=BackupArchive(c)
        val journal=SafJournal(c,uri)
        fun checkSelection(){check(tree(c)==selected){"Backup destination changed"}}
        checkSelection()
        val name="HatchTracker-Backup-"+day+"-"+hash.take(16)+".zip"
        val file=journal.child(journal.root(),name,"application/zip",true)?:throw IOException("Backup document unavailable")
        val empty=(resolver.openInputStream(file)?:throw IOException("No backup read stream")).use{it.read()==-1}
        if(empty){
            // Stage and inspect before opening the provider output. Never rewrite a partial/nonempty backup.
            val staged=java.io.File.createTempFile("ht-backup-", ".zip",c.cacheDir)
            try{
                staged.outputStream().use{engine.create(w,it)}
                val checked=staged.inputStream().use{engine.inspect(it)}
                try{check(checked.workspace==portable){"Backup differs"}}finally{checked.close()}
                checkSelection()
                SafeExport.requireEmpty(c,file)
                (resolver.openOutputStream(file,"wt")?:throw IOException("No backup write stream")).use{out->staged.inputStream().use{it.copyTo(out)}}
            }finally{staged.delete()}
        }
        val verified=(resolver.openInputStream(file)?:throw IOException("No backup readback")).use{engine.inspect(it)}
        try{check(verified.workspace==portable){"Existing backup differs; no overwrite"}}finally{verified.close()}
        checkSelection()
        check(p.edit().putString("lastHash",hash).putString("lastDate",day).putString("status","verified").commit())
        true
    }
    fun failed(c:Context){if(tree(c)!=null)prefs(c).edit().putString("status","pending").apply()}
}
class FullBackupWorker(context:Context,params:WorkerParameters):Worker(context,params){
    override fun doWork():Result=try{if(ScheduledBackup.run(applicationContext))Result.success() else Result.retry()}catch(e:Exception){ScheduledBackup.failed(applicationContext);Result.retry()}
}
@Composable internal fun ScheduledBackupPanel(ar:Boolean){
    fun tr(a:String,b:String)=if(ar)a else b
    val c=LocalContext.current
    var folder by remember{mutableStateOf(ScheduledBackup.tree(c))}
    var status by remember{mutableStateOf(ScheduledBackup.status(c))}
    var last by remember{mutableStateOf(ScheduledBackup.last(c))}
    var message by remember{mutableStateOf("")}
    var confirm by remember{mutableStateOf(false)}
    val picker=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()){uri->
        if(uri!=null)try{
            c.contentResolver.takePersistableUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            ScheduledBackup.select(c,uri);folder=uri.toString();message=""
        }catch(e:Exception){message=tr("تعذر اعتماد المجلد.","Could not authorize folder.")}
    }
    LaunchedEffect(Unit){while(true){folder=ScheduledBackup.tree(c);status=ScheduledBackup.status(c);last=ScheduledBackup.last(c);kotlinx.coroutines.delay(2000)}}
    FormGroup(tr("نسخ احتياطي تلقائي","Automatic backup")){
        Text(tr("نسخة ZIP عند تغير البيانات، بحد أقصى مرة يوميًا. اختر مجلدًا خاصًا على الجهاز أو Google Drive. لا تُحذف النسخ القديمة تلقائيًا، والتنفيذ في الخلفية قد يتأخر.","A ZIP when data changes, at most once daily. Select a private local or Google Drive folder. Old backups are not deleted automatically; Android may defer background work."),style=MaterialTheme.typography.bodySmall)
        DetailLine(tr("الحالة","Status"),when{folder==null->tr("متوقف","Off");status=="verified"->tr("تم التحقق لدى المزود","Provider verified");status=="next-day"->tr("النسخة التالية غدًا","Next backup tomorrow");else->tr("في الانتظار","Pending")})
        if(last.isNotBlank())DetailLine(tr("آخر نسخة","Last backup"),last)
        if(folder!=null)Text(tr("الرفع السحابي غير مؤكد. النسخة غير مشفرة.","Cloud upload unconfirmed. Backup is not encrypted."),style=MaterialTheme.typography.bodySmall)
        Button(onClick={confirm=true},modifier=Modifier.fillMaxWidth()){Text(if(folder==null)tr("اختيار مجلد وتفعيل النسخ","Choose folder & enable") else tr("تغيير مجلد النسخ","Change backup folder"))}
        if(folder!=null){TextButton(onClick={ScheduledBackup.enqueue(c)}){Text(tr("إعادة المحاولة","Retry"))};TextButton(onClick={ScheduledBackup.disable(c);folder=null}){Text(tr("إيقاف النسخ التلقائي","Disable automatic backup"))}}
        if(message.isNotBlank())Text(message)
    }
    if(confirm)AlertDialog(onDismissRequest={confirm=false},title={Text(tr("تفعيل النسخ التلقائي؟","Enable automatic backup?"))},text={Text(tr("سيتم حفظ نسخ كاملة غير مشفرة في المجلد الذي تختاره. اختر مجلدًا خاصًا وتابع مساحة التخزين.","Complete unencrypted backups will be saved to the selected folder. Choose private storage and monitor its space."))},confirmButton={TextButton(onClick={confirm=false;picker.launch(null)}){Text(tr("اختيار المجلد","Choose folder"))}},dismissButton={TextButton(onClick={confirm=false}){Text(tr("إلغاء","Cancel"))}})
}
