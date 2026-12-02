package com.hatchtracker.app
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.ByteArrayOutputStream
object ReportMedia{
    fun logo(context:Context,w:Workspace,options:ReportOptions):ByteArray?{
        if(options.companyLogo&&w.profile.companyLogo.isNotBlank())return ProfileMedia(context).bytes(w.profile.companyLogo)
        val id=context.resources.getIdentifier("hatch_logo_light","drawable",context.packageName)
        if(id==0)return null
        val bmp=BitmapFactory.decodeResource(context.resources,id)?:return null
        return try{val out=ByteArrayOutputStream();check(bmp.compress(Bitmap.CompressFormat.PNG,100,out));out.toByteArray()}finally{bmp.recycle()}
    }
    fun photo(context:Context,a:Attachment):Bitmap{
        val file=AttachmentStore(context).verified(a)
        val bounds=BitmapFactory.Options().apply{inJustDecodeBounds=true}
        BitmapFactory.decodeFile(file.absolutePath,bounds)
        require(bounds.outWidth>0&&bounds.outHeight>0){"Invalid attachment image"}
        var sample=1;while(maxOf(bounds.outWidth,bounds.outHeight)/sample>1200)sample*=2
        return BitmapFactory.decodeFile(file.absolutePath,BitmapFactory.Options().apply{inSampleSize=sample})?:error("Cannot decode image")
    }
}
