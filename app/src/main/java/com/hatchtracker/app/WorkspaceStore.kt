package com.hatchtracker.app
import android.content.Context
import android.util.AtomicFile
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileNotFoundException
import java.time.LocalDate
import java.math.BigDecimal

/** Local durable working snapshot; provider sync must not mutate this on failure. */
class WorkspaceStore(private val context:Context){
    private val file=AtomicFile(File(context.filesDir,"workspace-v1.json"))
    private val legacy=LocalStore(context)
    companion object { private val lock=Any() }
    fun read():Workspace=synchronized(lock){
        val raw=try{file.openRead().bufferedReader().use{it.readText()}}catch(e:FileNotFoundException){
            if(file.baseFile.exists())throw e
            // Preserve the name-only directory data from the first QA build.
            val seed=Workspace.seeded()
            val previous=DirectoryKind.entries.flatMap{kind->legacy.entries(kind).map{entry->
                CatalogItem(entry.id,if(kind==DirectoryKind.CLIENTS)CatalogKind.CUSTOMER else CatalogKind.PRODUCT,entry.name)
            }}
            var result=seed
            previous.forEach{if(result.items.none{x->x.kind==it.kind && x.name.equals(it.name,true)})result=result.save(it)}
            write(result)
            return result
        }
        return WorkspaceCodec.validate(WorkspaceCodec.decode(raw),portable=false)
    }
    fun replace(expected:Workspace,w:Workspace,schedule:Boolean=true)=synchronized(lock){
        val current=read()
        fun portable(v:Workspace)=v.copy(attachments=v.attachments.map{it.copy(verifiedTree=null)})
        check(portable(current)==portable(expected)){"Local data changed; reopen the screen before saving"}
        val known=current.attachments.associateBy{it.id}
        val previous=expected.attachments.associateBy{it.id}
        // Merge provider receipts only when the caller did not explicitly update that receipt.
        val merged=w.copy(attachments=w.attachments.map{a->
            if(a.verifiedTree==previous[a.id]?.verifiedTree&&known[a.id]?.sha256==a.sha256)
                a.copy(verifiedTree=known[a.id]?.verifiedTree) else a
        })
        write(merged)
        if(schedule){SyncWorker.enqueue(context);SmartStorageWorker.enqueue(context)}
        Unit
    }
    /** Commit each staged file independently so a later import failure cannot discard earlier references. */
    fun appendAttachment(a:Attachment):Workspace=synchronized(lock){
        val current=read()
        val next=current.addAttachment(a)
        if(next!=current){write(next);SyncWorker.enqueue(context);SmartStorageWorker.enqueue(context)}
        next
    }
    fun restoreEmpty(w:Workspace)=MasterWorkbook(context).withUnbound{
        synchronized(lock){
            check(read().pristine()){"Restore requires a new, empty workspace; existing data retained"}
            write(WorkspaceCodec.validate(w))
        }
        SyncWorker.enqueue(context)
    }
    private fun write(w:Workspace){
        val bytes=WorkspaceCodec.encode(WorkspaceCodec.validate(w,portable=false))
        val s=file.startWrite()
        try{s.write(bytes);file.finishWrite(s)}catch(e:Exception){file.failWrite(s);throw e}
    }
}
