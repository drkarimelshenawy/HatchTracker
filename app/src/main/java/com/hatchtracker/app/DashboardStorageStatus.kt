package com.hatchtracker.app
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.*
@Composable fun DashboardStorageStatus(ar:Boolean){
    val c=LocalContext.current
    fun tr(a:String,b:String)=if(ar)a else b
    var status by remember{mutableStateOf("")}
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
            withContext(Dispatchers.Main){status=SyncWorker.status(c);pending=n;bound=m.bound()!=null&&m.matchesSelection(p.excel);excelDrive=p.excel.target==StorageTarget.DRIVE;mediaDrive=p.attachments.target==StorageTarget.DRIVE}
        }}catch(e:CancellationException){throw e}catch(e:Exception){status="error"}
        delay(2000)
    }}
    OutlinedCard(Modifier.fillMaxWidth()){Column(Modifier.padding(14.dp),verticalArrangement=Arrangement.spacedBy(6.dp)){
        Text(tr("حالة التخزين","Storage status"),style=MaterialTheme.typography.titleMedium)
        Text("Excel: "+if(!excelDrive)tr("محلي","Local") else if(bound)tr("ملف مرتبط","Linked workbook") else tr("مطلوب الربط","Link required"))
        Text(tr("المرفقات: ","Attachments: ")+if(mediaDrive)tr("مزود الملفات","Document provider") else tr("محلي","Local"))
        if(pending>0)Text(tr("مرفقات معلقة: ","Pending attachments: ")+pending)
        Text(when(if(pending>0&&status!="running")"pending" else status){"provider"->tr("تحقق المزود؛ الرفع السحابي غير مؤكد","Provider verified; cloud upload unconfirmed");"pending"->tr("عمليات معلقة؛ البيانات المحلية محفوظة","Pending operations; local data retained");"running"->tr("جارٍ الحفظ","Saving");"local"->tr("تم تحديث النسخة المحلية","Local copy updated");"error"->tr("تعذر قراءة الحالة","Status unavailable");else->tr("لم يتم التحقق بعد","Not verified yet")})
        if(status=="pending"||pending>0)TextButton(onClick={SyncWorker.enqueue(c)}){Text(tr("إعادة المحاولة","Retry"))}
    }}
}
