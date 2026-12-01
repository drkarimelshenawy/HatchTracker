package com.hatchtracker.app
import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextDirectionHeuristics
import java.io.ByteArrayOutputStream
import java.math.BigDecimal

/** A4 landscape, actual text PDF, page headers and repeated report context. */
object PdfReport {
    fun make(w:Workspace,rows:List<Hatch>,from:String,to:String,ar:Boolean,options:ReportOptions=ReportOptions(),context:android.content.Context?=null):ByteArray {
        fun tr(a:String,b:String)=if(ar)a else b
        val pdf=PdfDocument()
        val logoBytes=context?.let{ReportMedia.logo(it,w,options)}
        val logo=logoBytes?.let{android.graphics.BitmapFactory.decodeByteArray(it,0,it.size)}
        val width=842;val height=595;val margin=36;val contentWidth=width-margin*2
        var n=0
        var page:PdfDocument.Page?=null
        var y=0
        val title=TextPaint(Paint.ANTI_ALIAS_FLAG).apply{color=Color.rgb(16,43,59);textSize=21f;isFakeBoldText=true}
        val body=TextPaint(Paint.ANTI_ALIAS_FLAG).apply{color=Color.rgb(24,34,44);textSize=12f}
        val small=TextPaint(Paint.ANTI_ALIAS_FLAG).apply{color=Color.rgb(60,70,80);textSize=10f}
        fun layout(text:String,paint:TextPaint)=StaticLayout.Builder.obtain(text,0,text.length,paint,contentWidth)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL).setTextDirection(if(ar)TextDirectionHeuristics.FIRSTSTRONG_RTL else TextDirectionHeuristics.FIRSTSTRONG_LTR).setIncludePad(true).build()
        fun draw(text:String,paint:TextPaint,at:Int):Int{
            val l=layout(text,paint);val canvas=page!!.canvas;canvas.save();canvas.translate(margin.toFloat(),at.toFloat());l.draw(canvas);canvas.restore();return l.height
        }
        fun finish(){val p=page?:return;draw("HatchTracker  |  "+tr("صفحة","Page")+" "+n,small,height-26);pdf.finishPage(p);page=null}
        fun start(){
            n++;page=pdf.startPage(PdfDocument.PageInfo.Builder(width,height,n).create());y=margin
            if(logo!=null){val ratio=minOf(160f/logo.width,54f/logo.height);val rw=logo.width*ratio;val rh=logo.height*ratio;page!!.canvas.drawBitmap(logo,null,android.graphics.RectF(margin.toFloat(),y.toFloat(),margin+rw,y+rh),Paint(Paint.FILTER_BITMAP_FLAG));y+=rh.toInt()+6}
            y+=draw("HatchTracker — "+tr("تقرير التحصين","Vaccination report"),title,y)+5
            y+=draw(from+"  —  "+to,small,y)+4
            val identity=listOf(w.profile.company,w.profile.engineer,w.profile.job).filter{it.isNotBlank()}.joinToString(" | ").take(220)
            if(options.identity&&identity.isNotBlank())y+=draw(identity,small,y)+6
            val line=Paint().apply{color=Color.rgb(16,150,113);strokeWidth=2f};page!!.canvas.drawLine(margin.toFloat(),y.toFloat(),(width-margin).toFloat(),y.toFloat(),line);y+=12
        }
        fun line(value:String,paint:TextPaint=body){
            // Bound each piece to fit a page; avoid clipping long notes.
            value.chunked(500).ifEmpty{listOf("")}.forEach{part->
                val l=layout(part,paint)
                if(y+l.height>height-50){finish();start()}
                y+=draw(part,paint,y)+5
            }
        }
        try{
            start()
            val totals=w.summarize(rows)
            line(tr("الملخص","Summary"),title)
            line(tr("الطيور","Birds")+": "+totals.birds+"   |   "+tr("الهاتشات","Hatches")+": "+totals.hatches+"   |   "+tr("العملاء","Customers")+": "+totals.customers+"   |   "+tr("أيام العمل","Working days")+": "+totals.days)
            val names=w.items.associateBy{it.id}
            w.items.filter{it.kind==CatalogKind.PRODUCT}.forEach{i->line(i.name+": "+(totals.consumption[i.id]?:BigDecimal.ZERO).toPlainString()+" "+i.unit)}
            line(tr("إجماليات العملاء","Customer totals"),title)
            rows.groupBy{it.customerId}.forEach{(id,group)->val t=w.summarize(group);line((names[id]?.name?:id)+"  |  "+tr("الطيور","Birds")+": "+t.birds+"  |  "+tr("الهاتشات","Hatches")+": "+t.hatches)}
            if(options.detailed){
            line(tr("السجلات","Records"),title)
            rows.forEach{r->
                line(r.day.toString()+"  |  Hatch "+r.number+"  |  "+(names[r.customerId]?.name?:r.customerId)+"  |  "+r.birds+"  |  "+(names[r.methodId]?.name?:r.methodId))
                r.consumption.forEach{(id,amount)->line("  "+(names[id]?.name?:id)+": "+amount.toPlainString()+" "+(names[id]?.unit?:""),small)}
                if(options.notes&&r.notes.isNotBlank())line(tr("ملاحظات: ","Notes: ")+r.notes,small)
                if(options.attachmentReferences)w.attachments.filter{it.recordId==r.id}.forEach{line(tr("مرفق: ","Attachment: ")+it.name,small)}
                if(options.photos&&context!=null)w.attachments.filter{it.recordId==r.id&&it.mime.startsWith("image/")}.forEach{a->
                    val bmp=ReportMedia.photo(context,a)
                    try{
                        val scale=minOf(contentWidth.toFloat()/bmp.width,190f/bmp.height)
                        val dw=bmp.width*scale;val dh=bmp.height*scale
                        if(y+dh+30>height-50){finish();start()}
                        line(a.name,small)
                        if(y+dh>height-50){finish();start()}
                        page!!.canvas.drawBitmap(bmp,null,android.graphics.RectF(margin.toFloat(),y.toFloat(),margin+dw,y+dh),Paint(Paint.FILTER_BITMAP_FLAG))
                        y+=dh.toInt()+8
                    }finally{bmp.recycle()}
                }
            }
            }
            finish()
            return ByteArrayOutputStream().use{pdf.writeTo(it);it.toByteArray()}
        }finally{if(page!=null)finish();pdf.close();logo?.recycle()}
    }
}
