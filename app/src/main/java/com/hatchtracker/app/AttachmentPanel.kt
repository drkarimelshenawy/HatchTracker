package com.hatchtracker.app
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.FileProvider
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import android.graphics.BitmapFactory
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

@Composable fun AttachmentPanel(w:Workspace,r:Hatch,ar:Boolean,busy:Boolean,save:(Workspace)->Unit,back:()->Unit,error:(String)->Unit,reload:(Workspace)->Unit){
    fun tr(a:String,b:String)=if(ar)a else b
    val context=LocalContext.current
    val scope=rememberCoroutineScope()
    val engine=remember{AttachmentStore(context)}
    var running by remember{mutableStateOf(false)}
    var remove by remember{mutableStateOf<Attachment?>(null)}
    var capturePath by rememberSaveable{mutableStateOf("")}
    var status by remember{mutableStateOf("")}
    var noting by remember{mutableStateOf<Attachment?>(null)}
    var note by remember{mutableStateOf("")}
    var viewing by remember{mutableStateOf<Attachment?>(null)}
    BackHandler(enabled=running||busy){}
    fun stage(uris:List<Uri>){
        if(uris.isEmpty()||running||busy)return
        running=true
        scope.launch{try{
            var failures=0
            var duplicates=0
            var added=0
            val store=WorkspaceStore(context)
            for(uri in uris){
                try{
                    val result=withContext(Dispatchers.IO){
                        val a=engine.stage(uri,r)
                        val current=store.appendAttachment(a)
                        val accepted=current.attachments.any{it.id==a.id}
                        // Only discard the newly staged, unreferenced duplicate, never an existing file.
                        if(!accepted){
                            val existing=current.attachments.first{it.recordId==a.recordId&&it.sha256==a.sha256&&it.size==a.size}
                            engine.retainDuplicate(existing,a)
                        }
                        current to accepted
                    }
                    reload(result.first)
                    if(result.second)added++ else duplicates++
                }catch(e:kotlinx.coroutines.CancellationException){throw e}
                catch(e:Exception){failures++}
            }
            status=tr("تمت الإضافة: ","Added: ")+added+" · "+tr("مكرر: ","Duplicates: ")+duplicates+" · "+tr("تعذر: ","Failed: ")+failures
            if(failures>0)error(tr("تعذر حفظ بعض المرفقات. تم الاحتفاظ بالمرفقات التي نجح حفظها.","Some attachments failed. Successfully saved attachments were retained."))
        }catch(e:Exception){error(e.localizedMessage?:"Attachment staging failed")}finally{running=false}}
    }
    val picker=rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()){stage(it)}
    val camera=rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()){ok->
        if(ok&&capturePath.isNotBlank()){
            val f=File(context.cacheDir,"camera/"+capturePath)
            stage(listOf(FileProvider.getUriForFile(context,context.packageName+".files",f)))
        }
        capturePath=""
    }
    PageHeading(tr("مرفقات الهاتش","Hatch attachments")+" — "+w.hatchName(r),tr("الصور والملفات المرتبطة بالسجل","Images and documents linked to this record"))
    Text(tr("تُحفظ المرفقات تلقائيًا.","Attachments are saved automatically."),style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)){
    Button(enabled=!busy&&!running,onClick={picker.launch(arrayOf("image/*","application/pdf"))},modifier=Modifier.weight(1f),shape=androidx.compose.foundation.shape.RoundedCornerShape(12.dp)){Text(tr("صور أو PDF","Images or PDF"))}
    OutlinedButton(enabled=!busy&&!running,onClick={
        try{val dir=File(context.cacheDir,"camera");check(dir.isDirectory||dir.mkdirs());capturePath=UUID.randomUUID().toString()+".jpg";val f=File(dir,capturePath);camera.launch(FileProvider.getUriForFile(context,context.packageName+".files",f))}
        catch(e:Exception){error(e.localizedMessage?:"Camera unavailable")}
    },modifier=Modifier.weight(1f),shape=androidx.compose.foundation.shape.RoundedCornerShape(12.dp)){Text(tr("التقاط صورة","Capture photo"))}
    }
    val tree=LocalStore(context).read().attachments.treeUri
    val rows=w.attachments.filter{it.recordId==r.id}
    if(tree!=null&&rows.any{it.verifiedTree!=tree}&&SyncWorker.status(context)=="pending")OutlinedButton(enabled=!busy&&!running,onClick={
        running=true;status=""
        scope.launch{try{
            val synced=withContext(Dispatchers.IO){rows.map{
                check(LocalStore(context).read().attachments.treeUri==tree){"Attachment destination changed"}
                if(!engine.file(it).exists())engine.recover(it,Uri.parse(tree)) else if(it.verifiedTree==tree)it else engine.sync(it,Uri.parse(tree))
            }}
            val byId=synced.associateBy{it.id}
            save(w.copy(attachments=w.attachments.map{byId[it.id]?:it}))
            status=tr("تم حفظ الملفات في المجلد. لم يتأكد اكتمال الرفع إلى Drive.","Saved to folder. Drive upload not confirmed.")
        }catch(e:Exception){error(e.localizedMessage?:"Sync pending")}finally{running=false}}
    },modifier=Modifier.fillMaxWidth()){Text(tr("إعادة المحاولة","Retry"))}
    SectionTitle(tr("المرفقات","Attachments")+" ("+rows.size+")")
    if(rows.isEmpty())FormGroup(tr("لا توجد مرفقات","No attachments")){Text(tr("اختر صورًا أو التقط صورة للبدء.","Select files or capture a photo to get started."),style=MaterialTheme.typography.bodySmall)}
    rows.forEach{a->Card(Modifier.fillMaxWidth(),colors=CardDefaults.cardColors(containerColor=MaterialTheme.colorScheme.surface)){Column(Modifier.padding(12.dp)){
        Row(Modifier.fillMaxWidth(),verticalAlignment=androidx.compose.ui.Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)){
        AttachmentThumbnail(a,engine){viewing=a}
        Column(Modifier.weight(1f)){
        Text(if(a.name.substringBeforeLast(".").matches(Regex("[0-9a-fA-F-]{36}"))) (if(a.mime=="application/pdf")tr("مستند","Document") else tr("صورة","Photo"))+" "+(rows.indexOf(a)+1) else a.name,style=MaterialTheme.typography.titleMedium,maxLines=2)
        if(a.notes.isNotBlank())Text(a.notes,style=MaterialTheme.typography.bodySmall)
        Text(if(tree!=null&&a.verifiedTree==tree)tr("محفوظ في المجلد","Saved to folder") else if(tree!=null)tr("محلي — معلق","Local — pending") else tr("محفوظ على الجهاز","Saved on device"),style=MaterialTheme.typography.labelSmall)
        TextButton(enabled=!busy&&!running,onClick={noting=a;note=a.notes}){Text(tr("ملاحظات","Notes"))}
        }} 
        Row{
            TextButton(enabled=!running,onClick={
                running=true;scope.launch{try{
                    val f=withContext(Dispatchers.IO){engine.verified(a)}
                    val uri=FileProvider.getUriForFile(context,context.packageName+".files",f)
                    val i=Intent(Intent.ACTION_VIEW).setDataAndType(uri,a.mime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    context.startActivity(i)
                }catch(e:Exception){error(e.localizedMessage?:"No viewer")}finally{running=false}}
            }){Text(tr("فتح","Open"))}
            TextButton(enabled=!running,onClick={
                running=true;scope.launch{try{
                    val f=withContext(Dispatchers.IO){engine.verified(a)}
                    val uri=FileProvider.getUriForFile(context,context.packageName+".files",f)
                    context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType(a.mime).putExtra(Intent.EXTRA_STREAM,uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),null))
                }catch(e:Exception){error(e.localizedMessage?:"Share failed")}finally{running=false}}
            }){Text(tr("مشاركة","Share"))}
            TextButton(enabled=!busy&&!running,onClick={remove=a}){Text(tr("إزالة","Remove"))}
        }
    }}}
    noting?.let{a->AlertDialog(onDismissRequest={noting=null},title={Text(tr("ملاحظات المرفق","Attachment notes"))},
        text={OutlinedTextField(note,{if(it.length<=4000)note=it},label={Text(tr("الملاحظات","Notes"))},modifier=Modifier.fillMaxWidth())},
        confirmButton={TextButton(enabled=!busy,onClick={save(w.noteAttachment(a.id,note));noting=null}){Text(tr("حفظ","Save"))}},
        dismissButton={TextButton(onClick={noting=null}){Text(tr("إلغاء","Cancel"))}})}
    viewing?.let{a->if(a.mime=="application/pdf")PdfAttachmentPreview(a,ar,engine){viewing=null} else AttachmentPreview(a,ar,engine){viewing=null}}
    if(status.isNotEmpty())Text(status)
    if(running)LinearProgressIndicator(Modifier.fillMaxWidth())
    Button(enabled=!busy&&!running,onClick=back,modifier=Modifier.fillMaxWidth()){Text(tr("تم","Done"))}
    remove?.let{a->AlertDialog(onDismissRequest={remove=null},title={Text(tr("إزالة مرجع المرفق؟","Remove attachment reference?"))},text={Text(a.name)},confirmButton={TextButton(onClick={save(w.copy(attachments=w.attachments.filterNot{it.id==a.id}));remove=null}){Text(tr("إزالة","Remove"))}},dismissButton={TextButton(onClick={remove=null}){Text(tr("إلغاء","Cancel"))}})}
}

