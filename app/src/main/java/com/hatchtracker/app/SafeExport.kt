package com.hatchtracker.app
import android.content.Context
import android.net.Uri
import java.io.IOException

/** A CreateDocument provider must return a new empty file. Never truncate a pre-existing export. */
internal object SafeExport{
    fun requireEmpty(context:Context,uri:Uri){
        val input=context.contentResolver.openInputStream(uri)?:throw IOException("Cannot inspect export destination")
        check(input.use{it.read()}==-1){"Destination already contains data; choose a new file"}
    }
    fun write(context:Context,uri:Uri,bytes:ByteArray){
        require(bytes.isNotEmpty()&&bytes.size<=64*1024*1024)
        requireEmpty(context,uri)
        (context.contentResolver.openOutputStream(uri,"wt")?:throw IOException("No output stream")).use{it.write(bytes);it.flush()}
        val input=context.contentResolver.openInputStream(uri)?:throw IOException("No readback")
        input.use{
            val buffer=ByteArray(32768);var offset=0
            while(true){
                val n=it.read(buffer)
                if(n<0)break
                if(n>bytes.size-offset)throw IOException("Export size differs")
                for(i in 0 until n)if(buffer[i]!=bytes[offset+i])throw IOException("Export readback differs")
                offset+=n
            }
            check(offset==bytes.size){"Incomplete export"}
        }
    }
}
