package com.hatchtracker.app

import android.content.Context
import androidx.work.*
import java.io.File
import java.util.concurrent.TimeUnit
import java.time.LocalDate

internal object SmartStoragePrefs {
    private fun p(c:Context)=c.getSharedPreferences("smart-storage-v1",Context.MODE_PRIVATE)
    @Synchronized fun deviceIdentity(c:Context):String=p(c).getString("driveDeviceIdentity",null)?:java.util.UUID.randomUUID().toString().also{check(p(c).edit().putString("driveDeviceIdentity",it).commit())}
    fun backupGeneration(c:Context)=p(c).getString("backupGeneration","v1")?:"v1"
    fun newBackupGeneration(c:Context){check(p(c).edit().putString("backupGeneration",java.util.UUID.randomUUID().toString()).commit())}
    fun localAuto(c:Context)=p(c).getBoolean("localAuto",false)
    fun driveUid(c:Context)=p(c).getString("driveUid","").orEmpty()
    fun discoveryAllowed(c:Context)=p(c).getBoolean("discover",true)
    fun allowDiscovery(c:Context){p(c).edit().putBoolean("discover",true).apply()}
    fun driveLinked(c:Context)=GoogleAccountSession.current(c)?.uid?.let{it==driveUid(c)}==true
    fun driveAuto(c:Context)=driveLinked(c)&&p(c).getBoolean("driveAuto",false)
    fun sync(c:Context)=driveLinked(c)&&p(c).getBoolean("sync",false)
    fun interval(c:Context)=p(c).getInt("interval",60).takeIf{it in listOf(15,30,60,360)}?:60
    fun enableLocal(c:Context,on:Boolean){check(p(c).edit().putBoolean("localAuto",on).commit());SmartStorageWorker.install(c)}
    fun link(c:Context,uid:String){
        if(driveUid(c)!=uid){check(p(c).edit().putString("driveUid",uid).putBoolean("driveAuto",false).putBoolean("sync",false).remove("drivePath").remove("driveBackupTime").remove("syncTime").remove("syncState").remove("driveDiagnostic").putString("driveState","").commit());SmartStorageWorker.install(c)}
    }
    fun unlink(c:Context){check(p(c).edit().remove("driveUid").putBoolean("discover",false).putBoolean("driveAuto",false).putBoolean("sync",false).remove("drivePath").remove("driveBackupTime").remove("syncTime").remove("syncState").remove("driveDiagnostic").putString("driveState","").commit());SmartStorageWorker.install(c)}
    fun enableDriveBackup(c:Context,on:Boolean){check(!on||driveLinked(c));check(p(c).edit().putBoolean("driveAuto",on).commit());SmartStorageWorker.install(c)}
    fun enableSync(c:Context,on:Boolean){check(!on||driveLinked(c));check(p(c).edit().putBoolean("sync",on).commit());SmartStorageWorker.install(c)}
    fun enableCloud(c:Context,on:Boolean){check(!on||driveLinked(c));check(p(c).edit().putBoolean("driveAuto",on).putBoolean("sync",on).commit());SmartStorageWorker.install(c)}
    fun setInterval(c:Context,minutes:Int){require(minutes in listOf(15,30,60,360));check(p(c).edit().putInt("interval",minutes).commit());SmartStorageWorker.install(c)}
    fun localPath(c:Context)=p(c).getString("localPath","").orEmpty()
    fun drivePath(c:Context)=p(c).getString("drivePath","").orEmpty()
    fun localTime(c:Context)=p(c).getLong("localTime",0)
    fun driveTime(c:Context)=p(c).getLong("driveBackupTime",0)
    fun syncTime(c:Context)=p(c).getLong("syncTime",0)
    fun syncStatus(c:Context)=p(c).getString("syncState","").orEmpty()
    fun syncStatus(c:Context,state:String){p(c).edit().putString("syncState",state).apply()}
    fun status(c:Context,cloud:Boolean)=p(c).getString(if(cloud)"driveState" else "localState","").orEmpty()
    fun status(c:Context,cloud:Boolean,state:String){p(c).edit().putString(if(cloud)"driveState" else "localState",state).apply()}
    fun driveDiagnostic(c:Context):String=p(c).getString("driveDiagnostic","").orEmpty()
    fun driveDiagnostic(c:Context,e:Exception?){val value=when(e){is DriveServiceFailure->e.diagnostic();is DriveAuthorizationFailure->e.diagnostic();is DriveConsentRequired->"DRIVE / CONSENT_REQUIRED";is SmartStorageConflict->"DRIVE / CONFLICT";is DriveAccountMismatch->"DRIVE / ACCOUNT_MISMATCH";null->"";else->if(StorageReliability.retryable(e))"DRIVE / TEMPORARY_CONNECTION" else "DRIVE / OPERATION_INCOMPLETE"};p(c).edit().putString("driveDiagnostic",value).apply()}
    private fun key(c:Context,cloud:Boolean)=if(cloud)"drive:"+driveUid(c) else "local"
    fun due(c:Context,cloud:Boolean,hash:String):Boolean{
        val key=key(c,cloud)
        return p(c).getString(key+":day","")!=LocalDate.now().toString()&&p(c).getString(key+":hash","")!=hash
    }
    fun saved(c:Context,cloud:Boolean,entry:SmartBackupEntry,hash:String){
        val key=key(c,cloud)
        check(p(c).edit().putString(key+":day",LocalDate.now().toString()).putString(key+":hash",hash)
            .putString(if(cloud)"drivePath" else "localPath",entry.path)
            .putLong(if(cloud)"driveBackupTime" else "localTime",System.currentTimeMillis())
            .putString(if(cloud)"driveState" else "localState","verified").commit())
    }
    data class Baseline(val revision:String,val hash:String)
    fun baseline(c:Context,uid:String):Baseline?{
        val revision=p(c).getString("baseRev:"+uid,null)?:return null
        val hash=p(c).getString("baseHash:"+uid,null)?:return null
        return Baseline(revision,hash)
    }
    fun synced(c:Context,uid:String,entry:SmartBackupEntry){
        check(GoogleAccountSession.current(c)?.uid==uid&&driveUid(c)==uid)
        check(p(c).edit().putString("baseRev:"+uid,requireNotNull(entry.revision)).putString("baseHash:"+uid,requireNotNull(entry.hash))
            .putString("drivePath",entry.path.substringBeforeLast("/Data")).putLong("syncTime",System.currentTimeMillis()).putString("syncState","verified").commit())
    }
}

