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

@Composable internal fun SmartStoragePanel(ar:Boolean,mode:String="full",onAccount:()->Unit,onStorageChanged:()->Unit={}){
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
    var driveReadable by remember{mutableStateOf(false)}
    var legacyLink by remember{mutableStateOf(SmartStorageCoordinator.legacyActive(c))}
    var localRestoreChooser by remember{mutableStateOf(false)}
    var migrationNext by remember{mutableStateOf<(() -> Unit)?>(null)}
    var pendingDriveUid by androidx.compose.runtime.saveable.rememberSaveable{mutableStateOf<String?>(null)}
    var migrateConfirm by remember{mutableStateOf(false)}
    var keyAction by remember{mutableStateOf<(() -> Unit)?>(null)}
    var afterLocalGrant by remember{mutableStateOf<(() -> Unit)?>(null)}
    var localBackupState by remember{mutableStateOf(SmartStoragePrefs.status(c,false))}
    var driveBackupState by remember{mutableStateOf(SmartStoragePrefs.status(c,true))}
    var restoreKeyEntry by remember{mutableStateOf<SmartBackupEntry?>(null)}
    var driveFailure by remember{mutableStateOf("")}
    var lastDiagnostic by remember{mutableStateOf(SmartStoragePrefs.driveDiagnostic(c))}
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
    fun serviceMessage(kind:DriveFailureKind)=when(kind){
        DriveFailureKind.CONFIGURATION->tr("خدمة Google Drive تحتاج إعدادًا من مطوّر التطبيق؛ لا يلزم إعادة تسجيل الدخول.","Drive needs developer configuration; signing in again will not help.")
        DriveFailureKind.QUOTA->tr("مساحة Google Drive ممتلئة. أفرغ مساحة ثم أعد المحاولة.","Google Drive storage is full. Free space and retry.")
        DriveFailureKind.THROTTLED->tr("خدمة Drive مشغولة مؤقتًا. أعد المحاولة لاحقًا.","Drive is temporarily busy. Try again later.")
        DriveFailureKind.FORBIDDEN->tr("لا توجد صلاحية كتابة أو قراءة في هذا المجلد. راجع صلاحيات Drive.","This folder is not readable or writable. Review Drive permissions.")
        DriveFailureKind.NOT_FOUND->tr("المجلد أو الملف غير متاح. ابحث مرة أخرى.","The folder or file is unavailable. Search again.")
        DriveFailureKind.NETWORK->tr("تعذر الاتصال بـ Google Drive. بياناتك على الهاتف محفوظة.","Could not reach Google Drive. Your device data is retained.")
        else->tr("تعذر إكمال طلب Google Drive. حاول مجددًا.","Google Drive request could not be completed. Retry.")
    }
    fun failure(e:Exception)=when(e){
        is DriveServiceFailure->serviceMessage(e.kind)+"\n"+e.diagnostic()
        is DriveAuthorizationFailure->tr("تعذر منح إذن Google Drive.","Google Drive authorization failed.")+"\n"+e.diagnostic()
        is DriveAccountMismatch->tr("حساب Drive مختلف عن حساب Google داخل التطبيق. استخدم الحساب نفسه.","Drive account differs from the signed-in Google account. Use the same account.")
        is LegacyStorageLink->tr("يلزم حفظ نسخة من بياناتك قبل تغيير الربط السابق.","Save a copy of your data before changing the previous link.")
        is javax.crypto.AEADBadTagException->tr("كلمة الاستعادة غير صحيحة أو النسخة تالفة. لم تُغيّر بياناتك.","Incorrect recovery password or damaged backup. Your data was not changed.")
        is java.net.UnknownHostException,is java.net.SocketTimeoutException->serviceMessage(DriveFailureKind.NETWORK)
        is SecurityException->tr("صلاحية المجلد غير متاحة. امنح الوصول مرة أخرى.","Folder access is unavailable. Grant access again.")
        is com.google.android.gms.common.api.ApiException->tr("تعذر منح إذن Google Drive.","Google Drive authorization failed.")+"\nGOOGLE-AUTH / "+e.statusCode
        is DriveConsentRequired->tr("اربط Google Drive أو جدّد صلاحية الوصول.","Connect Google Drive or renew access.")
        is SmartStorageConflict->tr("توجد نسخ أو تغييرات متعارضة. بياناتك محفوظة؛ لم يتم استبدالها.","Conflicting versions or edits. Your data was retained; nothing was overwritten.")
        else->tr("تعذرت العملية. تحقق من الاتصال والصلاحيات وكلمة الاستعادة ثم حاول مجددًا.","Could not complete. Check connection, permissions and recovery password, then retry.")
    }
    fun refresh(connect:Boolean=false,grantToken:String?=null,grantUid:String?=null){
        if(busy)return
        busy=true
        scope.launch{
            try{
                keyReady=withContext(Dispatchers.IO){BackupPasswordVault.get(c)!=null}
                account=GoogleAccountSession.current(c)
                localAllowed=local.authorized();localWrite=local.writeAuthorized();legacyLink=SmartStorageCoordinator.legacyActive(c)
                try{
                    val found=withContext(Dispatchers.IO){
                        val path=if(setup&&local.writeAuthorized())local.prepare() else local.location()
                        local.list() to path
                    }
                    localEntries=found.first;localPath=found.second.orEmpty();localState=if(!localAllowed&&localEntries.isEmpty())"permission" else if(localEntries.isEmpty())"none" else "found"
                }catch(e:CancellationException){throw e}catch(_:Exception){localState="error";localEntries=emptyList();localPath=""}
                driveReady=false;driveReadable=false;driveEntries=emptyList();drivePath="";driveFailure=""
                if(account==null){driveState="account"}else if(SmartStoragePrefs.discoveryAllowed(c)){
                    try{
                        val a=requireNotNull(account)
                        val found=withContext(Dispatchers.IO){SmartStorageCoordinator.withStorageLock{
                            val drive=if(grantToken!=null){check(grantUid==a.uid);DriveSmartStorage.openAuthorized(c,a,grantToken)}else DriveSmartStorage.open(c)
                            val revisions=drive.revisions()
                            val entries=(drive.backups()+revisions.map{it.entry}).sortedByDescending{it.modified}
                            val location=drive.location()
                            val verified=runCatching{drive.verifyLayout(connect)}
                            DriveDiscovery(entries,location,runCatching{WorkspaceMerge.head(revisions)}.isFailure,verified)
                        }}
                        check(GoogleAccountSession.current(c)?.uid==a.uid)
                        // A readable account may restore even before a writable folder is ready.
                        if(found.verified.getOrNull()!=null){SmartStoragePrefs.link(c,a.uid);SmartStoragePrefs.driveDiagnostic(c,null)}
                        driveReadable=true;driveEntries=found.entries;drivePath=found.verified.getOrNull()?.path?:found.path.orEmpty()
                        driveReady=found.verified.getOrNull()!=null
                        driveState=if(found.conflict)"conflict" else if(driveReady)"ready" else if(found.verified.isFailure)"error" else "setup"
                        found.verified.exceptionOrNull()?.let{if(it is Exception){driveFailure=failure(it);SmartStoragePrefs.driveDiagnostic(c,it)}}
                    }catch(e:CancellationException){throw e}catch(e:DriveConsentRequired){driveState="permission";driveFailure=failure(e)}catch(e:SmartStorageConflict){driveState="conflict";driveFailure=failure(e)}catch(e:Exception){driveState="error";driveFailure=failure(e);SmartStoragePrefs.driveDiagnostic(c,e)}
                }else driveState="permission"
            }finally{
                autoLocal=SmartStoragePrefs.localAuto(c);autoDrive=SmartStoragePrefs.driveAuto(c);autoSync=SmartStoragePrefs.sync(c)
                localTime=SmartStoragePrefs.localTime(c);driveTime=SmartStoragePrefs.driveTime(c);syncTime=SmartStoragePrefs.syncTime(c);syncState=SmartStoragePrefs.syncStatus(c)
                busy=false
            }
        }
    }
    fun runAction(success:String=tr("اكتملت العملية.","Completed."),action:()->Unit){
        if(busy)return
        busy=true;message=""
        scope.launch{try{withContext(Dispatchers.IO){action()};message=success}
            catch(e:CancellationException){throw e}catch(e:Exception){message=failure(e);if(e is SmartStorageConflict)SmartStoragePrefs.syncStatus(c,"conflict")}
            finally{busy=false;refresh()}}
    }
    fun withKey(action:()->Unit){if(keyReady)action() else{keyAction=action;keyEdit=true;password="";repeat=""}}
    val localPicker=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()){uri->
        val next=afterLocalGrant;afterLocalGrant=null
        if(uri!=null)try{
            if(!LocalSmartStorage.supported(uri))throw IllegalArgumentException()
            c.contentResolver.takePersistableUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            busy=true;message=""
            scope.launch{try{localPath=withContext(Dispatchers.IO){local.prepare()};localAllowed=local.authorized();localWrite=local.writeAuthorized();busy=false;if(next!=null)next() else{message=tr("تم تجهيز مجلد النسخ المحلي.","Local backup folder is ready.");refresh()}}
                catch(e:CancellationException){throw e}catch(e:Exception){busy=false;message=failure(e);refresh()}}
        }catch(_:Exception){message=tr("اختر مجلد HatchTracker أو مجلد Documents في الذاكرة الداخلية.","Choose HatchTracker or Documents in internal storage.")}
    }
    fun withLocal(action:()->Unit){
        if(localWrite&&localPath.isNotBlank()){action();return}
        if(local.writeAuthorized()){
            busy=true;scope.launch{try{localPath=withContext(Dispatchers.IO){local.prepare()};localAllowed=true;localWrite=true;busy=false;action()}
                catch(e:CancellationException){throw e}catch(_:Exception){busy=false;afterLocalGrant=action;localPicker.launch(LocalSmartStorage.initialUri())}}
        }else{afterLocalGrant=action;localPicker.launch(LocalSmartStorage.initialUri())}
    }
    val authorize=rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()){result->
        busy=false
        val uid=pendingDriveUid;pendingDriveUid=null
        if(result.resultCode==Activity.RESULT_OK)try{
            val grant=com.google.android.gms.auth.api.identity.Identity.getAuthorizationClient(c).getAuthorizationResultFromIntent(result.data)
            check(uid!=null&&GoogleAccountSession.current(c)?.uid==uid)
            val token=DriveAuthorization.grantedToken(grant)
            SmartStoragePrefs.allowDiscovery(c);refresh(true,token,uid)
        }catch(e:Exception){message=failure(e)}
        else message=tr("يمكنك ربط Drive لاحقًا.","You can connect Drive later.")
    }
    fun connectDrive(){
        if(account==null){onAccount();return}
        if(busy)return
        busy=true;message=""
        scope.launch{var awaiting=false;try{
            val a=requireNotNull(account)
            val grant=withContext(Dispatchers.IO){DriveAuthorization.request(c,a)}
            if(grant.hasResolution()){pendingDriveUid=a.uid;authorize.launch(IntentSenderRequest.Builder(requireNotNull(grant.pendingIntent).intentSender).build());awaiting=true}
            else{val token=DriveAuthorization.grantedToken(grant);SmartStoragePrefs.allowDiscovery(c);busy=false;awaiting=true;refresh(true,token,a.uid)}
        }catch(e:CancellationException){throw e}catch(e:Exception){message=failure(e)}
        finally{if(!awaiting){pendingDriveUid=null;busy=false}}}
    }
    fun choose(entries:List<SmartBackupEntry>,localSource:Boolean=false){
        localRestoreChooser=localSource
        if(entries.isEmpty()&&!localSource){message=tr("لا توجد نسخ Drive متاحة.","No Drive copies available.");return}
        chooser=entries
    }
    fun inspect(entry:SmartBackupEntry,originalPassword:String?=null){
        if(busy)return
        if(entry.name.endsWith(".htb")&&!keyReady&&originalPassword==null){chooser=null;restoreKeyEntry=entry;password="";return}
        chooser=null;busy=true;message=""
        scope.launch{try{
            val result=withContext(Dispatchers.IO){SmartStorageCoordinator.inspect(c,entry,originalPassword)}
            val current=try{withContext(Dispatchers.IO){WorkspaceStore(c).read()}}catch(e:Exception){result.close();throw e}
            existingRecords=current.records.size;existingWorkspace=!current.pristine();selected=entry;preview=result
        }catch(e:CancellationException){throw e}catch(e:Exception){message=failure(e);if(e is javax.crypto.AEADBadTagException){restoreKeyEntry=entry;password=""}}finally{busy=false}}
    }
    val importBackup=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){uri->
        if(uri!=null)try{
            val name=c.contentResolver.query(uri,arrayOf(android.provider.OpenableColumns.DISPLAY_NAME),null,null,null)?.use{if(it.moveToFirst())it.getString(0) else null}?:error("Missing file name")
            check(name.endsWith(".htb",true)||name.endsWith(".zip",true))
            inspect(SmartBackupEntry(uri.toString(),name.lowercase(java.util.Locale.ROOT),0,tr("ملف مختار","Selected file"),false))
        }catch(e:Exception){message=failure(e)}
    }
    fun restoreLocal(){
        if(!local.authorized()){localRestoreChooser=true;chooser=localEntries;return}
        busy=true;scope.launch{try{localEntries=withContext(Dispatchers.IO){local.list()};choose(localEntries,true)}
            catch(e:CancellationException){throw e}catch(e:Exception){choose(emptyList(),true)}finally{busy=false}}
    }
    fun afterMigration(action:()->Unit){
        if(!legacyLink)action() else withLocal{withKey{migrationNext=action;migrateConfirm=true}}
    }
    fun syncNow(){withKey{afterMigration{
        busy=true;message=""
        scope.launch{try{val changed=withContext(Dispatchers.IO){SmartStorageCoordinator.sync(c)};message=if(changed)tr("تمت المزامنة والتحقق منها.","Synchronization verified.") else tr("لا توجد بيانات تحتاج مزامنة بعد.","No work data to synchronize yet.")}
            catch(e:CancellationException){throw e}catch(e:Exception){message=failure(e);if(e is SmartStorageConflict)SmartStoragePrefs.syncStatus(c,"conflict")}finally{busy=false;refresh()}}
    }}}
    LaunchedEffect(Unit){refresh()}
    LaunchedEffect(Unit){while(true){
        delay(2500)
        lastDiagnostic=SmartStoragePrefs.driveDiagnostic(c)
        localBackupState=SmartStoragePrefs.status(c,false);driveBackupState=SmartStoragePrefs.status(c,true)
        localTime=SmartStoragePrefs.localTime(c);driveTime=SmartStoragePrefs.driveTime(c);syncTime=SmartStoragePrefs.syncTime(c);syncState=SmartStoragePrefs.syncStatus(c)
    }}
    if(busy)LinearProgressIndicator(Modifier.fillMaxWidth())
    @Composable fun switchRow(label:String,checked:Boolean,onChange:(Boolean)->Unit){
        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){Text(label,Modifier.weight(1f));Switch(checked=checked,enabled=!busy,onCheckedChange=onChange)}
    }
    @Composable fun small(value:String){Text(value,style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)}
    FormGroup(tr("ذاكرة الهاتف","On this device")){
        val ready=setup&&localPath.isNotBlank()&&localWrite&&localState!="error"
        small(if(ready)tr("جاهز للحفظ","Ready to back up") else if(!setup)tr("استعد نسخة محفوظة سابقًا على الهاتف.","Restore a previously saved copy.") else tr("سيطلب التطبيق إذن المجلد عند الحفظ.","Folder access will be requested when needed."))
        if(ready)small(localPath)
        if(setup)DetailLine(tr("آخر نسخة","Last backup"),date(localTime))
        if(discovery&&localAllowed)small(if(localState=="error")tr("لم يكتمل البحث","Search incomplete") else tr("النسخ المتاحة: ","Available copies: ")+localEntries.size)
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)){
            if(setup)Button(enabled=!busy,onClick={withLocal{withKey{runAction(tr("تم حفظ النسخة المحلية والتحقق منها.","Local backup saved and verified.")){SmartStorageCoordinator.backup(c,false)}}}},modifier=Modifier.weight(1f)){Text(tr("نسخ الآن","Back up now"))}
            OutlinedButton(enabled=!busy,onClick={restoreLocal()},modifier=Modifier.weight(1f)){Text(tr("استعادة","Restore"))}
        }
        if(setup)switchRow(tr("نسخ تلقائي يوميًا","Daily backup"),autoLocal){v->
            if(v)withLocal{withKey{runAction(tr("تم تفعيل النسخ اليومي.","Daily backup enabled.")){SmartStorageCoordinator.backup(c,false);SmartStoragePrefs.enableLocal(c,true)}}}
            else runAction(tr("تم إيقاف النسخ اليومي.","Daily backup disabled.")){SmartStoragePrefs.enableLocal(c,false)}
        }
        if(autoLocal&&localBackupState=="pending")small(tr("النسخ التلقائي في الانتظار.","Automatic backup pending."))
    }
    FormGroup("Google Drive"){
        Text(when{driveReady->tr("متصل","Connected");driveReadable->tr("يمكن استعادة النسخ؛ يلزم التحقق للحفظ.","Restore available; verify to back up.");driveState=="account"->tr("اربط حساب Google","Connect Google account");driveState=="error"&&SmartStoragePrefs.driveLinked(c)->tr("الربط محفوظ — الاتصال غير متاح مؤقتًا","Link retained — connection unavailable");driveState=="error"->tr("تعذر الاتصال","Unable to connect");else->tr("غير متصل","Not connected")},color=if(driveReady)MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
        if(driveReadable)account?.let{small(it.email)}
        if(driveReady&&drivePath.isNotBlank())small(drivePath)
        if(driveFailure.isNotBlank())Text(driveFailure,style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.error)
        else if(lastDiagnostic.isNotBlank()&&(driveBackupState!="verified"||syncState!="verified"))small(lastDiagnostic)
        if(!driveReady)Button(enabled=!busy,onClick={connectDrive()},modifier=Modifier.fillMaxWidth()){Text(if(driveState=="error")tr("إعادة المحاولة","Retry") else tr("ربط Google Drive","Connect Google Drive"))}
        if(driveReady||driveReadable){
            if(setup&&driveReady)DetailLine(tr("آخر حفظ سحابي","Last cloud backup"),date(driveTime))
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)){
                if(setup&&driveReady)Button(enabled=!busy,onClick={withKey{runAction(tr("تم حفظ النسخة على Drive والتحقق منها.","Drive backup saved and verified.")){SmartStorageCoordinator.backup(c,true)}}},modifier=Modifier.weight(1f)){Text(tr("نسخ الآن","Back up now"))}
                OutlinedButton(enabled=!busy,onClick={choose(driveEntries)},modifier=Modifier.weight(1f)){Text(tr("استعادة","Restore"))}
            }
        }
        if(setup&&(driveReady||autoSync||autoDrive)){
            switchRow(tr("حفظ ومزامنة تلقائيًا","Automatic backup & sync"),autoSync||autoDrive){v->
                if(!v)runAction(tr("تم إيقاف الحفظ والمزامنة التلقائية.","Automatic backup and sync disabled.")){SmartStoragePrefs.enableCloud(c,false)}
                else if(driveReady)withKey{afterMigration{runAction(tr("تم تفعيل الحفظ والمزامنة التلقائية.","Automatic backup and sync enabled.")){SmartStorageCoordinator.backup(c,true);SmartStorageCoordinator.sync(c);SmartStoragePrefs.enableCloud(c,true)}}}
                else connectDrive()
            }
            if(driveReady){
                DetailLine(tr("آخر مزامنة","Last sync"),date(syncTime))
                TextButton(enabled=!busy,onClick={syncNow()},modifier=Modifier.fillMaxWidth()){Text(tr("مزامنة الآن","Sync now"))}
            }
            if(syncState=="conflict"||driveState=="conflict"){
                small(tr("توجد نسخ مختلفة محفوظة. راجعها من استعادة قبل اعتماد بيانات هذا الجهاز.","Different copies are retained. Review Restore before using this device's data."))
                if(driveReady)TextButton(enabled=!busy,onClick={withKey{afterMigration{resolve=true}}}){Text(tr("اعتماد بيانات هذا الجهاز","Use this device's data"))}
            }else if(syncState=="pending")small(tr("المزامنة في الانتظار.","Sync pending."))
            else if(syncState=="permission")small(tr("يحتاج Drive إذن الوصول.","Drive needs permission."))
            else if(syncState.startsWith("auth_"))small("GOOGLE-AUTH / "+syncState.removePrefix("auth_"))
            else DriveFailureKind.entries.firstOrNull{it.name.lowercase(java.util.Locale.ROOT)==syncState}?.let{small(serviceMessage(it))}
            if(autoDrive&&driveBackupState.isNotBlank()&&driveBackupState!="verified")small(tr("الحفظ السحابي يحتاج مراجعة.","Cloud backup needs attention."))
        }
        if(SmartStoragePrefs.driveLinked(c))TextButton(enabled=!busy,onClick={runAction(tr("تم فصل Drive دون حذف الملفات.","Drive disconnected without deleting files.")){SmartStoragePrefs.unlink(c)}}){Text(tr("فصل الحساب","Disconnect"))}
    }
    if(keyEdit)AlertDialog(onDismissRequest={keyEdit=false;keyAction=null;password="";repeat=""},title={Text(tr("كلمة الاستعادة","Recovery password"))},text={
        Column(verticalArrangement=Arrangement.spacedBy(8.dp)){
            Text(tr("اختر كلمة لا تقل عن 8 أحرف لحماية نسخك. احتفظ بها لاستعادتها على هاتف آخر.","Choose at least 8 characters to protect your backups. Keep it for recovery on another phone."))
            if(keyReady)small(tr("تحتاج النسخ القديمة كلمتها الأصلية. تغيير الكلمة يوقف العمليات التلقائية لحين إعادة تفعيلها.","Older copies need their original password. Changing it pauses automatic operations until re-enabled."))
            OutlinedTextField(password,{password=it},label={Text(tr("كلمة الاستعادة","Recovery password"))},singleLine=true,visualTransformation=PasswordVisualTransformation(),keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Password))
            OutlinedTextField(repeat,{repeat=it},label={Text(tr("تأكيد الكلمة","Confirm password"))},singleLine=true,visualTransformation=PasswordVisualTransformation(),keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Password))
        }
    },confirmButton={TextButton(enabled=!busy&&password.length in 8..256&&password==repeat,onClick={
        val value=password;val next=keyAction;keyAction=null;keyEdit=false;password="";repeat="";busy=true
        scope.launch{try{withContext(Dispatchers.IO){SmartStorageCoordinator.changePassword(c,value)};keyReady=true;busy=false;if(next!=null)next() else refresh()}
            catch(e:CancellationException){throw e}catch(e:Exception){busy=false;message=failure(e)}}
    }){Text(tr("حفظ ومتابعة","Save and continue"))}},dismissButton={TextButton(onClick={keyEdit=false;keyAction=null;password="";repeat=""}){Text(tr("إلغاء","Cancel"))}})
    restoreKeyEntry?.let{entry->AlertDialog(onDismissRequest={restoreKeyEntry=null;password=""},title={Text(tr("كلمة النسخة السابقة","Original backup password"))},text={
        Column{small(tr("أدخل كلمة هذه النسخة. لن تتغير كلمة النسخ الحالية.","Enter this copy's password. Your current backup password will not change."));OutlinedTextField(password,{password=it},singleLine=true,visualTransformation=PasswordVisualTransformation(),keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Password))}
    },confirmButton={TextButton(enabled=password.length in 8..256&&!busy,onClick={val value=password;password="";restoreKeyEntry=null;inspect(entry,value)}){Text(tr("تحقق","Verify"))}},dismissButton={TextButton(onClick={restoreKeyEntry=null;password=""}){Text(tr("إلغاء","Cancel"))}})}
    if(migrateConfirm)AlertDialog(onDismissRequest={migrateConfirm=false;migrationNext=null},title={Text(tr("نقل الربط القديم؟","Migrate previous storage link?"))},text={Text(tr("سيتم حفظ نسخة محلية كاملة والتحقق منها أولًا، ثم فصل مرجع التخزين السابق مع الاحتفاظ بملفاته. لا تُحذف سجلات أو مرفقات.","A complete verified local backup is saved first, then the old link is detached while its files remain. No records or attachments are deleted."))},confirmButton={TextButton(onClick={
        migrateConfirm=false;busy=true;message="";val next=migrationNext;migrationNext=null
        scope.launch{try{withContext(Dispatchers.IO){SmartStorageCoordinator.migrateLegacy(c)};legacyLink=false;onStorageChanged();busy=false;if(next!=null)next() else refresh()}
        catch(e:CancellationException){throw e}catch(e:Exception){busy=false;message=failure(e);onStorageChanged();refresh()}}
    }){Text(tr("حفظ ونقل","Back up and migrate"))}},dismissButton={TextButton(onClick={migrateConfirm=false;migrationNext=null}){Text(tr("إلغاء","Cancel"))}})
    if(message.isNotBlank()&&!keyEdit&&restoreKeyEntry==null&&preview==null)AlertDialog(onDismissRequest={message=""},title={Text(tr("التخزين والنسخ","Storage and backup"))},text={Text(message)},confirmButton={TextButton(onClick={message=""}){Text(tr("حسنًا","OK"))}})
    if(resolve)AlertDialog(onDismissRequest={resolve=false},title={Text(tr("اعتماد بيانات هذا الجهاز؟","Use this device’s data?"))},text={Text(tr("سيتم اعتماد بيانات هذا الجهاز كنسخة مشتركة جديدة بعد التحقق من النسخ المتعارضة. ستظل النسخ السابقة محفوظة في Drive ويمكن استعادتها. يمكنك إلغاء العملية واختيار نسخة أخرى أولًا.","This device becomes the new shared version after verifying conflicting copies. Previous Drive copies remain available to restore. You can cancel and choose a different copy first."))},confirmButton={TextButton(onClick={resolve=false;runAction{SmartStorageCoordinator.resolveWithLocal(c)}}){Text(tr("اعتماد","Confirm"))}},dismissButton={TextButton(onClick={resolve=false}){Text(tr("إلغاء","Cancel"))}})
    chooser?.let{entries->AlertDialog(onDismissRequest={chooser=null},title={Text(tr("اختر النسخة","Choose a copy"))},text={
        Column(Modifier.heightIn(max=360.dp).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(4.dp)){
            if(entries.isEmpty())Text(tr("لم يُعثر على نسخ في المجلدات المتاحة.","No copies found in accessible folders."))
            if(localRestoreChooser){
                TextButton(onClick={chooser=null;afterLocalGrant={restoreLocal()};localPicker.launch(LocalSmartStorage.initialUri())}){Text(tr("البحث في مجلد الهاتف","Search phone folder"))}
                TextButton(onClick={chooser=null;importBackup.launch(arrayOf("application/zip","application/octet-stream"))}){Text(tr("اختيار ملف نسخة احتياطية","Choose backup file"))}
            }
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
        if(legacyLink){preview=null;selected=null;afterMigration{inspect(entry)};return@TextButton}
        if(existingWorkspace&&!keyReady){preview=null;selected=null;withKey{inspect(entry)};return@TextButton}
        busy=true;message=""
        scope.launch{try{withContext(Dispatchers.IO){SmartStorageCoordinator.restore(c,entry,p,existingWorkspace)};preview=null;selected=null;message=tr("تمت استعادة بياناتك.","Your data has been restored.")}
            catch(e:CancellationException){throw e}catch(e:Exception){message=failure(e);preview=null;selected=null}
            finally{busy=false;refresh()}}
    }){Text(if(existingWorkspace)tr("حفظ الحالية واستعادة","Preserve and restore") else tr("استعادة","Restore"))}},dismissButton={TextButton(enabled=!busy,onClick={preview=null;selected=null}){Text(tr("إلغاء","Cancel"))}})}
}

private data class DriveDiscovery(val entries:List<SmartBackupEntry>,val path:String?,val conflict:Boolean,val verified:Result<DriveSmartStorage.Root?>)
