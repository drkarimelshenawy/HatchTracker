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
    private fun selectionToken(choice:StorageChoice)=choice.target.name+"|"+choice.treeUri.orEmpty()
    fun matchesSelection(choice:StorageChoice)=prefs.getString("selection",null)==selectionToken(choice)
    fun forgetBinding(){synchronized(lock){check(!hasPending()){"Resolve or preserve pending write before changing binding"};check(prefs.edit().remove("uri").remove("selection").commit()){"Cannot clear binding"}}}
    fun materialize(workspace:Workspace):ByteArray=synchronized(lock){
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
    private fun finishPending(uri:Uri){
        val hash=prefs.getString("pendingHash",null)?:return
        val target=get(pending)?:throw IOException("Pending workbook missing")
        check(digest(target)==hash){"Pending workbook integrity failure"}
        val before=get(expected)?:throw IOException("Expected workbook missing")
        val actual=provider(uri)
        if(!actual.contentEquals(target)){
            if(!actual.contentEquals(before))throw IOException("Provider workbook differs; external change or interrupted write. No overwrite.")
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
        val target=materialize(workspace)
        val uri=Uri.parse(bound()?:throw IOException("No linked workbook"))
        finishPending(uri)
        val old=get(expected)?:throw IOException("Expected workbook missing")
        val actual=provider(uri)
        if(!actual.contentEquals(old))throw IOException("External change detected; no overwrite")
        if(target.contentEquals(old))return@synchronized
        atomic(pending,target);state("pendingHash",digest(target));finishPending(uri)
    }
    fun hasPending():Boolean=prefs.contains("pendingHash")
}
