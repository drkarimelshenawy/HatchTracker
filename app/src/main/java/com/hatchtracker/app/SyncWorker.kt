package com.hatchtracker.app

import android.content.Context
import android.net.Uri
import androidx.work.*
import java.util.concurrent.TimeUnit

/** Persistent, serialized background retry. Provider errors never roll back local edits.
 * WorkManager is advisory: Android may defer work. Cloud-server delivery is not inferred. */
class SyncWorker(context:Context,params:WorkerParameters):Worker(context,params){
    companion object {
        private val lock=Any()
        internal fun <T> withStorageLock(action:()->T):T=synchronized(lock){action()}
        private const val PERIODIC="hatchtracker-storage-periodic"
        private const val IMMEDIATE="hatchtracker-storage-now"
        fun install(c:Context){
            runCatching{
                WorkManager.getInstance(c).enqueueUniquePeriodicWork(PERIODIC,ExistingPeriodicWorkPolicy.KEEP,
                    PeriodicWorkRequestBuilder<SyncWorker>(15,TimeUnit.MINUTES)
                        .setBackoffCriteria(BackoffPolicy.EXPONENTIAL,30,TimeUnit.SECONDS).build())
                enqueue(c)
            }
        }
        fun enqueue(c:Context){
            // A saved local record must never be reported failed merely because enqueue failed.
            runCatching{WorkManager.getInstance(c).enqueueUniqueWork(IMMEDIATE,ExistingWorkPolicy.KEEP,
                OneTimeWorkRequestBuilder<SyncWorker>().setBackoffCriteria(BackoffPolicy.EXPONENTIAL,30,TimeUnit.SECONDS).build())}
        }
        fun status(c:Context)=c.getSharedPreferences("storage-status",Context.MODE_PRIVATE).getString("state","").orEmpty()
    }
    private fun status(state:String){applicationContext.getSharedPreferences("storage-status",Context.MODE_PRIVATE).edit().putString("state",state).apply()}
    override fun doWork():Result=synchronized(lock){
        val ctx=applicationContext
        try{
            status("running")
            val store=WorkspaceStore(ctx)
            var snapshot=store.read()
            val prefs=LocalStore(ctx).read()
            var pending=false
            if(prefs.attachments.target==StorageTarget.DRIVE){
                val tree=prefs.attachments.treeUri
                if(tree==null)pending=true else {
                    val profileMedia=ProfileMedia(ctx)
                    snapshot.profile.media().forEach{id->try{check(LocalStore(ctx).read().attachments==prefs.attachments);profileMedia.sync(id,Uri.parse(tree))}catch(e:Exception){pending=true}}
                    val engine=AttachmentStore(ctx)
                    val updated=snapshot.attachments.map{a->
                        try{check(LocalStore(ctx).read().attachments==prefs.attachments);if(!engine.file(a).exists())engine.recover(a,Uri.parse(tree)) else if(a.verifiedTree==tree)a else engine.sync(a,Uri.parse(tree))}catch(e:Exception){pending=true;a}
                    }
                    if(updated!=snapshot.attachments){
                        val next=snapshot.copy(attachments=updated)
                        store.replace(snapshot,next,false)
                        snapshot=next
                    }
                }
            }
            // Workbook-only recovery may contain references to files not yet restored on this device.
            val files=AttachmentStore(ctx)
            val media=ProfileMedia(ctx)
            if(snapshot.attachments.any{!files.file(it).isFile||files.file(it).length()!=it.size} ||
                snapshot.profile.media().any{!media.file(it).isFile})pending=true
            val workbook=MasterWorkbook(ctx)
            // When local storage is selected, never write to a previously bound external document.
            workbook.materialize(snapshot)
            if(prefs.excel.target==StorageTarget.DRIVE){
                if(workbook.bound()==null&&!snapshot.pristine()){try{if(LocalStore(ctx).read().excel==prefs.excel)workbook.bindSelectedTree(snapshot,prefs.excel) else pending=true}catch(e:Exception){pending=true}}
                if(workbook.bound()==null||!workbook.matchesSelection(prefs.excel))pending=true
                else {
                    // Reject stale destination selection: external binding needs explicit user confirmation.
                    if(LocalStore(ctx).read().excel!=prefs.excel){status("pending");return@synchronized Result.retry()}
                    try{workbook.sync(snapshot,prefs.excel)}catch(e:Exception){pending=true}
                }
            }
            if(store.read()!=snapshot||LocalStore(ctx).read()!=prefs)pending=true
            status(if(pending)"pending" else if(prefs.excel.target==StorageTarget.DRIVE||prefs.attachments.target==StorageTarget.DRIVE)"provider" else "local")
            if(pending)Result.retry() else Result.success()
        }catch(e:Exception){status("pending");Result.retry()}
    }
}
