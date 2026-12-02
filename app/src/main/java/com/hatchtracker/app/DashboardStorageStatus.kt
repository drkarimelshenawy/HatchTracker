package com.hatchtracker.app
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.*
@Composable fun DashboardStorageStatus(ar:Boolean){
    val c=LocalContext.current
    fun tr(a:String,b:String)=if(ar)a else b
    var status by remember{mutableStateOf("")}
    var cloudStatus by remember{mutableStateOf("")}
    var lastSync by remember{mutableLongStateOf(0)}
    var pending by remember{mutableIntStateOf(0)}
    var bound by remember{mutableStateOf(false)}
    var excelDrive by remember{mutableStateOf(false)}
    var mediaDrive by remember{mutableStateOf(false)}
    LaunchedEffect(Unit){while(true){
        try{withContext(Dispatchers.IO){
            val p=LocalStore(c).read();val tree=p.attachments.treeUri
            val w=WorkspaceStore(c).read()
            val engine=AttachmentStore(c)
            val n=w.attachments.count{!engine.file(it).isFile||engine.file(it).length()!=it.size||(p.attachments.target==StorageTarget.DRIVE&&(tree==null||it.verifiedTree!=tree))}
            val m=MasterWorkbook(c)
            withContext(Dispatchers.Main){status=SyncWorker.status(c);cloudStatus=if(SmartStoragePrefs.driveLinked(c))SmartStoragePrefs.syncStatus(c) else "";lastSync=if(SmartStoragePrefs.driveLinked(c))SmartStoragePrefs.syncTime(c) else 0;pending=n;bound=m.bound()!=null&&m.matchesSelection(p.excel);excelDrive=p.excel.target==StorageTarget.DRIVE;mediaDrive=p.attachments.target==StorageTarget.DRIVE}
        }}catch(e:CancellationException){throw e}catch(e:Exception){status="error"}
        delay(2000)
    }}
    Row(Modifier.fillMaxWidth().padding(vertical=4.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(6.dp)){
        Icon(painterResource(R.drawable.ht_storage),null,Modifier.size(18.dp),tint=MaterialTheme.colorScheme.primary)
        Text(when{
            status=="running"->tr("جارٍ الحفظ","Saving")
            pending>0||status=="pending"->tr("محفوظ محليًا؛ توجد عمليات معلقة","Saved locally; pending tasks")
            status=="provider"->tr("محفوظ في المجلد؛ الرفع السحابي غير مؤكد","Saved to folder; cloud upload unconfirmed")
            status=="local"->tr("محفوظ محليًا","Saved locally")
            else->tr("حالة الحفظ غير مؤكدة","Save status unconfirmed")
        },Modifier.weight(1f),style=MaterialTheme.typography.bodySmall)
        if(status=="pending"||pending>0)TextButton(onClick={SyncWorker.enqueue(c)}){Text(tr("إعادة المحاولة","Retry"))}
    }
    if(cloudStatus=="conflict"||cloudStatus=="permission"||cloudStatus=="pending")Text(tr("المزامنة السحابية تحتاج مراجعة","Cloud sync needs attention"),style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.error)
    else if(lastSync>0)Text(tr("آخر مزامنة مؤكدة: ","Last verified sync: ")+java.time.Instant.ofEpochMilli(lastSync).atZone(java.time.ZoneId.systemDefault()).format(java.time.format.DateTimeFormatter.ofPattern("dd/MM HH:mm")),style=MaterialTheme.typography.labelSmall)
}
@Composable private fun StorageLine(label:String,value:String,icon:Int){
    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)){
        Icon(painterResource(icon),null,Modifier.size(22.dp),tint=MaterialTheme.colorScheme.primary)
        Text(label,Modifier.weight(1f),style=MaterialTheme.typography.bodyMedium)
        Surface(shape=androidx.compose.foundation.shape.RoundedCornerShape(8.dp),color=MaterialTheme.colorScheme.primaryContainer){Text(value,Modifier.padding(horizontal=9.dp,vertical=5.dp),style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.onPrimaryContainer)}
    }
}
