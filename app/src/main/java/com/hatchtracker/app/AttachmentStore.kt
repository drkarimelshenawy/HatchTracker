package com.hatchtracker.app

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract.Document
import android.provider.OpenableColumns
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.UUID

/** Local copy is authoritative for retries. Provider success means verified readback, not cloud upload. */
class AttachmentStore(private val context:Context) {
    companion object { private val lock=Any(); private const val LIMIT=32L*1024*1024 }
    private val resolver=context.contentResolver
    private val root=File(context.filesDir,"attachments-v1").apply{check(isDirectory||mkdirs())}
    fun file(a:Attachment):File {
        require(UUID.fromString(a.id).toString()==a.id)
        return File(root,a.id)
    }
    private fun hash(f:File):String= f.inputStream().use{input->
        val md=MessageDigest.getInstance("SHA-256"); val b=ByteArray(32768)
        while(true){val n=input.read(b);if(n<0)break;md.update(b,0,n)}
        md.digest().joinToString(""){"%02x".format(it.toInt() and 255)}
    }
    fun stage(uri:Uri,record:Hatch):Attachment=synchronized(lock){
        val id=UUID.randomUUID().toString()
        val mime=resolver.getType(uri)?: "application/octet-stream"
        require(mime.startsWith("image/")||mime=="application/pdf"){"Only images and PDF are supported in this build"}
        val name=resolver.query(uri,arrayOf(OpenableColumns.DISPLAY_NAME),null,null,null)?.use{c->if(c.moveToFirst())c.getString(0) else null}?:id
        val ext=when(mime){"image/jpeg"->"jpg";"image/png"->"png";"image/webp"->"webp";"image/gif"->"gif";"image/heic"->"heic";"image/heif"->"heif";"application/pdf"->"pdf";else->"img"}
        val f=File(root,id)
        try{
            val input=resolver.openInputStream(uri)?:throw IOException("No source stream")
            input.use{i->f.outputStream().use{o->val b=ByteArray(32768);var size=0L;while(true){val n=i.read(b);if(n<0)break;size+=n;if(size>LIMIT)throw IOException("Attachment exceeds 32 MiB");o.write(b,0,n)};o.fd.sync()}}
            require(f.length()>0){"Empty attachment"}
            val day=record.day.toString()
            val path="Attachments/"+day.take(4)+"/"+day.substring(5,7)+"/"+day+"/Hatch-"+record.number.toString().padStart(3,'0')+"-"+record.id+"/"+id+"."+ext
            Attachment(id,record.id,name,mime,f.length(),hash(f),path)
        }catch(e:Exception){f.delete();throw e}
    }
    fun verified(a:Attachment):File=file(a).also{check(it.isFile&&it.length()==a.size&&hash(it)==a.sha256){"Local attachment integrity failed"}}
    /** A duplicate selection can also restore an exact missing local copy. */
    fun retainDuplicate(existing:Attachment,staged:Attachment)=synchronized(lock){
        require(existing.sha256==staged.sha256&&existing.size==staged.size)
        val source=verified(staged)
        val target=file(existing)
        if(!target.exists()){
            val atomic=android.util.AtomicFile(target)
            val out=atomic.startWrite()
            try{source.inputStream().use{it.copyTo(out)};atomic.finishWrite(out)}
            catch(e:Exception){atomic.failWrite(out);throw e}
        }
        verified(existing)
        // Do not remove the only recoverable copy if an integrity check failed.
        source.delete()
        Unit
    }
    fun recover(a:Attachment,tree:Uri):Attachment=synchronized(lock){
        val target=file(a)
        if(target.exists()){verified(a);return@synchronized a}
        val j=SafJournal(context,tree)
        val parts=a.relativePath.split("/")
        require(parts.size==6&&parts.first()=="Attachments"&&parts.last().startsWith(a.id+"."))
        var parent=j.root()
        parts.dropLast(1).forEach{n->parent=j.child(parent,n,Document.MIME_TYPE_DIR,false)?:throw IOException("Recovery folder unavailable")}
        val uri=j.child(parent,parts.last(),a.mime,false)?:throw IOException("Recovery attachment unavailable")
        val bytes=j.read(uri)
        require(bytes.size.toLong()==a.size&&SafJournal.sha(bytes)==a.sha256){"Recovery hash mismatch"}
        val atomic=android.util.AtomicFile(target)
        val output=atomic.startWrite()
        try{output.write(bytes);atomic.finishWrite(output)}catch(e:Exception){atomic.failWrite(output);throw e}
        verified(a)
        a.copy(verifiedTree=tree.toString())
    }
    fun sync(a:Attachment,tree:Uri):Attachment=synchronized(lock){
        val bytes=verified(a).readBytes()
        val journal=SafJournal(context,tree)
        val parts=a.relativePath.split("/")
        require(parts.size==6 && parts.first()=="Attachments" && parts.last().startsWith(a.id+"."))
        var parent=journal.root()
        parts.dropLast(1).forEach{n->parent=journal.child(parent,n,Document.MIME_TYPE_DIR,true)?:throw IOException("Folder unavailable")}
        val uri=journal.child(parent,parts.last(),a.mime,true)?:throw IOException("File unavailable")
        val actual=journal.read(uri)
        if(!actual.contentEquals(bytes)){
            // Only write a newly empty document; never overwrite a different or partial file.
            check(actual.isEmpty()){"Provider attachment differs; local copy retained"}
            journal.compareAndWrite(uri,actual,bytes)
        }
        check(SafJournal.sha(journal.read(uri))==a.sha256){"Provider hash mismatch"}
        a.copy(verifiedTree=tree.toString())
    }
}