@Composable private fun AttachmentPreview(a:Attachment,ar:Boolean,engine:AttachmentStore,close:()->Unit){
    var bitmap by remember(a.id){mutableStateOf<android.graphics.Bitmap?>(null)}
    var failed by remember(a.id){mutableStateOf(false)}
    LaunchedEffect(a.id){
        try{
            bitmap=withContext(Dispatchers.IO){
                val f=engine.verified(a)
                val bounds=BitmapFactory.Options().apply{inJustDecodeBounds=true}
                BitmapFactory.decodeFile(f.absolutePath,bounds)
                require(bounds.outWidth>0&&bounds.outHeight>0)
                var sample=1
                while(maxOf(bounds.outWidth,bounds.outHeight)/sample>1600)sample*=2
                BitmapFactory.decodeFile(f.absolutePath,BitmapFactory.Options().apply{inSampleSize=sample})?:error("Image unavailable")
            }
        }catch(e:kotlinx.coroutines.CancellationException){throw e}catch(e:Exception){failed=true}
    }
    AlertDialog(onDismissRequest=close,title={Text(a.name,maxLines=2)},text={
        val b=bitmap
        when{b!=null->Image(b.asImageBitmap(),a.name,Modifier.fillMaxWidth().heightIn(max=320.dp),contentScale=ContentScale.Fit)
        failed->Text(if(ar)"تعذر عرض الصورة؛ تحقق من التخزين." else "Image unavailable; check storage.")
        else->CircularProgressIndicator()}
    },confirmButton={TextButton(onClick=close){Text(if(ar)"إغلاق" else "Close")}})
}

