package com.hatchtracker.app
import android.content.Context
import android.content.Intent
import android.content.ClipData
import androidx.core.content.FileProvider
import java.io.File
import java.util.UUID
object ReportShare {
    fun stage(context:Context,name:String,bytes:ByteArray):File {
        require(name.matches(Regex("[A-Za-z0-9._-]{1,120}"))&&bytes.isNotEmpty()&&bytes.size<=64*1024*1024)
        val root=File(context.cacheDir,"reports")
        check(root.isDirectory||root.mkdirs())
        val dir=File(root,UUID.randomUUID().toString());check(dir.mkdir())
        val f=File(dir,name)
        try{f.outputStream().use{it.write(bytes);it.fd.sync()};check(f.readBytes().contentEquals(bytes));return f}
        catch(e:Exception){dir.deleteRecursively();throw e}
    }
    fun share(context:Context,file:File,mime:String){
        val uri=FileProvider.getUriForFile(context,context.packageName+".files",file)
        val send=Intent(Intent.ACTION_SEND).setType(mime).putExtra(Intent.EXTRA_STREAM,uri)
            .apply{clipData=ClipData.newRawUri(file.name,uri);addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)}
        context.startActivity(Intent.createChooser(send,null))
    }
}
