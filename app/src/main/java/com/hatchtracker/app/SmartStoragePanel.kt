package com.hatchtracker.app

import android.content.Intent
import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.*
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@Composable internal fun SmartStoragePanel(ar:Boolean,mode:String="full",onAccount:()->Unit){
    fun tr(a:String,b:String)=if(ar)a else b
    val c=LocalContext.current;val scope=rememberCoroutineScope()
    val local=remember{LocalSmartStorage(c)}
    val discovery=mode!="setup"
    val setup=mode!="discover"
    var busy by remember{mutableStateOf(false)}
    var localAllowed by remember{mutableStateOf(local.authorized())}
    var localWrite by remember{mutableStateOf(local.writeAuthorized())}
    var localPath by remember{mutableStateOf("")}
    var drivePath by remember{mutableStateOf("")}
    var driveReady by remember{mutableStateOf(false)}
    var localEntries by remember{mutableStateOf(emptyList<SmartBackupEntry>())}
    var driveEntries by remember{mutableStateOf(emptyList<SmartBackupEntry>())}
    var localState by remember{mutableStateOf("")}
    var driveState by remember{mutableStateOf("")}
    var message by remember{mutableStateOf("")}
    var account by remember{mutableStateOf(GoogleAccountSession.current(c))}
    var keyReady by remember{mutableStateOf(false)}
    var keyEdit by remember{mutableStateOf(false)}
    var password by remember{mutableStateOf("")}
    var repeat by remember{mutableStateOf("")}
    var autoLocal by remember{mutableStateOf(SmartStoragePrefs.localAuto(c))}
    var autoDrive by remember{mutableStateOf(SmartStoragePrefs.driveAuto(c))}
    var autoSync by remember{mutableStateOf(SmartStoragePrefs.sync(c))}
    var interval by remember{mutableIntStateOf(SmartStoragePrefs.interval(c))}
    var intervalMenu by remember{mutableStateOf(false)}
    var localTime by remember{mutableLongStateOf(SmartStoragePrefs.localTime(c))}
    var driveTime by remember{mutableLongStateOf(SmartStoragePrefs.driveTime(c))}
    var syncTime by remember{mutableLongStateOf(SmartStoragePrefs.syncTime(c))}
    var syncState by remember{mutableStateOf(SmartStoragePrefs.syncStatus(c))}
    var resolve by remember{mutableStateOf(false)}
    var chooser by remember{mutableStateOf<List<SmartBackupEntry>?>(null)}
    var selected by remember{mutableStateOf<SmartBackupEntry?>(null)}
    var preview by remember{mutableStateOf<BackupArchive.Preview?>(null)}
    var existingRecords by remember{mutableIntStateOf(0)}
    var existingWorkspace by remember{mutableStateOf(false)}
    DisposableEffect(preview){val old=preview;onDispose{old?.close()}}
    fun date(ms:Long)=if(ms==0L)tr("لم يتم بعد","Not yet") else Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"))
    fun failure(e:Exception)=when(e){
        is DriveConsentRequired->tr("اربط Google Drive أو جدّد صلاحية الوصول.","Connect Google Drive or renew access.")
        is SmartStorageConflict->tr("توجد نسخ أو تغييرات متعارضة. بياناتك محفوظة؛ لم يتم استبدالها.","Conflicting versions or edits. Your data was retained; nothing was overwritten.")
        else->tr("تعذرت العملية. تحقق من الاتصال والصلاحيات وكلمة الاستعادة ثم حاول مجددًا.","Could not complete. Check connection, permissions and recovery password, then retry.")
    }
    fun refresh(){
        if(busy)return
        busy=true
        scope.launch{
            try{
                keyReady=withContext(Dispatchers.IO){BackupPasswordVault.get(c)!=null}
                account=GoogleAccountSession.current(c)
                localAllowed=local.authorized();localWrite=local.writeAuthorized()
                try{
                    val found=withContext(Dispatchers.IO){local.list() to local.location()}
                    localEntries=found.first;localPath=found.second.orEmpty();localState=if(!localAllowed&&localEntries.isEmpty())"permission" else if(localEntries.isEmpty())"none" else "found"
                }catch(e:CancellationException){throw e}catch(_:Exception){localState="error";localEntries=emptyList()}
                driveReady=false;driveEntries=emptyList();drivePath=""
                if(account==null){driveState="account"}else if(SmartStoragePrefs.discoveryAllowed(c)){
                    try{
                        val a=requireNotNull(account)
                        val found=withContext(Dispatchers.IO){
                            val drive=DriveSmartStorage.open(c)
                            val revisions=drive.revisions()
                            val entries=(drive.backups()+revisions.map{it.entry}).sortedByDescending{it.modified}
                            Triple(entries,drive.location(),runCatching{WorkspaceMerge.head(revisions)}.isFailure)
                        }
                        check(GoogleAccountSession.current(c)?.uid==a.uid)
                        SmartStoragePrefs.link(c,a.uid)
                        driveReady=true;driveEntries=found.first;drivePath=found.second.orEmpty()
                        driveState=if(found.third)"conflict" else if(driveEntries.isEmpty())"none" else "found"
                    }catch(e:CancellationException){throw e}catch(_:DriveConsentRequired){driveState="permission"}catch(_:SmartStorageConflict){driveState="conflict"}catch(_:Exception){driveState="error"}
                }else driveState="permission"
            }finally{
                autoLocal=SmartStoragePrefs.localAuto(c);autoDrive=SmartStoragePrefs.driveAuto(c);autoSync=SmartStoragePrefs.sync(c)
                localTime=SmartStoragePrefs.localTime(c);driveTime=SmartStoragePrefs.driveTime(c);syncTime=SmartStoragePrefs.syncTime(c);syncState=SmartStoragePrefs.syncStatus(c)
                busy=false
            }
        }
    }
    fun runAction(action:()->Unit){
        if(busy)return
        busy=true;message=""
        scope.launch{try{withContext(Dispatchers.IO){action()};message=tr("اكتملت العملية بنجاح.","Completed successfully.")}
            catch(e:CancellationException){throw e}catch(e:Exception){message=failure(e);if(e is SmartStorageConflict)SmartStoragePrefs.syncStatus(c,"conflict")}
            finally{busy=false;refresh()}}
    }
    val localPicker=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()){uri->
        if(uri!=null)try{
            if(!LocalSmartStorage.supported(uri))throw IllegalArgumentException()
            c.contentResolver.takePersistableUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            message="";refresh()
        }catch(_:Exception){message=tr("اختر مجلد HatchTracker أو مجلد Documents في الذاكرة الداخلية.","Choose HatchTracker or Documents in internal storage.")}
    }
    val authorize=rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()){result->
        busy=false
        if(result.resultCode==Activity.RESULT_OK)try{
            val grant=com.google.android.gms.auth.api.identity.Identity.getAuthorizationClient(c).getAuthorizationResultFromIntent(result.data)
            check(grant.grantedScopes.contains(DriveAuthorization.SCOPE))
            SmartStoragePrefs.allowDiscovery(c);refresh()
        }catch(_:Exception){message=tr("لم تكتمل صلاحية Google Drive.","Google Drive permission was not completed.")}
        else message=tr("يمكنك ربط Drive لاحقًا.","You can connect Drive later.")
    }
    fun connectDrive(){
        if(account==null){onAccount();return}
        if(busy)return
        busy=true;message=""
        scope.launch{var awaiting=false;try{
            val a=requireNotNull(account)
            val grant=withContext(Dispatchers.IO){DriveAuthorization.request(c,a)}
            if(grant.hasResolution()){authorize.launch(IntentSenderRequest.Builder(requireNotNull(grant.pendingIntent).intentSender).build());awaiting=true}
            else{check(grant.grantedScopes.contains(DriveAuthorization.SCOPE));SmartStoragePrefs.allowDiscovery(c)}
        }catch(e:CancellationException){throw e}catch(e:Exception){message=failure(e)}
        finally{if(!awaiting){busy=false;refresh()}}}
    }
    fun choose(entries:List<SmartBackupEntry>){
        if(entries.isEmpty()){message=tr("لم يتم العثور على نسخ محفوظة في المسارات المتاحة.","No saved copies found in accessible folders.");return}
        chooser=entries
    }
    fun inspect(entry:SmartBackupEntry){
        if(busy)return
        if(entry.name.endsWith(".htb")&&!keyReady){chooser=null;message=tr("أدخل كلمة الاستعادة الأصلية أولًا، ثم اختر النسخة مجددًا.","Enter the original recovery password first, then select the copy again.");keyEdit=true;return}
        chooser=null;busy=true;message=""
        scope.launch{try{
            val result=withContext(Dispatchers.IO){SmartStorageCoordinator.inspect(c,entry)}
            val current=try{withContext(Dispatchers.IO){WorkspaceStore(c).read()}}catch(e:Exception){result.close();throw e}
            existingRecords=current.records.size;existingWorkspace=!current.pristine();selected=entry;preview=result
        }catch(e:CancellationException){throw e}catch(e:Exception){message=failure(e)}finally{busy=false}}
    }
    LaunchedEffect(Unit){refresh()}
    LaunchedEffect(Unit){while(true){
        delay(2500)
        localTime=SmartStoragePrefs.localTime(c);driveTime=SmartStoragePrefs.driveTime(c);syncTime=SmartStoragePrefs.syncTime(c);syncState=SmartStoragePrefs.syncStatus(c)
    }}
    if(busy)LinearProgressIndicator(Modifier.fillMaxWidth())
    FormGroup(tr("ذاكرة الهاتف","On this device")){
        Text(localPath.ifBlank{tr("HatchTracker · Documents/HatchTracker","HatchTracker · Documents/HatchTracker")},style=MaterialTheme.typography.bodySmall)
        if(discovery)Text(when(localState){"found"->tr("تم العثور على ","Found ")+localEntries.size+tr(" نسخة"," copies");"none"->tr("لا توجد نسخ في المجلدات المتاحة","No backups in accessible folders");"permission"->tr("اسمح بالوصول لمجلد HatchTracker للبحث","Allow access to HatchTracker to search");"error"->tr("لم يكتمل البحث","Search incomplete");else->tr("جارٍ البحث","Searching")})
        OutlinedButton(enabled=!busy,onClick={localPicker.launch(LocalSmartStorage.initialUri())},modifier=Modifier.fillMaxWidth()){Text(if(localWrite)tr("إتاحة المسار الآخر","Allow another location") else tr("السماح بالوصول للمجلد","Allow folder access"))}
        if(setup)DetailLine(tr("آخر نسخة","Last backup"),date(localTime))
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)){
            if(setup)Button(enabled=!busy&&keyReady&&localWrite,onClick={runAction{SmartStorageCoordinator.backup(c,false)}},modifier=Modifier.weight(1f)){Text(tr("نسخ الآن","Back up now"))}
            if(discovery)OutlinedButton(enabled=!busy&&localEntries.isNotEmpty(),onClick={choose(localEntries)},modifier=Modifier.weight(1f)){Text(tr("استعادة","Restore"))}
        }
        if(setup)Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
            Text(tr("نسخ تلقائي يوميًا","Daily automatic backup"),Modifier.weight(1f))
            Switch(checked=autoLocal,enabled=!busy&&(autoLocal||keyReady&&localWrite),onCheckedChange={v->autoLocal=v;runAction{SmartStoragePrefs.enableLocal(c,v)}})
        }
    }
    FormGroup("Google Drive"){
        Text(drivePath.ifBlank{"My Drive/HatchTracker"},style=MaterialTheme.typography.bodySmall)
        if(driveReady)account?.let{Text(it.email,style=MaterialTheme.typography.bodySmall.copy(textDirection=androidx.compose.ui.text.style.TextDirection.Ltr))}
        if(discovery||!driveReady)Text(when(driveState){"account"->tr("اربط حساب Google للبحث في Drive","Connect a Google account to search Drive");"permission"->tr("يحتاج الوصول إلى ملفات HatchTracker موافقتك","Allow access to HatchTracker files");"found"->tr("تم العثور على ","Found ")+driveEntries.size+tr(" نسخة"," copies");"none"->tr("لا توجد نسخ متاحة للتطبيق","No app-accessible copies");"conflict"->tr("توجد نسخ مختلفة؛ لن يتم استبدال أي بيانات تلقائيًا","Different versions found; no data will be overwritten automatically");"error"->tr("لم يكتمل البحث؛ تحقق من الاتصال","Search incomplete; check connection");else->tr("جارٍ البحث","Searching")})
        if(!driveReady)Button(enabled=!busy,onClick={connectDrive()},modifier=Modifier.fillMaxWidth()){Text(tr("ربط Google Drive","Connect Google Drive"))}
        if(setup)DetailLine(tr("آخر نسخة","Last backup"),date(driveTime))
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)){
            if(setup)Button(enabled=!busy&&driveReady&&keyReady,onClick={runAction{SmartStorageCoordinator.backup(c,true)}},modifier=Modifier.weight(1f)){Text(tr("نسخ الآن","Back up now"))}
            if(discovery)OutlinedButton(enabled=!busy&&driveEntries.isNotEmpty(),onClick={choose(driveEntries)},modifier=Modifier.weight(1f)){Text(tr("استعادة","Restore"))}
        }
        if(setup&&driveReady)Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
            Text(tr("نسخ تلقائي يوميًا","Daily automatic backup"),Modifier.weight(1f))
            Switch(checked=autoDrive,enabled=!busy&&(autoDrive||keyReady),onCheckedChange={v->autoDrive=v;runAction{SmartStoragePrefs.enableDriveBackup(c,v)}})
        }
    }
    if(!keyReady||keyEdit)FormGroup(tr("كلمة الاستعادة","Recovery password")){
        Text(tr("تُشفّر النسخ الجديدة بهذه الكلمة. احتفظ بها لاستخدامها عند تغيير الهاتف؛ لا يمكن استعادتها من التطبيق.","New copies are encrypted with this password. Keep it for a new phone; the app cannot recover it."),style=MaterialTheme.typography.bodySmall)
        if(keyReady)Text(tr("النسخ القديمة تحتاج كلمتها الأصلية. تغيير الكلمة يوقف المزامنة والنسخ التلقائي لحين إعادة تفعيلهما.","Older copies require their original password. Changing it pauses sync and automatic backups until re-enabled."),style=MaterialTheme.typography.bodySmall)
        OutlinedTextField(password,{password=it},label={Text(tr("كلمة الاستعادة","Recovery password"))},singleLine=true,modifier=Modifier.fillMaxWidth(),visualTransformation=PasswordVisualTransformation(),keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Password))
        OutlinedTextField(repeat,{repeat=it},label={Text(tr("تأكيد الكلمة","Confirm password"))},singleLine=true,modifier=Modifier.fillMaxWidth(),visualTransformation=PasswordVisualTransformation(),keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Password))
        Button(enabled=!busy&&password.length in 8..256&&password==repeat,onClick={
            val value=password;password="";repeat="";keyEdit=false
            runAction{SmartStorageCoordinator.changePassword(c,value)}
        },modifier=Modifier.fillMaxWidth()){Text(tr("حفظ كلمة الاستعادة","Save recovery password"))}
    }else TextButton(enabled=!busy,onClick={keyEdit=true}){Text(tr("تغيير كلمة الاستعادة","Change recovery password"))}
    if(setup)FormGroup(tr("المزامنة التلقائية","Automatic synchronization")){
        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
            Column(Modifier.weight(1f)){Text(tr("مزامنة بيانات العمل مع Drive","Sync work data with Drive"));Text(tr("تحفظ التغييرات دون استبدال النسخ المتعارضة.","Conflicting copies are never silently overwritten."),style=MaterialTheme.typography.bodySmall)}
            Switch(checked=autoSync,enabled=!busy&&(autoSync||driveReady&&keyReady),onCheckedChange={v->autoSync=v;runAction{SmartStoragePrefs.enableSync(c,v)}})
        }
        DetailLine(tr("آخر مزامنة","Last sync"),date(syncTime))
        if(syncState=="conflict"||driveState=="conflict"){
            Text(tr("توجد تغييرات متعارضة أو ربط قديم. نسخك محفوظة؛ راجعها قبل الاستمرار.","Conflicting changes or a legacy link. Copies retained; review before continuing."),color=MaterialTheme.colorScheme.error)
            if(driveReady&&keyReady)TextButton(enabled=!busy,onClick={resolve=true}){Text(tr("حل التعارض باعتماد بيانات هذا الجهاز","Resolve using this device"))}
        }
        else if(syncState=="permission")Text(tr("أعد ربط Google Drive لاستكمال المزامنة.","Reconnect Drive to continue syncing."))
        else if(syncState=="pending")Text(tr("المزامنة في الانتظار. بياناتك المحلية محفوظة.","Sync pending. Local data retained."))
        Row(verticalAlignment=Alignment.CenterVertically){
            Text(tr("تكرار المزامنة","Sync interval"),Modifier.weight(1f))
            Box{
                TextButton(onClick={intervalMenu=true}){Text(when(interval){15->tr("15 دقيقة","15 minutes");30->tr("30 دقيقة","30 minutes");360->tr("6 ساعات","6 hours");else->tr("ساعة","1 hour")})}
                DropdownMenu(expanded=intervalMenu,onDismissRequest={intervalMenu=false}){
                    listOf(15,30,60,360).forEach{m->DropdownMenuItem(text={Text(if(m>=60)(m/60).toString()+tr(" ساعة"," h") else m.toString()+tr(" دقيقة"," min"))},onClick={intervalMenu=false;interval=m;runAction{SmartStoragePrefs.setInterval(c,m)}})}
                }
            }
        }
        Text(tr("قد يؤخر الهاتف المزامنة في الخلفية. يمكنك تشغيلها في أي وقت.","Android may defer background sync. You can run it anytime."),style=MaterialTheme.typography.bodySmall)
        OutlinedButton(enabled=!busy&&driveReady&&keyReady,onClick={runAction{SmartStorageCoordinator.sync(c)}},modifier=Modifier.fillMaxWidth()){Text(tr("مزامنة الآن","Sync now"))}
        if(driveReady)TextButton(enabled=!busy,onClick={runAction{SmartStoragePrefs.unlink(c)}}){Text(tr("فصل Google Drive","Disconnect Google Drive"))}
    }
    if(discovery)OutlinedButton(enabled=!busy,onClick={refresh()},modifier=Modifier.fillMaxWidth()){Text(tr("البحث مرة أخرى","Search again"))}
    if(message.isNotBlank())Text(message,style=MaterialTheme.typography.bodySmall)
    if(resolve)AlertDialog(onDismissRequest={resolve=false},title={Text(tr("اعتماد بيانات هذا الجهاز؟","Use this device’s data?"))},text={Text(tr("سيتم اعتماد بيانات هذا الجهاز كنسخة مشتركة جديدة بعد التحقق من النسخ المتعارضة. ستظل النسخ السابقة محفوظة في Drive ويمكن استعادتها. يمكنك إلغاء العملية واختيار نسخة أخرى أولًا.","This device becomes the new shared version after verifying conflicting copies. Previous Drive copies remain available to restore. You can cancel and choose a different copy first."))},confirmButton={TextButton(onClick={resolve=false;runAction{SmartStorageCoordinator.resolveWithLocal(c)}}){Text(tr("اعتماد","Confirm"))}},dismissButton={TextButton(onClick={resolve=false}){Text(tr("إلغاء","Cancel"))}})
    chooser?.let{entries->AlertDialog(onDismissRequest={chooser=null},title={Text(tr("اختر النسخة","Choose a copy"))},text={
        Column(Modifier.heightIn(max=360.dp).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(4.dp)){
            entries.forEach{entry->TextButton(onClick={inspect(entry)},modifier=Modifier.fillMaxWidth()){
                Column(Modifier.fillMaxWidth()){Text(date(entry.modified),style=MaterialTheme.typography.titleSmall);Text(entry.path,style=MaterialTheme.typography.bodySmall);Text(if(entry.revision!=null)tr("نسخة مزامنة","Sync copy") else tr("نسخة احتياطية","Backup"),style=MaterialTheme.typography.labelSmall)}
            };HorizontalDivider()}
        }
    },confirmButton={TextButton(onClick={chooser=null}){Text(tr("إلغاء","Cancel"))}})}
    preview?.let{p->AlertDialog(onDismissRequest={if(!busy){preview=null;selected=null}},title={Text(tr("استعادة بياناتك؟","Restore your data?"))},text={
        Column(verticalArrangement=Arrangement.spacedBy(6.dp)){
            Text(tr("السجلات: ","Records: ")+p.workspace.records.size)
            Text(tr("المرفقات: ","Attachments: ")+p.workspace.attachments.size)
            selected?.let{Text(it.path,style=MaterialTheme.typography.bodySmall)}
            if(existingWorkspace)Text(tr("توجد بيانات حالية ("+existingRecords+" سجل). سيتم حفظ نسخة منها قبل الاستبدال وإيقاف المزامنة التلقائية.","Current data exists ("+existingRecords+" records). A recovery copy is saved before replacement, and auto-sync is paused."))
        }
    },confirmButton={TextButton(enabled=!busy,onClick={
        val entry=selected?:return@TextButton
        busy=true;message=""
        scope.launch{try{withContext(Dispatchers.IO){SmartStorageCoordinator.restore(c,entry,p,existingWorkspace)};preview=null;selected=null;message=tr("تمت استعادة بياناتك.","Your data has been restored.")}
            catch(e:CancellationException){throw e}catch(e:Exception){message=failure(e);preview=null;selected=null}
            finally{busy=false;refresh()}}
    }){Text(if(existingWorkspace)tr("حفظ الحالية واستعادة","Preserve and restore") else tr("استعادة","Restore"))}},dismissButton={TextButton(enabled=!busy,onClick={preview=null;selected=null}){Text(tr("إلغاء","Cancel"))}})}
}
