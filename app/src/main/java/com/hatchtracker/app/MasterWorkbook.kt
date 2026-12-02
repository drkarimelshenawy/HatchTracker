package com.hatchtracker.app

import android.content.Context
import android.net.Uri
import android.util.AtomicFile
import java.io.File
import java.io.IOException
import java.io.FileNotFoundException
import java.security.MessageDigest

/**
 * Local workbook materialization and explicit new-document binding.
 * The durable Workspace snapshot remains the write-ahead recovery source during this phase.
 * No import of arbitrary existing XLSX, no blind overwrite, no claim of cloud confirmation.
 * Provider operations must run on IO. Shared lock serializes all binding operations.
 */
class MasterWorkbook(private val context:Context) {
    companion object {
        private val lock=Any()
        const val MIME="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
        private const val LIMIT=32*1024*1024
    }
    private val resolver=context.contentResolver
    private val prefs=context.getSharedPreferences("master-workbook",Context.MODE_PRIVATE)
    private val directory=File(context.filesDir,"workbook").apply{if(!isDirectory&&!mkdirs())throw IOException("Cannot prepare workbook storage")}
    private val local=AtomicFile(File(directory,"HatchTracker.xlsx"))
    private val expected=AtomicFile(File(directory,"expected-provider.xlsx"))
    private val pending=AtomicFile(File(directory,"pending-provider.xlsx"))
    private fun atomic(file:AtomicFile,bytes:ByteArray){
        val stream=file.startWrite()
        try{stream.write(bytes);file.finishWrite(stream)}catch(e:Exception){file.failWrite(stream);throw e}
    }
    private fun get(file:AtomicFile):ByteArray?=try{file.openRead().use{read(it)}}catch(e:FileNotFoundException){if(file.baseFile.exists())throw e else null}
    private fun read(input:java.io.InputStream):ByteArray{
        val out=java.io.ByteArrayOutputStream();val buffer=ByteArray(32768)
        while(true){val n=input.read(buffer);if(n<0)break;if(out.size()+n>LIMIT)throw IOException("Workbook size limit");out.write(buffer,0,n)}
        return out.toByteArray()
    }
    private fun provider(uri:Uri):ByteArray=(resolver.openInputStream(uri)?:throw IOException("No provider read stream")).use{read(it)}
    private fun state(key:String,value:String?) {
        val e=prefs.edit();if(value==null)e.remove(key)else e.putString(key,value)
        if(!e.commit())throw IOException("Workbook binding journal failed")
    }
    private fun digest(bytes:ByteArray)=MessageDigest.getInstance("SHA-256").digest(bytes).joinToString(""){"%02x".format(it.toInt() and 255)}
    fun bound():String?=prefs.getString("uri",null)
    /** Always acquire binding lock before workspace lock. Prevent restore/sync lock inversion. */
    internal fun <T> withUnbound(action:()->T):T=synchronized(lock){
        check(bound()==null){"Detach external workbook before restoring"}
        action()
    }
    private fun selectionToken(choice:StorageChoice)=choice.target.name+"|"+choice.treeUri.orEmpty()
    fun matchesSelection(choice:StorageChoice)=prefs.getString("selection",null)==selectionToken(choice)
    fun forgetBinding(){synchronized(lock){check(!hasPending()){"Resolve or preserve pending write before changing binding"};check(prefs.edit().remove("uri").remove("selection").commit()){"Cannot clear binding"}}}
    private fun requireCurrent(workspace:Workspace){
        fun portable(w:Workspace)=w.copy(attachments=w.attachments.map{it.copy(verifiedTree=null)})
        check(portable(WorkspaceStore(context).read())==portable(workspace)){"Local data changed; retry with latest workspace"}
    }
    private fun requireSelection(selection:StorageChoice){
        check(LocalStore(context).read().excel==selection){"Excel destination changed; old file retained"}
    }
    /** Explicitly abandon an unresolved provider binding only after archiving its journal locally.
     * The external document is untouched. A newly selected folder can be bound independently. */
    fun archivePendingAndDetach():Unit=synchronized(lock){
        val uri=bound()?:throw IOException("No linked workbook")
        val hash=prefs.getString("pendingHash",null)?:throw IOException("No pending write")
        val target=get(pending)?:throw IOException("Pending workbook missing")
        val before=get(expected)?:throw IOException("Expected workbook missing")
        check(digest(target)==hash){"Pending workbook integrity failure"}
        val archive=File(directory,"detached-"+java.util.UUID.randomUUID())
        check(archive.mkdir()){"Cannot prepare local recovery archive"}
        val archivedTarget=AtomicFile(File(archive,"pending.xlsx"))
        val archivedBefore=AtomicFile(File(archive,"previous.xlsx"))
        val metadata=AtomicFile(File(archive,"binding.json"))
        val json=org.json.JSONObject().put("uri",uri).put("pendingSha256",hash).put("previousSha256",digest(before))
            .put("selection",prefs.getString("selection","").orEmpty()).toString().toByteArray(Charsets.UTF_8)
        atomic(archivedTarget,target);atomic(archivedBefore,before);atomic(metadata,json)
        check(get(archivedTarget)?.contentEquals(target)==true&&get(archivedBefore)?.contentEquals(before)==true&&get(metadata)?.contentEquals(json)==true){"Recovery archive verification failed"}
        check(prefs.edit().remove("uri").remove("selection").remove("pendingHash").commit()){"Cannot detach binding"}
    }
    fun materialize(workspace:Workspace):ByteArray=synchronized(lock){
        requireCurrent(workspace)
        val bytes=Workbook.make(workspace)
        if(bytes.size>LIMIT)throw IOException("Workbook size limit")
        atomic(local,bytes)
        if(get(local)?.contentEquals(bytes)!=true)throw IOException("Local workbook readback failed")
        bytes
    }
    /** Only called after explicit CreateDocument user action. Existing nonempty documents are never adopted. */
    fun bindNew(uri:Uri,workspace:Workspace,selection:StorageChoice)=synchronized(lock){
        check(bound()==null){"Existing binding retained"}
        val access=resolver.persistedUriPermissions.any{it.uri==uri&&it.isReadPermission&&it.isWritePermission}
        check(access){"Persistent read/write access required"}
        val before=provider(uri)
        check(before.isEmpty()){"Document is not empty; no changes made"}
        val target=materialize(workspace)
        // Persist expected empty state and exact pending target before binding/first write.
        atomic(expected,before);atomic(pending,target)
        check(prefs.edit().putString("uri",uri.toString()).putString("selection",selectionToken(selection)).putString("pendingHash",digest(target)).commit()){"Binding journal failed"}
        finishPending(uri)
    }
    /** Create or recover the exact file in the explicitly selected tree; never create duplicates. */
    fun bindSelectedTree(workspace:Workspace,selection:StorageChoice)=synchronized(lock){
        check(selection.target==StorageTarget.DRIVE && !selection.treeUri.isNullOrBlank())
        check(bound()==null){"Existing binding retained"}
        requireCurrent(workspace);requireSelection(selection)
        val tree=Uri.parse(selection.treeUri)
        val access=resolver.persistedUriPermissions.any{it.uri==tree&&it.isReadPermission&&it.isWritePermission}
        check(access){"Persistent tree permission required"}
        val journal=SafJournal(context,tree)
        requireSelection(selection)
        val uri=journal.child(journal.root(),"HatchTracker.xlsx",MIME,true)?:throw IOException("Workbook unavailable")
        val before=provider(uri)
        if(before.isEmpty()){
            val target=materialize(workspace)
            atomic(expected,before);atomic(pending,target)
            check(prefs.edit().putString("uri",uri.toString()).putString("selection",selectionToken(selection)).putString("pendingHash",digest(target)).commit())
            finishPending(uri)
        }else{
            val imported=WorkbookRecovery.restore(before)
            check(WorkspaceCodec.encode(imported,true).contentEquals(WorkspaceCodec.encode(workspace,true))){"Existing workbook contains different data. Use recovery in an empty workspace; no overwrite."}
            atomic(expected,before)
            check(prefs.edit().putString("uri",uri.toString()).putString("selection",selectionToken(selection)).commit())
        }
        Unit
    }
    /** Inspect the exact workbook in the selected folder, without creating or modifying a document. */
    fun previewSelectedTree(selection:StorageChoice):Workspace=synchronized(lock){
        check(selection.target==StorageTarget.DRIVE&&!selection.treeUri.isNullOrBlank()){"Select a workbook folder first"}
        check(bound()==null){"Detach external workbook before restoring"}
        requireSelection(selection)
        check(WorkspaceStore(context).read().pristine()){"Restore requires an empty workspace"}
        val tree=Uri.parse(selection.treeUri)
        check(resolver.persistedUriPermissions.any{it.uri==tree&&it.isReadPermission&&it.isWritePermission}){"Persistent tree permission required"}
        val journal=SafJournal(context,tree)
        val uri=journal.child(journal.root(),"HatchTracker.xlsx",MIME,false)?:throw IOException("No HatchTracker.xlsx in selected folder")
        val workspace=WorkbookRecovery.restore(provider(uri))
        requireSelection(selection)
        workspace
    }
    /** Recheck the reviewed source and restore while the binding lock is held.
     * Local restore is the commit point; the worker can subsequently bind the exact existing workbook.
     * Never overwrite a changed workbook or discard recovered data because binding is unavailable. */
    fun restoreSelectedTree(selection:StorageChoice,reviewed:Workspace,store:WorkspaceStore)=synchronized(lock){
        check(previewSelectedTree(selection)==reviewed){"Workbook changed; reopen recovery"}
        requireSelection(selection)
        store.restoreEmpty(reviewed)
    }
    data class RemotePreview(val before:Workspace,val incoming:Workspace,val sha256:String)
    /** Read-only review for sequential device handoff. No automatic merge or provider write. */
    fun previewRemote(selection:StorageChoice):RemotePreview=synchronized(lock){
        check(matchesSelection(selection)&&selection.target==StorageTarget.DRIVE){"Select the linked workbook folder"}
        check(!hasPending()){"Pending write must be resolved first"}
        requireSelection(selection)
        val uri=Uri.parse(bound()?:throw IOException("No linked workbook"))
        val baseline=WorkbookRecovery.restore(get(expected)?:throw IOException("Missing last verified workbook"))
        val current=WorkspaceStore(context).read()
        val raw=provider(uri)
        val incoming=WorkbookRecovery.restore(raw)
        RemoteHandoff.requireClean(baseline,current,incoming)
        RemotePreview(WorkspaceCodec.validate(current),WorkspaceCodec.validate(incoming),digest(raw))
    }
    /** Commit local data only after reviewing exact remote bytes and rechecking local edits.
     * Retain the old local workbook and snapshot, and never write the remote document here. */
    fun acceptRemote(selection:StorageChoice,reviewed:RemotePreview,store:WorkspaceStore)=synchronized(lock){
        check(previewRemote(selection)==reviewed){"Local or remote data changed; reopen the preview"}
        val uri=Uri.parse(bound()?:throw IOException("No linked workbook"))
        val raw=provider(uri)
        check(digest(raw)==reviewed.sha256){"Remote file changed; reopen the preview"}
        requireSelection(selection)
        val old=store.read()
        check(WorkspaceCodec.validate(old)==reviewed.before){"Local data changed"}
        val archive=File(directory,"handoff-"+java.util.UUID.randomUUID())
        check(archive.mkdir()){"Cannot prepare recovery archive"}
        atomic(AtomicFile(File(archive,"previous.json")),WorkspaceCodec.encode(old,true))
        atomic(AtomicFile(File(archive,"previous.xlsx")),get(expected)?:throw IOException("Missing verified workbook"))
        val next=RemoteHandoff.withLocalReceipts(old,reviewed.incoming)
        store.replace(old,next,false)
        // If interrupted after local commit, the previous local snapshot remains archived;
        // future provider writes still refuse mismatched expected bytes.
        atomic(expected,raw)
        SyncWorker.enqueue(context)
    }
    fun exportLocal(workspace:Workspace,uri:Uri)=synchronized(lock){
        val bytes=materialize(workspace)
        check(provider(uri).isEmpty()){"Destination is not empty; no overwrite"}
        (resolver.openOutputStream(uri,"wt")?:throw IOException("No output stream")).use{it.write(bytes);it.flush()}
        check(provider(uri).contentEquals(bytes)){"Workbook readback mismatch"}
    }
    private fun finishPending(uri:Uri){
        val hash=prefs.getString("pendingHash",null)?:return
        val target=get(pending)?:throw IOException("Pending workbook missing")
        check(digest(target)==hash){"Pending workbook integrity failure"}
        val before=get(expected)?:throw IOException("Expected workbook missing")
        val actual=provider(uri)
        if(!actual.contentEquals(target)){
            if(!actual.contentEquals(before))throw IOException("Provider workbook differs; external change or interrupted write. No overwrite.")
            check(matchesSelection(LocalStore(context).read().excel)){"Excel destination changed; pending write retained"}
            (resolver.openOutputStream(uri,"wt")?:throw IOException("No provider write stream")).use{it.write(target);it.flush()}
            if(!provider(uri).contentEquals(target))throw IOException("Provider readback differs; pending retained")
        }
        // If interrupted between these operations, target still matches actual on next retry.
        atomic(expected,target)
        state("pendingHash",null)
    }
    /** Manual retry/reconcile in this phase. An unresolved previous write is reconciled first. */
    fun sync(workspace:Workspace,selection:StorageChoice)=synchronized(lock){
        check(matchesSelection(selection)){"Selected destination changed; old workbook retained"}
        requireSelection(selection)
        val target=materialize(workspace)
        val uri=Uri.parse(bound()?:throw IOException("No linked workbook"))
        finishPending(uri)
        val old=get(expected)?:throw IOException("Expected workbook missing")
        val actual=provider(uri)
        if(!actual.contentEquals(old))throw IOException("External change detected; no overwrite")
        if(target.contentEquals(old))return@synchronized
        requireCurrent(workspace);requireSelection(selection)
        atomic(pending,target);state("pendingHash",digest(target));finishPending(uri)
    }
    fun hasPending():Boolean=prefs.contains("pendingHash")
}