/** Render only one bounded page at a time. The verified original remains untouched. */
@Composable private fun PdfAttachmentPreview(a:Attachment,ar:Boolean,engine:AttachmentStore,close:()->Unit){
    var page by remember(a.id){mutableIntStateOf(0)}
    var count by remember(a.id){mutableIntStateOf(0)}
    var bitmap by remember(a.id,page){mutableStateOf<android.graphics.Bitmap?>(null)}
    var failed by remember(a.id,page){mutableStateOf(false)}
    LaunchedEffect(a.id,page){
        try{
            val result=withContext(Dispatchers.IO){
                val file=engine.verified(a)
                val fd=android.os.ParcelFileDescriptor.open(file,android.os.ParcelFileDescriptor.MODE_READ_ONLY)
                val renderer=try{android.graphics.pdf.PdfRenderer(fd)}catch(e:Exception){fd.close();throw e}
                renderer.use{r->
                    require(r.pageCount>0&&page in 0 until r.pageCount)
                    r.openPage(page).use{p->
                        val scale=minOf(1.5f,1400f/maxOf(p.width,p.height))
                        val bmp=android.graphics.Bitmap.createBitmap((p.width*scale).toInt().coerceAtLeast(1),(p.height*scale).toInt().coerceAtLeast(1),android.graphics.Bitmap.Config.ARGB_8888)
                        bmp.eraseColor(android.graphics.Color.WHITE)
                        try{p.render(bmp,null,null,android.graphics.pdf.PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);bmp to r.pageCount}
                        catch(e:Exception){bmp.recycle();throw e}
                    }
                }
            }
            bitmap=result.first;count=result.second
        }catch(e:kotlinx.coroutines.CancellationException){throw e}catch(e:Exception){failed=true}
    }
    AlertDialog(onDismissRequest=close,title={Text(a.name,maxLines=2)},text={
        Column(verticalArrangement=Arrangement.spacedBy(8.dp)){
            val b=bitmap
            when{b!=null->Image(b.asImageBitmap(),a.name,Modifier.fillMaxWidth().heightIn(max=320.dp),contentScale=ContentScale.Fit)
                failed->Text(if(ar)"تعذر عرض PDF؛ جرّب فتح الملف خارجيًا." else "PDF preview unavailable; try an external viewer.")
                else->CircularProgressIndicator()}
            if(count>0)Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){
                TextButton(enabled=page>0,onClick={page--}){Text(if(ar)"السابق" else "Previous")}
                Text((page+1).toString()+" / "+count)
                TextButton(enabled=page+1<count,onClick={page++}){Text(if(ar)"التالي" else "Next")}
            }
        }
    },confirmButton={TextButton(onClick=close){Text(if(ar)"إغلاق" else "Close")}})
}

@Composable private fun AttachmentThumbnail(a:Attachment,engine:AttachmentStore,onClick:()->Unit){
    var bitmap by remember(a.id){mutableStateOf<android.graphics.Bitmap?>(null)}
    LaunchedEffect(a.id){
        if(a.mime.startsWith("image/"))bitmap=withContext(Dispatchers.IO){runCatching{
            val file=engine.verified(a)
            val bounds=BitmapFactory.Options().apply{inJustDecodeBounds=true}
            BitmapFactory.decodeFile(file.absolutePath,bounds)
            var sample=1
            while(maxOf(bounds.outWidth,bounds.outHeight)/sample>240)sample*=2
            BitmapFactory.decodeFile(file.absolutePath,BitmapFactory.Options().apply{inSampleSize=sample})
        }.getOrNull()}
    }
    Surface(onClick=onClick,modifier=Modifier.size(76.dp),shape=androidx.compose.foundation.shape.RoundedCornerShape(10.dp),color=MaterialTheme.colorScheme.primaryContainer){
        Box(contentAlignment=androidx.compose.ui.Alignment.Center){
            val b=bitmap
            if(b!=null)Image(b.asImageBitmap(),a.name,Modifier.fillMaxSize(),contentScale=ContentScale.Crop)
            else if(a.mime=="application/pdf")Text("PDF",style=MaterialTheme.typography.titleSmall)
            else Text("IMG",style=MaterialTheme.typography.titleSmall)
        }
    }
}
