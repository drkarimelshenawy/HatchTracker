package com.hatchtracker.app
import android.content.Context
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import java.util.zip.ZipEntry
import java.security.MessageDigest
import java.util.UUID

/** Portable backup includes all referenced binary attachments and the workspace. Never includes
 * device URI grants, credentials or AppCore identifiers. Existing workspaces are not overwritten. */
class BackupArchive(private val context:Context){
    private val attachmentStore=AttachmentStore(context)
    private val profileMedia=ProfileMedia(context)
    private val limit=512L*1024*1024
    private fun digest(f:File)=f.inputStream().use{i->
        val md=MessageDigest.getInstance("SHA-256");val b=ByteArray(32768)
        while(true){val n=i.read(b);if(n<0)break;md.update(b,0,n)}
        md.digest().joinToString(""){"%02x".format(it.toInt() and 255)}
    }
    fun create(w:Workspace,out:OutputStream){
        val portable=WorkspaceCodec.validate(w)
        require(portable.attachments.sumOf{it.size}<=limit)
        val files=portable.attachments.associateWith{attachmentStore.verified(it)}
        val media=portable.profile.media().associateWith{profileMedia.bytes(it)}
        val json=WorkspaceCodec.encode(portable,true);require(json.size<=32*1024*1024)
        require(1+files.size+media.size<=20001){"Backup entry limit"}
        require(files.keys.sumOf{it.size}+media.values.sumOf{it.size.toLong()}+json.size<=limit+32L*1024*1024){"Backup size limit"}
        ZipOutputStream(out).use{z->
            fun part(name:String,write:()->Unit){z.putNextEntry(ZipEntry(name));write();z.closeEntry()}
            part("workspace.json"){z.write(json)}
            files.forEach{(a,f)->part("attachments/"+a.id){f.inputStream().use{it.copyTo(z)}}}
            media.forEach{(id,bytes)->part("profile/"+id+".png"){z.write(bytes)}}
        }
    }
    class Preview(val workspace:Workspace,internal val directory:File){fun close(){directory.deleteRecursively()}}
    fun inspect(input:InputStream):Preview{
        val dir=File(context.cacheDir,"restore-"+UUID.randomUUID());check(dir.mkdir())
        try{
            val found=mutableSetOf<String>();var total=0L
            ZipInputStream(input).use{z->
                while(true){
                    val e=z.nextEntry?:break
                    require(!e.isDirectory&&found.add(e.name)&&found.size<=20001){"Invalid backup entries"}
                    val name=if(e.name=="workspace.json")"workspace.json" else if(e.name.matches(Regex("profile/[0-9a-f]{64}\\.png")))e.name.removePrefix("profile/") else {
                        require(e.name.startsWith("attachments/"))
                        val id=e.name.removePrefix("attachments/")
                        require(UUID.fromString(id).toString()==id);id
                    }
                    val f=File(dir,name);val b=ByteArray(32768);var size=0L
                    f.outputStream().use{o->
                        while(true){val n=z.read(b);if(n<0)break;size+=n;total+=n
                            require(size<=32L*1024*1024&&total<=limit+32L*1024*1024){"Backup size limit"}
                            o.write(b,0,n)}
                    };z.closeEntry()
                }
            }
            val w=WorkspaceCodec.validate(WorkspaceCodec.decode(File(dir,"workspace.json").readText()))
            require(found==setOf("workspace.json")+w.attachments.map{"attachments/"+it.id}+w.profile.media().map{"profile/"+it+".png"}){"Missing or unexpected attachment"}
            w.attachments.forEach{a->val f=File(dir,a.id);require(f.length()==a.size&&digest(f)==a.sha256){"Attachment integrity failure"}}
            w.profile.media().forEach{id->val f=File(dir,id+".png");require(f.length() in 1L..ProfileMedia.LIMIT.toLong()&&digest(f)==id){"Profile image integrity failed"}}
            return Preview(w,dir)
        }catch(e:Exception){dir.deleteRecursively();throw e}
    }
    internal fun stageMedia(preview:Preview){
        // Stage only verified immutable files; an existing different file is never overwritten.
        preview.workspace.attachments.forEach{a->
            val target=attachmentStore.file(a)
            if(target.exists()){attachmentStore.verified(a)}
            else {
                val atomic=android.util.AtomicFile(target);val output=atomic.startWrite()
                try{File(preview.directory,a.id).inputStream().use{it.copyTo(output)};atomic.finishWrite(output)}
                catch(e:Exception){atomic.failWrite(output);throw e}
                attachmentStore.verified(a)
            }
        }
        preview.workspace.profile.media().forEach{id->profileMedia.put(id,File(preview.directory,id+".png").readBytes())}
    }
    fun restore(preview:Preview,store:WorkspaceStore){
        check(store.read().pristine()&&MasterWorkbook(context).bound()==null){"Restore requires empty unbound workspace"}
        stageMedia(preview)
        store.restoreEmpty(preview.workspace)
    }
}
