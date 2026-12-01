package com.hatchtracker.app
import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import java.io.IOException
import java.security.MessageDigest

/** Adapted from supplied Storage Test v0.3 AttachmentActivity childKey/lookup/checked/child.
 * Call from a single background executor. Never infer cloud upload from provider readback. */
class SafJournal(private val context:Context,private val tree:Uri) {
    private val resolver=context.contentResolver
    private val prefs=context.getSharedPreferences("saf-journal-v1",Context.MODE_PRIVATE)
    companion object { private val lock=Any()
        fun sha(bytes:ByteArray)=MessageDigest.getInstance("SHA-256").digest(bytes).joinToString(""){"%02x".format(it.toInt() and 255)}
    }
    private fun put(key:String,value:String){if(!prefs.edit().putString(key,value).commit())throw IOException("Persistent journal failed")}
    fun root():Uri=DocumentsContract.buildDocumentUriUsingTree(tree,DocumentsContract.getTreeDocumentId(tree))
    private fun lookup(parent:Uri,name:String,mime:String):Uri? {
        val list=DocumentsContract.buildChildDocumentsUriUsingTree(tree,DocumentsContract.getDocumentId(parent))
        var found:Uri?=null
        resolver.query(list,arrayOf(Document.COLUMN_DOCUMENT_ID,Document.COLUMN_DISPLAY_NAME,Document.COLUMN_MIME_TYPE),null,null,null)?.use{c->
            if(c.extras.getBoolean(DocumentsContract.EXTRA_LOADING,false))throw IOException("Provider listing still loading; retry without creating duplicates")
            while(c.moveToNext())if(name==c.getString(1)){
                if(found!=null)throw IOException("Duplicate child: "+name)
                if(mime!=c.getString(2))throw IOException("Unexpected MIME: "+name)
                found=DocumentsContract.buildDocumentUriUsingTree(tree,c.getString(0))
            }
        }?:throw IOException("Cannot list children")
        return found
    }
    private fun checked(u:Uri,name:String,mime:String):Uri{
        resolver.query(u,arrayOf(Document.COLUMN_DISPLAY_NAME,Document.COLUMN_MIME_TYPE),null,null,null)?.use{c->
            if(c.moveToFirst()&&name==c.getString(0)&&mime==c.getString(1))return u
        }
        throw IOException("Known document unavailable or changed; no replacement created")
    }
    fun child(parent:Uri,name:String,mime:String,create:Boolean):Uri?=synchronized(lock){
        require(name.isNotBlank() && '/' !in name && name!="." && name!="..")
        val key="child:"+sha((tree.toString()+"\n"+parent+"\n"+name+"\n"+mime).toByteArray())
        val known=prefs.getString(key,"").orEmpty()
        if(known.isNotEmpty()&&known!="CREATING")return@synchronized checked(Uri.parse(known),name,mime)
        val found=lookup(parent,name,mime)
        if(found!=null){put(key,found.toString());return@synchronized found}
        if(!create)return@synchronized null
        if(known=="CREATING")throw IOException("Previous create uncertain; never recreate automatically")
        put(key,"CREATING")
        val created=DocumentsContract.createDocument(resolver,parent,mime,name)?:throw IOException("Provider denied or uncertain create")
        val uri=DocumentsContract.buildDocumentUriUsingTree(tree,DocumentsContract.getDocumentId(created))
        put(key,uri.toString())
        checked(uri,name,mime)
    }
    fun read(uri:Uri,limit:Int=32*1024*1024):ByteArray{
        val stream=resolver.openInputStream(uri)?:throw IOException("No stream")
        return stream.use{input->val out=java.io.ByteArrayOutputStream();val b=ByteArray(32768);while(true){val n=input.read(b);if(n<0)break;if(out.size()+n>limit)throw IOException("File exceeds supported size");out.write(b,0,n)};out.toByteArray()}
    }
    /** Caller must stage target and last-good bytes durably before invoking. No blind overwrite. */
    fun compareAndWrite(uri:Uri,expectedOld:ByteArray,target:ByteArray)=synchronized(lock){
        val before=read(uri)
        if(before.contentEquals(target))return@synchronized
        if(!before.contentEquals(expectedOld))throw IOException("External change or unresolved write; retained local copy")
        val output=resolver.openOutputStream(uri,"wt")?:throw IOException("No writable stream")
        output.use{it.write(target);it.flush()}
        if(!read(uri).contentEquals(target))throw IOException("Provider readback mismatch; retain local copy")
    }
}
