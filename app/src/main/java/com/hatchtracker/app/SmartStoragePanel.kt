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
    var advanced by remember{mutableStateOf(false)}
    var migrateConfirm by remember{mutableStateOf(false)}
    var keyAction by remember{mutableStateOf<(() -> Unit)?>(null)}
    var afterLocalGrant by remember{mutableStateOf<(() -> Unit)?>(null)}
    var localBackupState by remember{mutableStateOf(SmartStoragePrefs.status(c,false))}
    var driveBackupState by remember{mutableStateOf(SmartStoragePrefs.status(c,true))}
    var restoreKeyEntry by remember{mutableStateOf<SmartBackupEntry?>(null)}
    var driveFailure by remember{mutableStateOf("")}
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
        is DriveServiceFailure->serviceMessage(e.kind)
        is DriveAccountMismatch->tr("حساب Drive مختلف عن حساب Google داخل التطبيق. استخدم الحساب نفسه.","Drive account differs from the signed-in Google account. Use the same account.")
        is LegacyStorageLink->tr("يوجد ربط قديم. انقله إلى النظام الجديد أولًا من إعدادات التخزين.","Migrate the previous storage link first.")
        is javax.crypto.AEADBadTagException->tr("كلمة الاستعادة غير صحيحة أو النسخة تالفة. لم تُغيّر بياناتك.","Incorrect recovery password or damaged backup. Your data was not changed.")
        is java.net.UnknownHostException,is java.net.SocketTimeoutException->serviceMessage(DriveFailureKind.NETWORK)
        is SecurityException->tr("صلاحية المجلد غير متاحة. امنح الوصول مرة أخرى.","Folder access is unavailable. Grant access again.")
        is com.google.android.gms.common.api.ApiException->if(e.statusCode==10)serviceMessage(DriveFailureKind.CONFIGURATION) else tr("لم تكتمل موافقة Google. أعد المحاولة أو تحقق من حسابك.","Google authorization was not completed. Retry or check your account.")
        is DriveConsentRequired->tr("اربط Google Drive أو جدّد صلاحية الوصول.","Connect Google Drive or renew access.")
        is SmartStorageConflict->tr("توجد نسخ أو تغييرات متعارضة. بياناتك محفوظة؛ لم يتم استبدالها.","Conflicting versions or edits. Your data was retained; nothing was overwritten.")
        else->tr("تعذرت العملية. تحقق من الاتصال والصلاحيات وكلمة الاستعادة ثم حاول مجددًا.","Could not complete. Check connection, permissions and recovery password, then retry.")
    }
    fun refresh(connect:Boolean=false){
        if(busy)return
        busy=true
        scope.launch{
            try{
                keyReady=withContext(Dispatchers.IO){BackupPasswordVault.get(c)!=null}
                account=GoogleAccountSession.current(c)
                localAllowed=local.authorized();localWrite=local.writeAuthorized();legacyLink=SmartStorageCoordinator.legacyActive(c)
                try{
                    val found=withContext(Dispatchers.IO){local.list() to local.location()}
                    localEntries=found.first;localPath=found.second.orEmpty();localState=if(!localAllowed&&localEntries.isEmpty())"permission" else if(localEntries.isEmpty())"none" else "found"
                }catch(e:CancellationException){throw e}catch(_:Exception){localState="error";localEntries=emptyList();localPath=""}
                driveReady=false;driveReadable=false;driveEntries=emptyList();drivePath="";driveFailure=""
                if(account==null){driveState="account"}else if(SmartStoragePrefs.discoveryAllowed(c)){
                    try{
                        val a=requireNotNull(account)
                        val found=withContext(Dispatchers.IO){
                            val drive=DriveSmartStorage.open(c)
                            val revisions=drive.revisions()
                            val entries=(drive.backups()+revisions.map{it.entry}).sortedByDescending{it.modified}
                            val location=drive.location()
                            val verified=runCatching{drive.verifyLayout(connect||(mode!="discover"&&SmartStoragePrefs.driveLinked(c)))}
                            DriveDiscovery(entries,location,runCatching{WorkspaceMerge.head(revisions)}.isFailure,verified)
                        }
                        check(GoogleAccountSession.current(c)?.uid==a.uid)
                        // A readable account may restore even before a writable folder is ready.
                        SmartStoragePrefs.link(c,a.uid)
                        driveReadable=true;driveEntries=found.entries;drivePath=found.verified.getOrNull()?.path?:found.path.orEmpty()
                        driveReady=found.verified.getOrNull()!=null
                        driveState=if(found.conflict)"conflict" else if(driveReady)"ready" else if(found.verified.isFailure)"error" else "setup"
                        found.verified.exceptionOrNull()?.let{if(it is Exception)driveFailure=failure(it)}
                    }catch(e:CancellationException){throw e}catch(e:DriveConsentRequired){driveState="permission";driveFailure=failure(e)}catch(e:SmartStorageConflict){driveState="conflict";driveFailure=failure(e)}catch(e:Exception){driveState="error";driveFailure=failure(e)}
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
    fun withLocal(action:()->Unit){if(localWrite&&localPath.isNotBlank())action() else{afterLocalGrant=action;localPicker.launch(LocalSmartStorage.initialUri())}}
    val authorize=rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()){result->
        busy=false
        if(result.resultCode==Activity.RESULT_OK)try{
            val grant=com.google.android.gms.auth.api.identity.Identity.getAuthorizationClient(c).getAuthorizationResultFromIntent(result.data)
            check(grant.grantedScopes.contains(DriveAuthorization.SCOPE))
            SmartStoragePrefs.allowDiscovery(c);refresh(true)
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
        finally{if(!awaiting){busy=false;refresh(message.isBlank())}}}
    }
    fun choose(entries:List<SmartBackupEntry>){
        if(entries.isEmpty()){message=tr("لم يتم العثور على نسخ محفوظة في المسارات المتاحة.","No saved copies found in accessible folders.");return}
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
    LaunchedEffect(Unit){refresh()}
    LaunchedEffect(Unit){while(true){
        delay(2500)
        localBackupState=SmartStoragePrefs.status(c,false);driveBackupState=SmartStoragePrefs.status(c,true)
        localTime=SmartStoragePrefs.localTime(c);driveTime=SmartStoragePrefs.driveTime(c);syncTime=SmartStoragePrefs.syncTime(c);syncState=SmartStoragePrefs.syncStatus(c)
    }}
    if(busy)LinearProgressIndicator(Modifier.fillMaxWidth())
    @Composable fun switchRow(label:String,checked:Boolean,onChange:(Boolean)->Unit){
        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){Text(label,Modifier.weight(1f));Switch(checked=checked,enabled=!busy,onCheckedChange=onChange)}
    }
    @Composable fun small(value:String){Text(value,style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)}
    FormGroup(tr("ذاكرة الهاتف","On this device")){
        val localReady=localPath.isNotBlank()&&localWrite
        Text(if(localReady)tr("مجلد النسخ متاح","Backup folder available") else if(localWrite)tr("مجلد النسخ لم يُجهّز بعد","Backup folder not prepared") else tr("يحتاج إذن الوصول","Folder access required"),color=if(localReady)MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
        if(localPath.isNotBlank())small(localPath)
        else small(tr("سيُستخدم HatchTracker أو Documents/HatchTracker بعد السماح بالوصول.","HatchTracker or Documents/HatchTracker will be used after access is granted."))
        if(discovery)small(when(localState){"found"->tr("النسخ المتاحة: ","Available copies: ")+localEntries.size;"none"->tr("لا توجد نسخ في المسارات التي أمكن فحصها","No copies in accessible paths");"permission"->tr("امنح إذن المجلد للبحث عن النسخ","Allow folder access to find backups");"error"->tr("لم يكتمل البحث المحلي","Local search incomplete");else->tr("جارٍ البحث","Searching")})
        if(!localReady)OutlinedButton(enabled=!busy,onClick={if(localWrite)runAction(tr("تم تجهيز المجلد.","Folder prepared.")){local.prepare()} else localPicker.launch(LocalSmartStorage.initialUri())},modifier=Modifier.fillMaxWidth()){Text(if(localWrite)tr("تجهيز مجلد النسخ","Prepare backup folder") else tr("السماح بالوصول للمجلد","Allow folder access"))}
        if(setup){
            DetailLine(tr("آخر نسخة احتياطية","Last backup"),date(localTime))
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)){
                Button(enabled=!busy,onClick={withLocal{withKey{runAction(tr("تم حفظ نسخة محلية والتحقق منها.","Local backup saved and verified.")){SmartStorageCoordinator.backup(c,false)}}}},modifier=Modifier.weight(1f)){Text(tr("نسخ الآن","Back up now"))}
                if(discovery)OutlinedButton(enabled=!busy,onClick={if(!localAllowed)localPicker.launch(LocalSmartStorage.initialUri()) else choose(localEntries)},modifier=Modifier.weight(1f)){Text(tr("استعادة","Restore"))}
            }
            HorizontalDivider()
            switchRow(tr("نسخ احتياطي يومي","Daily backup"),autoLocal){v->if(v)withLocal{withKey{runAction(tr("تم تفعيل النسخ اليومي.","Daily backup enabled.")){SmartStoragePrefs.enableLocal(c,true)}}} else runAction(tr("تم إيقاف النسخ اليومي.","Daily backup disabled.")){SmartStoragePrefs.enableLocal(c,false)}}
        }else if(discovery)OutlinedButton(enabled=!busy,onClick={if(!localAllowed)localPicker.launch(LocalSmartStorage.initialUri()) else choose(localEntries)},modifier=Modifier.fillMaxWidth()){Text(tr("استعادة نسخة محلية","Restore local copy"))}
        if(localBackupState=="pending"&&autoLocal)small(tr("النسخ التلقائي في الانتظار. راجع المجلد وكلمة الاستعادة.","Automatic backup pending. Check the folder and recovery password."))
    }
    FormGroup("Google Drive"){
        Text(when(driveState){"ready"->tr("متصل — تم التحقق من القراءة والكتابة","Connected — read/write verified");"setup"->tr("الحساب متاح، المجلد لم يُجهّز","Account accessible, folder not prepared");"account"->tr("سجّل الدخول بحساب Google","Sign in with Google");"permission"->tr("يحتاج موافقتك للوصول إلى ملفات التطبيق","Consent needed for app files");"conflict"->tr("توجد نسخ مختلفة تحتاج مراجعة","Different versions need review");"error"->tr("لم يكتمل التحقق من الربط","Connection check incomplete");else->tr("جارٍ التحقق","Checking")},color=if(driveReady)MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
        if(driveReadable)account?.let{Text(it.email,style=MaterialTheme.typography.bodySmall.copy(textDirection=androidx.compose.ui.text.style.TextDirection.Ltr))}
        if(drivePath.isNotBlank())small(drivePath) else small(tr("مسار الحفظ المستهدف: My Drive/HatchTracker","Target: My Drive/HatchTracker"))
        if(driveFailure.isNotBlank())Text(driveFailure,style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.error)
        if(discovery&&driveReadable)small(tr("النسخ المتاحة: ","Available copies: ")+driveEntries.size)
        if(!driveReady)Button(enabled=!busy,onClick={connectDrive()},modifier=Modifier.fillMaxWidth()){Text(if(driveReadable)tr("تجهيز والتحقق من المجلد","Prepare and verify folder") else if(driveState=="error")tr("إعادة التحقق","Check again") else tr("ربط Google Drive","Connect Google Drive"))}
        if(driveReady&&setup){
            DetailLine(tr("آخر نسخة احتياطية","Last backup"),date(driveTime))
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)){
                Button(enabled=!busy,onClick={withKey{runAction(tr("تم حفظ النسخة على Drive والتحقق منها.","Drive backup saved and verified.")){SmartStorageCoordinator.backup(c,true)}}},modifier=Modifier.weight(1f)){Text(tr("نسخ الآن","Back up now"))}
                if(discovery)OutlinedButton(enabled=!busy,onClick={choose(driveEntries)},modifier=Modifier.weight(1f)){Text(tr("استعادة","Restore"))}
            }
            HorizontalDivider()
            switchRow(tr("نسخ احتياطي يومي","Daily backup"),autoDrive){v->if(v)withKey{runAction(tr("تم تفعيل النسخ اليومي على Drive.","Daily Drive backup enabled.")){SmartStoragePrefs.enableDriveBackup(c,true)}} else runAction(tr("تم إيقاف النسخ اليومي.","Daily backup disabled.")){SmartStoragePrefs.enableDriveBackup(c,false)}}
        }else if(discovery&&driveReadable)OutlinedButton(enabled=!busy,onClick={choose(driveEntries)},modifier=Modifier.fillMaxWidth()){Text(tr("استعادة نسخة من Drive","Restore from Drive"))}
        if(autoDrive&&driveBackupState.isNotBlank()&&driveBackupState!="verified")small(DriveFailureKind.entries.firstOrNull{it.name.lowercase(java.util.Locale.ROOT)==driveBackupState}?.let{serviceMessage(it)}?:tr("النسخ السحابي يحتاج مراجعة.","Cloud backup needs attention."))
        if(!driveReady&&setup){
            if(autoDrive)TextButton(enabled=!busy,onClick={runAction(tr("تم إيقاف النسخ اليومي.","Daily backup disabled.")){SmartStoragePrefs.enableDriveBackup(c,false)}}){Text(tr("إيقاف النسخ اليومي","Stop daily backup"))}
            if(autoSync)TextButton(enabled=!busy,onClick={runAction(tr("تم إيقاف المزامنة.","Sync disabled.")){SmartStoragePrefs.enableSync(c,false)}}){Text(tr("إيقاف المزامنة التلقائية","Stop auto-sync"))}
        }
    }
    if(setup&&driveReady)FormGroup(tr("المزامنة التلقائية","Automatic synchronization")){
        if(legacyLink){
            small(tr("يوجد ربط تخزين سابق. يلزم حفظ نسخة وفصل المرجع قبل تشغيل المزامنة الجديدة.","Previous storage link found. Preserve a backup and detach before new sync."))
            Button(enabled=!busy,onClick={withLocal{withKey{migrateConfirm=true}}},modifier=Modifier.fillMaxWidth()){Text(tr("نقل الربط القديم بأمان","Migrate previous link safely"))}
        }else{
            switchRow(tr("مزامنة بيانات العمل مع Drive","Sync work data with Drive"),autoSync){v->if(v)withKey{runAction(tr("تم تفعيل المزامنة. سيتم التحقق من البيانات في الخلفية.","Sync enabled. Data will be checked in the background.")){SmartStoragePrefs.enableSync(c,true)}} else runAction(tr("تم إيقاف المزامنة.","Sync disabled.")){SmartStoragePrefs.enableSync(c,false)}}
            DetailLine(tr("آخر مزامنة مؤكدة","Last verified sync"),date(syncTime))
            if(syncState=="conflict"||driveState=="conflict"){
                Text(tr("توجد نسخ متعارضة. اختر النسخة التي تريد اعتمادها دون حذف النسخ الأخرى.","Conflicting versions. Choose a version without deleting other copies."),color=MaterialTheme.colorScheme.error)
                TextButton(enabled=!busy,onClick={withKey{resolve=true}}){Text(tr("اعتماد بيانات هذا الجهاز","Use this device's data"))}
            }else if(syncState=="permission")small(tr("جدّد إذن الوصول إلى Drive.","Renew Drive access."))
            else if(syncState=="pending"||syncState=="legacy")small(tr("المزامنة في الانتظار؛ البيانات المحلية محفوظة.","Sync pending; local data retained."))
            else DriveFailureKind.entries.firstOrNull{it.name.lowercase(java.util.Locale.ROOT)==syncState}?.let{small(serviceMessage(it))}
            if(autoSync){
                Row(verticalAlignment=Alignment.CenterVertically){
                    Text(tr("تكرار المزامنة","Sync interval"),Modifier.weight(1f))
                    Box{
                        TextButton(onClick={intervalMenu=true}){Text(when(interval){15->tr("15 دقيقة","15 minutes");30->tr("30 دقيقة","30 minutes");360->tr("6 ساعات","6 hours");else->tr("ساعة","1 hour")})}
                        DropdownMenu(expanded=intervalMenu,onDismissRequest={intervalMenu=false}){listOf(15,30,60,360).forEach{m->DropdownMenuItem(text={Text(if(m>=60)(m/60).toString()+tr(" ساعة"," h") else m.toString()+tr(" دقيقة"," min"))},onClick={intervalMenu=false;interval=m;runAction(tr("تم حفظ التكرار.","Interval saved.")){SmartStoragePrefs.setInterval(c,m)}})}}
                    }
                }
                small(tr("قد يؤخر Android العمل في الخلفية.","Android may defer background work."))
            }
            Button(enabled=!busy,onClick={withKey{
                busy=true;message=""
                scope.launch{try{
                    val changed=withContext(Dispatchers.IO){SmartStorageCoordinator.sync(c)}
                    message=if(changed)tr("تم التحقق من المزامنة.","Synchronization verified.") else tr("لا توجد بيانات عمل تحتاج مزامنة بعد.","No work data to synchronize yet.")
                }catch(e:CancellationException){throw e}catch(e:Exception){message=failure(e);if(e is SmartStorageConflict)SmartStoragePrefs.syncStatus(c,"conflict")}finally{busy=false;refresh()}}
            }},modifier=Modifier.fillMaxWidth()){Text(tr("مزامنة الآن","Sync now"))}
        }
    }
    TextButton(enabled=!busy,onClick={advanced=!advanced},modifier=Modifier.fillMaxWidth()){Text(if(advanced)tr("إخفاء الإعدادات الإضافية","Hide additional settings") else tr("إعدادات إضافية","Additional settings"))}
    if(advanced)FormGroup(tr("إدارة التخزين","Storage management")){
        TextButton(enabled=!busy,onClick={keyAction=null;password="";repeat="";keyEdit=true}){Text(if(keyReady)tr("تغيير كلمة الاستعادة","Change recovery password") else tr("إعداد كلمة الاستعادة","Set recovery password"))}
        TextButton(enabled=!busy,onClick={localPicker.launch(LocalSmartStorage.initialUri())}){Text(tr("إتاحة مسار محلي آخر","Allow another local path"))}
        if(localPath.isNotBlank())TextButton(enabled=!busy,onClick={scope.launch{try{
            val uri=withContext(Dispatchers.IO){local.folderUri()}?:error("Folder unavailable")
            c.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri,"vnd.android.document/directory").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
        }catch(_:Exception){message=tr("افتح مجلد HatchTracker من تطبيق الملفات.","Open HatchTracker in your Files app.")}}}){Text(tr("فتح المجلد المحلي","Open local folder"))}
        if(driveReadable&&drivePath.isNotBlank())TextButton(enabled=!busy,onClick={scope.launch{try{
            val link=withContext(Dispatchers.IO){DriveSmartStorage.open(c).folderLink()}?:error("Folder unavailable")
            c.startActivity(Intent(Intent.ACTION_VIEW,android.net.Uri.parse(link)))
        }catch(_:Exception){message=tr("تعذر فتح المجلد. افتح HatchTracker في Drive.","Could not open folder. Open HatchTracker in Drive.")}}}){Text(tr("فتح مجلد Drive","Open Drive folder"))}
        TextButton(enabled=!busy,onClick={refresh()}){Text(tr("البحث عن النسخ مرة أخرى","Search for backups again"))}
        if(SmartStoragePrefs.driveLinked(c))TextButton(enabled=!busy,onClick={runAction(tr("تم فصل Drive دون حذف الملفات.","Drive disconnected without deleting files.")){SmartStoragePrefs.unlink(c)}}){Text(tr("فصل Google Drive","Disconnect Google Drive"))}
        if(legacyLink&&!driveReady)TextButton(enabled=!busy,onClick={withLocal{withKey{migrateConfirm=true}}}){Text(tr("نقل الربط القديم بأمان","Migrate previous link safely"))}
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
    if(migrateConfirm)AlertDialog(onDismissRequest={migrateConfirm=false},title={Text(tr("نقل الربط القديم؟","Migrate previous storage link?"))},text={Text(tr("سيتم حفظ نسخة محلية كاملة والتحقق منها أولًا، ثم فصل مرجع التخزين السابق مع الاحتفاظ بملفاته. لا تُحذف سجلات أو مرفقات.","A complete verified local backup is saved first, then the old link is detached while its files remain. No records or attachments are deleted."))},confirmButton={TextButton(onClick={
        migrateConfirm=false;busy=true;message=""
        scope.launch{try{withContext(Dispatchers.IO){SmartStorageCoordinator.migrateLegacy(c)};message=tr("تم نقل الربط القديم وحفظ النسخة.","Previous link migrated; backup retained.")}
        catch(e:CancellationException){throw e}catch(e:Exception){message=failure(e)}
        finally{onStorageChanged();busy=false;refresh()}}
    }){Text(tr("حفظ ونقل","Back up and migrate"))}},dismissButton={TextButton(onClick={migrateConfirm=false}){Text(tr("إلغاء","Cancel"))}})
    if(message.isNotBlank()&&!keyEdit&&restoreKeyEntry==null&&preview==null)AlertDialog(onDismissRequest={message=""},title={Text(tr("التخزين والنسخ","Storage and backup"))},text={Text(message)},confirmButton={TextButton(onClick={message=""}){Text(tr("حسنًا","OK"))}})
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
        if(legacyLink){preview=null;selected=null;message=tr("انقل الربط القديم بأمان من الإعدادات الإضافية، ثم أعد الاستعادة.","Migrate the previous link from additional settings, then restore again.");advanced=true;return@TextButton}
        if(existingWorkspace&&!keyReady){preview=null;selected=null;keyEdit=true;message=tr("أعد اختيار النسخة بعد إعداد كلمة لحماية البيانات الحالية.","Select the backup again after setting a password to protect current data.");return@TextButton}
        busy=true;message=""
        scope.launch{try{withContext(Dispatchers.IO){SmartStorageCoordinator.restore(c,entry,p,existingWorkspace)};preview=null;selected=null;message=tr("تمت استعادة بياناتك.","Your data has been restored.")}
            catch(e:CancellationException){throw e}catch(e:Exception){message=failure(e);preview=null;selected=null}
            finally{busy=false;refresh()}}
    }){Text(if(existingWorkspace)tr("حفظ الحالية واستعادة","Preserve and restore") else tr("استعادة","Restore"))}},dismissButton={TextButton(enabled=!busy,onClick={preview=null;selected=null}){Text(tr("إلغاء","Cancel"))}})}
}

private data class DriveDiscovery(val entries:List<SmartBackupEntry>,val path:String?,val conflict:Boolean,val verified:Result<DriveSmartStorage.Root?>)
