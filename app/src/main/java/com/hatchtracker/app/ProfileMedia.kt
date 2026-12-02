package com.hatchtracker.app
import android.content.Context
import android.net.Uri
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.provider.DocumentsContract.Document
import android.util.AtomicFile
import java.io.File
import java.io.ByteArrayOutputStream
import java.io.IOException

/** Content-addressed PNG images, independent of the workbook. Never store Android URI in portable profile. */
class ProfileMedia(private val context:Context){
    companion object{const val LIMIT=4*1024*1024;private val lock=Any()}
    private val root=File(context.filesDir,"profile-media").apply{check(isDirectory||mkdirs())}
    fun file(id:String):File{require(id.matches(Regex("[0-9a-f]{64}")));return File(root,id+".png")}
    fun bytes(id:String):ByteArray{val f=file(id);require(f.isFile&&f.length() in 1L..LIMIT.toLong()){"Profile image unavailable"};return f.readBytes().also{check(SafJournal.sha(it)==id){"Profile image integrity failed"}}}
    fun put(id:String,data:ByteArray)=synchronized(lock){
        require(data.size in 1..LIMIT&&SafJournal.sha(data)==id)
        val f=file(id);if(f.exists()){bytes(id);return@synchronized}
        val options=BitmapFactory.Options().apply{inJustDecodeBounds=true}
        BitmapFactory.decodeByteArray(data,0,data.size,options)
        require(options.outMimeType=="image/png"&&options.outWidth in 1..1024&&options.outHeight in 1..1024){"Invalid profile image"}
        val atomic=AtomicFile(f);val out=atomic.startWrite()
        try{out.write(data);atomic.finishWrite(out)}catch(e:Exception){atomic.failWrite(out);throw e}
    }
    fun stage(uri:Uri):String{
        val resolver=context.contentResolver
        val opts=BitmapFactory.Options().apply{inJustDecodeBounds=true}
        (resolver.openInputStream(uri)?:throw IOException("Image unavailable")).use{BitmapFactory.decodeStream(it,null,opts)}
        require(opts.outWidth in 1..50000&&opts.outHeight in 1..50000){"Invalid image"}
        var sample=1;while(maxOf(opts.outWidth,opts.outHeight)/sample>1024)sample*=2
        val bmp=(resolver.openInputStream(uri)?:throw IOException("Image unavailable")).use{BitmapFactory.decodeStream(it,null,BitmapFactory.Options().apply{inSampleSize=sample})}?:throw IOException("Invalid image")
        try{
            val out=ByteArrayOutputStream();check(bmp.compress(Bitmap.CompressFormat.PNG,100,out))
            val data=out.toByteArray();require(data.size<=LIMIT){"Profile image too large"}
            val id=SafJournal.sha(data);put(id,data);return id
        }finally{bmp.recycle()}
    }
    fun sync(id:String,tree:Uri)=synchronized(lock){
        val j=SafJournal(context,tree);val hasLocal=file(id).exists()
        val folder=j.child(j.root(),"ProfileMedia",Document.MIME_TYPE_DIR,hasLocal)?:throw IOException("Profile folder unavailable")
        val uri=j.child(folder,id+".png","image/png",hasLocal)?:throw IOException("Profile image unavailable")
        val remote=j.read(uri,LIMIT)
        if(!hasLocal){put(id,remote);return@synchronized}
        val local=bytes(id)
        if(!remote.contentEquals(local)){check(remote.isEmpty()){"Profile image differs; local retained"};j.compareAndWrite(uri,remote,local)}
    }
}