internal object SmartStorageCoordinator {
    private val lock=Any()
    /** Serialize explicit connection probes against local/Drive archive creation. */
    fun <T> withStorageLock(action:()->T):T=synchronized(lock){action()}
    private fun password(c:Context)=BackupPasswordVault.get(c)?:throw IllegalStateException("Backup password required")
    private fun account(c:Context):GoogleAccountSession.Account{
        val a=GoogleAccountSession.current(c)?:throw DriveConsentRequired()
        if(a.uid!=SmartStoragePrefs.driveUid(c))throw DriveConsentRequired()
        return a
    }
    fun backup(c:Context,cloud:Boolean,daily:Boolean=false):Boolean=synchronized(lock){
        val w=WorkspaceStore(c).read()
        if(daily&&w.pristine())return@synchronized false
        val hash=SmartArchives.hash(w)
        if(daily&&!SmartStoragePrefs.due(c,cloud,hash))return@synchronized false
        val key=password(c)
        val a=if(cloud)account(c) else null
        val entry=if(cloud)DriveSmartStorage.open(c).backup(w,key,daily) else LocalSmartStorage(c).backup(w,key,daily)
        if(a!=null)check(account(c).uid==a.uid)
        SmartStoragePrefs.saved(c,cloud,entry,hash)
        true
    }
    fun inspect(c:Context,entry:SmartBackupEntry,overridePassword:String?=null):BackupArchive.Preview=synchronized(lock){
        val key=overridePassword?:BackupPasswordVault.get(c)
        if(entry.cloud){val a=GoogleAccountSession.current(c)?:throw DriveConsentRequired();check(entry.ownerUid==a.uid);DriveSmartStorage.open(c).inspect(entry,key)} else LocalSmartStorage(c).inspect(entry,key)
    }
    fun restore(c:Context,entry:SmartBackupEntry,preview:BackupArchive.Preview,replaceExisting:Boolean=false)=synchronized(lock){
        val uid=if(entry.cloud)(GoogleAccountSession.current(c)?:throw DriveConsentRequired()).uid else null
        if(entry.cloud){check(entry.ownerUid==uid);entry.hash?.let{check(SmartArchives.hash(preview.workspace)==it)}}
        val store=WorkspaceStore(c);val current=store.read()
        if(legacyActive(c))throw LegacyStorageLink()
        if(current.pristine())BackupArchive(c).restore(preview,store)
        else{
            check(replaceExisting&&!legacyActive(c)){"Existing workspace retained"}
            preserve(c,current,password(c))
            BackupArchive(c).stageMedia(preview)
            if(uid!=null)check(GoogleAccountSession.current(c)?.uid==uid)
            store.replace(current,preview.workspace,false)
            SyncWorker.enqueue(c)
        }
        SmartStoragePrefs.enableSync(c,false)
        if(uid!=null&&SmartStoragePrefs.driveLinked(c)&&entry.revision!=null&&entry.hash!=null)SmartStoragePrefs.synced(c,uid,entry)
    }
    private fun preserve(c:Context,w:Workspace,key:String){
        if(w.pristine())return
        val dir=File(c.filesDir,"sync-recovery").apply{check(isDirectory||mkdirs())}
        val target=File(dir,SmartArchives.hash(w)+".htb")
        if(!target.exists()){
            val temp=SmartArchives.create(c,w,key)
            try{
                val atomic=android.util.AtomicFile(target)
                val out=atomic.startWrite()
                try{temp.inputStream().use{it.copyTo(out)};atomic.finishWrite(out)}
                catch(e:Exception){atomic.failWrite(out);throw e}
            }finally{temp.delete()}
        }
        val preview=SmartArchives.inspect(c,target,key)
        try{check(SmartArchives.hash(preview.workspace)==SmartArchives.hash(w))}finally{preview.close()}
    }
    fun resolveWithLocal(c:Context)=synchronized(lock){
        val a=account(c);val key=password(c)
        if(legacyActive(c))throw LegacyStorageLink()
        val store=WorkspaceStore(c);val local=store.read()
        val drive=DriveSmartStorage.open(c);val heads=WorkspaceMerge.heads(drive.revisions())
        check(heads.isNotEmpty()&&heads.size<=16&&!local.pristine()){"No current workspace to resolve"}
        // Verify all current remote heads before accepting an explicit local resolution.
        heads.forEach{drive.inspect(it.entry,key).close()}
        preserve(c,local,key)
        check(account(c).uid==a.uid&&BackupPasswordVault.get(c)==key&&SmartArchives.hash(store.read())==SmartArchives.hash(local))
        val sent=drive.publish(local,key,heads.map{requireNotNull(it.entry.revision)})
        SmartStoragePrefs.synced(c,a.uid,sent.entry)
    }
    fun changePassword(c:Context,value:String)=synchronized(lock){
        if(BackupPasswordVault.get(c)!=value){
            SmartStoragePrefs.enableSync(c,false)
            SmartStoragePrefs.enableDriveBackup(c,false)
            SmartStoragePrefs.enableLocal(c,false)
            BackupPasswordVault.set(c,value)
            SmartStoragePrefs.newBackupGeneration(c)
        }
    }
    fun legacyActive(c:Context):Boolean{
        val p=LocalStore(c).read()
        return p.excel.target==StorageTarget.DRIVE||p.attachments.target==StorageTarget.DRIVE||MasterWorkbook(c).bound()!=null
    }
    /** Explicit user-approved migration: verify a portable local backup before touching old
     * settings; serialize against the legacy worker; archive pending workbook bytes; retain all external files. */
    fun migrateLegacy(c:Context)=synchronized(lock){
        SyncWorker.withStorageLock{
            if(!legacyActive(c))return@withStorageLock
            val key=password(c)
            val workspace=WorkspaceStore(c).read()
            val entry=LocalSmartStorage(c).backup(workspace,key,false)
            SmartStoragePrefs.saved(c,false,entry,SmartArchives.hash(workspace))
            val local=LocalStore(c);val previous=local.read();val workbook=MasterWorkbook(c)
            check(WorkspaceStore(c).read()==workspace){"Local data changed; retry with latest workspace"}
            // Stop future provider writes first. If detachment fails the existing binding stays
            // blocked; retry safely, never resume writing to an uncertain previous target.
            local.save(previous.copy(excel=StorageChoice(),attachments=StorageChoice()))
            if(workbook.bound()!=null){if(workbook.hasPending())workbook.archivePendingAndDetach() else workbook.forgetBinding()}
            check(!legacyActive(c))
            SyncWorker.enqueue(c)
        }
    }
    /** Conservative immutable revision protocol. The previous local state is archived before any
     * remote apply; concurrent local edits abort the compare-and-replace. Multiple remote heads
     * or overlapping changes stop synchronization, retaining every version. */
    fun sync(c:Context):Boolean=synchronized(lock){
        val a=account(c);val key=password(c)
        if(legacyActive(c))throw LegacyStorageLink()
        val store=WorkspaceStore(c);val local=store.read();val localHash=SmartArchives.hash(local)
        val drive=DriveSmartStorage.open(c)
        val revisions=drive.revisions()
        val head=WorkspaceMerge.head(revisions)
        val base=SmartStoragePrefs.baseline(c,a.uid)
        fun stillLinked(){check(account(c).uid==a.uid&&BackupPasswordVault.get(c)==key&&!legacyActive(c))}
        if(head==null){
            if(base!=null)throw SmartStorageConflict()
            if(local.pristine())return@synchronized false
            stillLinked()
            val sent=drive.publish(local,key,null)
            SmartStoragePrefs.synced(c,a.uid,sent.entry)
            return@synchronized true
        }
        val remoteHash=requireNotNull(head.entry.hash)
        val remoteRev=requireNotNull(head.entry.revision)
        if(localHash==remoteHash){
            if(base==null||base.revision!=remoteRev||base.hash!=remoteHash){val checked=drive.inspect(head.entry,key);checked.close()}
            stillLinked();SmartStoragePrefs.synced(c,a.uid,head.entry)
            return@synchronized true
        }
        // First connection with existing remote data requires explicit restore or matching data.
        if(base==null)throw SmartStorageConflict()
        val ancestor=revisions.firstOrNull{it.entry.revision==base.revision&&it.entry.hash==base.hash}?:throw SmartStorageConflict()
        if(remoteRev==base.revision){
            stillLinked()
            val sent=drive.publish(local,key,remoteRev)
            SmartStoragePrefs.synced(c,a.uid,sent.entry)
            return@synchronized true
        }
        val remote=drive.inspect(head.entry,key)
        try{
            val merged=if(localHash==base.hash)remote.workspace else {
                val previous=drive.inspect(ancestor.entry,key)
                try{WorkspaceMerge.merge(previous.workspace,local,remote.workspace)}finally{previous.close()}
            }
            val mergedHash=SmartArchives.hash(merged)
            stillLinked()
            preserve(c,local,key)
            BackupArchive(c).stageMedia(remote)
            stillLinked()
            store.replace(local,merged,false)
            SyncWorker.enqueue(c)
            SmartStoragePrefs.synced(c,a.uid,head.entry)
            if(mergedHash!=remoteHash){
                stillLinked()
                val sent=drive.publish(merged,key,remoteRev)
                SmartStoragePrefs.synced(c,a.uid,sent.entry)
            }
            true
        }finally{remote.close()}
    }
}

