package com.hatchtracker.app

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import java.io.File
import java.io.IOException
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

internal data class SmartBackupEntry(val id:String,val name:String,val modified:Long,val path:String,val cloud:Boolean,val revision:String?=null,val hash:String?=null,val ownerUid:String?=null)

/** Use only Android-granted shared directories. Prefer primary:HatchTracker, then Documents/HatchTracker.
 * A grant on Documents permits creation of its HatchTracker child. No broad storage permission. */
internal class LocalSmartStorage(private val c:Context) {
    companion object {
        const val AUTH="com.android.externalstorage.documents"
        const val DIRECT="primary:HatchTracker"
        const val FALLBACK="primary:Documents/HatchTracker"
        const val DOCUMENTS="primary:Documents"
        fun initialUri():Uri=DocumentsContract.buildDocumentUri(AUTH,DOCUMENTS)
        fun supported(tree:Uri):Boolean=tree.authority==AUTH && runCatching{DocumentsContract.getTreeDocumentId(tree) in listOf(DIRECT,FALLBACK,DOCUMENTS)}.getOrDefault(false)
        fun pathFor(id:String)=if(id==DIRECT)"Internal Storage/HatchTracker" else "Internal Storage/Documents/HatchTracker"
    }
    private data class Folder(val tree:Uri,val uri:Uri,val path:String,val writable:Boolean)
    private val resolver=c.contentResolver
    private fun folders(create:Boolean=false):List<Folder>{
        val grants=resolver.persistedUriPermissions.filter{it.isReadPermission&&supported(it.uri)}
        val result=mutableListOf<Folder>()
        for(id in listOf(DIRECT,FALLBACK)){
            grants.filter{DocumentsContract.getTreeDocumentId(it.uri)==id}.forEach{g->
                val j=SafJournal(c,g.uri)
                val root=j.root()
                val exists=runCatching{resolver.query(root,arrayOf(Document.COLUMN_MIME_TYPE),null,null,null)?.use{it.moveToFirst()&&it.getString(0)==Document.MIME_TYPE_DIR}==true}.getOrDefault(false)
                if(exists)result.add(Folder(g.uri,root,pathFor(id),g.isWritePermission))
            }
        }
        if(result.none{it.path==pathFor(FALLBACK)}){
            grants.firstOrNull{DocumentsContract.getTreeDocumentId(it.uri)==DOCUMENTS}?.let{g->
                val j=SafJournal(c,g.uri)
                val child=j.child(j.root(),"HatchTracker",Document.MIME_TYPE_DIR,create&&g.isWritePermission&&result.none{it.writable})
                if(child!=null)result.add(Folder(g.uri,child,pathFor(FALLBACK),g.isWritePermission))
            }
        }
        return result.distinctBy{it.path}
    }
    fun authorized()=resolver.persistedUriPermissions.any{it.isReadPermission&&supported(it.uri)}
    fun prepare():String{
        val folder=folders(true).firstOrNull{it.writable}?:throw IOException("Shared storage permission required")
        val j=SafJournal(c,folder.tree)
        val backups=j.child(folder.uri,"Backups",Document.MIME_TYPE_DIR,true)?:throw IOException("Backup folder unavailable")
        val name="HatchTracker-Connection-v1.txt"
        val doc=j.child(backups,name,"text/plain",true)?:throw IOException("Connection marker unavailable")
        val expected="HatchTracker connection verification v1\n".toByteArray(Charsets.UTF_8)
        val old=j.read(doc,1024)
        if(old.isEmpty()){j.compareAndWrite(doc,old,expected)}else check(old.contentEquals(expected)){"Connection marker differs"}
        check(j.read(doc,1024).contentEquals(expected)){"Local verification failed"}
        return folder.path
    }
    fun writeAuthorized()=resolver.persistedUriPermissions.any{it.isReadPermission&&it.isWritePermission&&supported(it.uri)}
    fun folderUri():Uri?=folders().firstOrNull{it.writable}?.uri?:folders().firstOrNull()?.uri
    fun location():String?=folders().firstOrNull{it.writable}?.path?:folders().firstOrNull()?.path
    private fun entries(folder:Folder,parent:Uri,path:String):List<SmartBackupEntry>{
        val list=DocumentsContract.buildChildDocumentsUriUsingTree(folder.tree,DocumentsContract.getDocumentId(parent))
        val out=mutableListOf<SmartBackupEntry>()
        resolver.query(list,arrayOf(Document.COLUMN_DOCUMENT_ID,Document.COLUMN_DISPLAY_NAME,Document.COLUMN_LAST_MODIFIED),null,null,null)?.use{q->
            check(!q.extras.getBoolean(DocumentsContract.EXTRA_LOADING,false))
            while(q.moveToNext()){
                val name=q.getString(1)?:continue
                if(name.startsWith("HatchTracker-Backup-")&&(name.endsWith(".htb")||name.endsWith(".zip")))
                    out.add(SmartBackupEntry(DocumentsContract.buildDocumentUriUsingTree(folder.tree,q.getString(0)).toString(),name,q.getLong(2),path,false))
            }
            check(!q.extras.getBoolean(DocumentsContract.EXTRA_LOADING,false))
        }?:throw IOException("Local folder listing unavailable")
        return out
    }
    private fun recoveryDirectory()=File(c.filesDir,"sync-recovery")
    private fun privateEntries()=recoveryDirectory().listFiles()?.filter{it.isFile&&it.name.matches(Regex("[a-f0-9]{64}\\.htb"))}?.map{SmartBackupEntry("private:"+it.name,it.name,it.lastModified(),"HatchTracker / Recovery",false)}.orEmpty()
    fun list():List<SmartBackupEntry> = (folders().flatMap{f->
        val j=SafJournal(c,f.tree)
        val backup=j.child(f.uri,"Backups",Document.MIME_TYPE_DIR,false)
        entries(f,f.uri,f.path)+(backup?.let{entries(f,it,f.path+"/Backups")}.orEmpty())
    }+privateEntries()).distinctBy{it.id}.sortedByDescending{it.modified}
    fun backup(w:Workspace,password:String,daily:Boolean):SmartBackupEntry {
        val folder=folders(true).firstOrNull{it.writable}?:throw IOException("Shared storage permission required")
        val j=SafJournal(c,folder.tree)
        listOf("Data","Attachments","Exports").forEach{j.child(folder.uri,it,Document.MIME_TYPE_DIR,true)}
        val target=j.child(folder.uri,"Backups",Document.MIME_TYPE_DIR,true)?:throw IOException("Backup directory unavailable")
        val hash=SmartArchives.hash(w)
        val stamp=LocalDateTime.now().format(DateTimeFormatter.ofPattern(if(daily)"yyyyMMdd" else "yyyyMMdd-HHmmss"))
        val name="HatchTracker-Backup-"+stamp+"-"+hash.take(16)+".htb"
        val doc=j.child(target,name,"application/octet-stream",true)?:throw IOException("Backup file unavailable")
        val entry=SmartBackupEntry(doc.toString(),name,System.currentTimeMillis(),folder.path+"/Backups",false)
        val empty=(resolver.openInputStream(doc)?:throw IOException("Backup read unavailable")).use{it.read()==-1}
        if(empty){
            val file=SmartArchives.create(c,w,password)
            try{
                SafeExport.requireEmpty(c,doc)
                (resolver.openOutputStream(doc,"wt")?:throw IOException("Backup write unavailable")).use{o->file.inputStream().use{SmartArchives.copyLimited(it,o)}}
            }finally{file.delete()}
        }
        val preview=inspect(entry,password)
        try{check(SmartArchives.hash(preview.workspace)==hash){"Existing backup differs; retained"}}finally{preview.close()}
        return entry
    }
    fun inspect(entry:SmartBackupEntry,password:String?):BackupArchive.Preview{
        check(!entry.cloud)
        if(entry.id.startsWith("private:")){
            val name=entry.id.removePrefix("private:");require(name.matches(Regex("[a-f0-9]{64}\\.htb")))
            val file=File(recoveryDirectory(),name);check(file.isFile&&file.canonicalFile.parentFile==recoveryDirectory().canonicalFile)
            return SmartArchives.inspect(c,file,password)
        }
        val tmp=File.createTempFile("ht-local-read-", ".htb",c.cacheDir)
        try{
            (resolver.openInputStream(Uri.parse(entry.id))?:throw IOException("Backup unavailable")).use{i->tmp.outputStream().use{o->SmartArchives.copyLimited(i,o)}}
            return SmartArchives.inspect(c,tmp,password,legacyAllowed=true)
        }finally{tmp.delete()}
    }
}