class SmartStorageWorker(context:Context,parameters:WorkerParameters):Worker(context,parameters){
    companion object{
        private const val PERIODIC="hatchtracker-smart-storage-periodic"
        private const val NOW="hatchtracker-smart-storage-now"
        private fun active(c:Context)=SmartStoragePrefs.localAuto(c)||SmartStoragePrefs.driveAuto(c)||SmartStoragePrefs.sync(c)
        fun install(c:Context){
            runCatching{
                val wm=WorkManager.getInstance(c)
                if(!active(c)){wm.cancelUniqueWork(PERIODIC);wm.cancelUniqueWork(NOW);return}
                wm.enqueueUniquePeriodicWork(PERIODIC,ExistingPeriodicWorkPolicy.UPDATE,
                    PeriodicWorkRequestBuilder<SmartStorageWorker>(SmartStoragePrefs.interval(c).toLong(),TimeUnit.MINUTES)
                        .setBackoffCriteria(BackoffPolicy.EXPONENTIAL,30,TimeUnit.SECONDS).build())
                enqueue(c)
            }
        }
        fun enqueue(c:Context){
            if(active(c))runCatching{WorkManager.getInstance(c).enqueueUniqueWork(NOW,ExistingWorkPolicy.KEEP,
                OneTimeWorkRequestBuilder<SmartStorageWorker>().setBackoffCriteria(BackoffPolicy.EXPONENTIAL,30,TimeUnit.SECONDS).build())}
        }
    }
    override fun doWork():Result{
        val c=applicationContext
        var retry=false
        fun attempt(cloud:Boolean,action:()->Boolean){
            try{action()}
            catch(e:DriveConsentRequired){SmartStoragePrefs.status(c,cloud,"permission")}
            catch(e:DriveAuthorizationFailure){SmartStoragePrefs.status(c,cloud,"auth_"+e.status);if(cloud)SmartStoragePrefs.driveDiagnostic(c,e);if(StorageReliability.retryable(e))retry=true}
            catch(e:SmartStorageConflict){SmartStoragePrefs.status(c,cloud,"conflict")}
            catch(e:DriveServiceFailure){SmartStoragePrefs.status(c,cloud,e.kind.name.lowercase(java.util.Locale.ROOT));if(cloud)SmartStoragePrefs.driveDiagnostic(c,e);if(StorageReliability.retryable(e))retry=true}
            catch(e:Exception){SmartStoragePrefs.status(c,cloud,"pending");if(cloud)SmartStoragePrefs.driveDiagnostic(c,e);if(StorageReliability.retryable(e)||!cloud)retry=true}
        }
        if(SmartStoragePrefs.localAuto(c))attempt(false){SmartStorageCoordinator.backup(c,false,true)}
        if(SmartStoragePrefs.sync(c))try{SmartStorageCoordinator.sync(c)}catch(_:DriveConsentRequired){SmartStoragePrefs.syncStatus(c,"permission")}catch(e:DriveAuthorizationFailure){SmartStoragePrefs.syncStatus(c,"auth_"+e.status);SmartStoragePrefs.driveDiagnostic(c,e);if(StorageReliability.retryable(e))retry=true}catch(_:SmartStorageConflict){SmartStoragePrefs.syncStatus(c,"conflict")}catch(_:LegacyStorageLink){SmartStoragePrefs.syncStatus(c,"legacy")}catch(e:DriveServiceFailure){SmartStoragePrefs.syncStatus(c,e.kind.name.lowercase(java.util.Locale.ROOT));SmartStoragePrefs.driveDiagnostic(c,e);if(StorageReliability.retryable(e))retry=true}catch(e:Exception){SmartStoragePrefs.syncStatus(c,"pending");SmartStoragePrefs.driveDiagnostic(c,e);if(StorageReliability.retryable(e))retry=true}
        // Independent cloud backup is still safe even when synchronization detects a conflict.
        if(SmartStoragePrefs.driveAuto(c))attempt(true){SmartStorageCoordinator.backup(c,true,true)}
        return if(retry&&runAttemptCount<5)Result.retry() else Result.success()
    }
}
