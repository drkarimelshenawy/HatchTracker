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
    fun make(w:Workspace,rows:List<Hatch>,from:String,to:String,ar:Boolean,options:ReportOptions=ReportOptions(),context:android.content.Context?=null,analytics:AnalyticsSnapshot?=null):ByteArray {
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
        fun layout(text:String,paint:TextPaint,columnWidth:Int=contentWidth)=StaticLayout.Builder.obtain(text,0,text.length,paint,columnWidth)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL).setTextDirection(if(ar)TextDirectionHeuristics.FIRSTSTRONG_RTL else TextDirectionHeuristics.FIRSTSTRONG_LTR).setIncludePad(true).build()
        fun draw(text:String,paint:TextPaint,at:Int):Int{
            val l=layout(text,paint);val canvas=page!!.canvas;canvas.save();canvas.translate(margin.toFloat(),at.toFloat());l.draw(canvas);canvas.restore();return l.height
        }
        fun finish(){val p=page?:return;draw("HatchTracker  |  "+tr("صفحة","Page")+" "+n,small,height-26);pdf.finishPage(p);page=null}
        fun start(){
            n++;page=pdf.startPage(PdfDocument.PageInfo.Builder(width,height,n).create());y=margin
            if(logo!=null){val ratio=minOf(160f/logo.width,54f/logo.height);val rw=logo.width*ratio;val rh=logo.height*ratio;page!!.canvas.drawBitmap(logo,null,android.graphics.RectF(margin.toFloat(),y.toFloat(),margin+rw,y+rh),Paint(Paint.FILTER_BITMAP_FLAG));y+=rh.toInt()+6}
            y+=draw("HatchTracker — "+tr("تقرير التحصين","Vaccination report"),title,y)+5
            y+=draw(from+"  —  "+to+"  |  "+tr("تاريخ الإنشاء","Generated")+": "+java.time.LocalDate.now(),small,y)+4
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
        // One table per section. Every row is measured before drawing; repeat header on a new page.
        fun table(head:List<String>,widths:List<Int>,rows:List<List<String>>){
            require(widths.sum()==contentWidth&&head.size==widths.size)
            val headPaint=TextPaint(body).apply{color=Color.WHITE;isFakeBoldText=true}
            val fill=Paint()
            fun layouts(values:List<String>,paint:TextPaint)=values.mapIndexed{i,t->layout(t,paint,widths[i]-12)}
            fun drawRow(ls:List<StaticLayout>,h:Int,header:Boolean,even:Boolean){
                val canvas=page!!.canvas
                fill.color=if(header)Color.rgb(16,43,59) else if(even)Color.rgb(240,246,244) else Color.WHITE
                canvas.drawRect(margin.toFloat(),y.toFloat(),(width-margin).toFloat(),(y+h).toFloat(),fill)
                var x=if(ar)width-margin else margin
                ls.forEachIndexed{i,l->
                    if(ar)x-=widths[i]
                    canvas.save();canvas.translate((x+6).toFloat(),(y+5).toFloat());l.draw(canvas);canvas.restore()
                    if(!ar)x+=widths[i]
                }
                y+=h
            }
            val header=layouts(head,headPaint);val hh=(header.maxOfOrNull{it.height}?:0)+10
            if(y+hh+30>height-50){finish();start()}
            drawRow(header,hh,true,false)
            rows.forEachIndexed{index,row->
                val values=row.map{it.chunked(160).ifEmpty{listOf("")}}
                val chunks=values.maxOfOrNull{it.size}?:1
                repeat(chunks){part->
                    val ls=layouts(values.map{it.getOrElse(part){""}},small);val h=(ls.maxOfOrNull{it.height}?:0)+10
                    if(y+h>height-50){finish();start();drawRow(header,hh,true,false)}
                    drawRow(ls,h,false,index%2==0)
                }
            }
            y+=12
        }
        try{
            start()
            val totals=w.summarize(rows)
            line(tr("الملخص","Summary"),title)
            line(tr("الطيور","Birds")+": "+totals.birds+"   |   "+tr("الهاتشات","Hatches")+": "+totals.hatches+"   |   "+tr("العملاء","Customers")+": "+totals.customers+"   |   "+tr("أيام العمل","Working days")+": "+totals.days)
            val names=w.items.associateBy{it.id}
            table(listOf(tr("الصنف","Product"),tr("الاستهلاك","Consumption"),tr("الوحدة","Unit")),listOf(430,190,contentWidth-620),
                w.items.filter{it.kind==CatalogKind.PRODUCT}.map{i->listOf(i.name,(totals.consumption[i.id]?:BigDecimal.ZERO).toPlainString(),i.unit)})
            line(tr("إجماليات العملاء","Customer totals"),title)
            table(listOf(tr("العميل","Customer"),tr("الطيور","Birds"),tr("الهاتشات","Hatches")),listOf(430,190,contentWidth-620),
                rows.groupBy{it.customerId}.map{(id,group)->val t=w.summarize(group);listOf(names[id]?.name?:id,t.birds.toString(),t.hatches.toString())})
            if(rows.any{it.hatchId.isNotBlank()}){
                line(tr("إجماليات الهاتشات","Hatch totals"),title)
                table(listOf(tr("اسم الهاتش","Hatch name"),tr("الطيور","Birds"),tr("العمليات","Operations")),listOf(430,190,contentWidth-620),
                    rows.groupBy{it.hatchId}.map{(id,group)->val t=w.summarize(group);listOf(names[id]?.name?:tr("سجلات قديمة بلا اسم","Legacy unnamed records"),t.birds.toString(),t.hatches.toString())})
            }
            analytics?.let{a->
                line(tr("إحصائيات العمل","Work analytics"),title)
                line(tr("الفترة الحالية: ","Current: ")+a.currentRange)
                line(tr("الفترة السابقة المماثلة: ","Previous equal-length period: ")+a.previousRange)
                if(a.filters.isNotEmpty())a.filters.forEach{(k,v)->line(tr(when(k){"Customer"->"العميل";"Product"->"الصنف";"Method"->"الطريقة";else->"الهاتش"},k)+": "+v,small)}
                val c=a.current;val p=a.previous
                val measures=listOf(Triple(tr("الطيور","Birds"),c.birds,p.birds),Triple(tr("السجلات","Records"),c.records.toLong(),p.records.toLong()),Triple(tr("الهاتشات المختلفة","Distinct named hatches"),c.hatches.toLong(),p.hatches.toLong()),Triple(tr("العملاء","Customers"),c.customers.toLong(),p.customers.toLong()),Triple(tr("أيام العمل","Work days"),c.days.toLong(),p.days.toLong()),Triple(tr("السجلات القديمة بلا اسم","Legacy unnamed records"),c.unnamedRecords.toLong(),p.unnamedRecords.toLong()))
                table(listOf(tr("المؤشر","Metric"),tr("الحالي","Current"),tr("السابق","Previous"),tr("التغير %","Change %")),listOf(280,160,160,contentWidth-600),measures.map{(label,now,prior)->listOf(label,now.toString(),prior.toString(),WorkAnalytics.percent(now,prior)?.toPlainString()?:tr("غير متاح","N/A"))})
                line(tr("آخر ستة أشهر حتى نهاية الفترة","Six-month trend through selected end date"),title)
                table(listOf(tr("من","From"),tr("إلى","To"),tr("الطيور","Birds"),tr("السجلات","Records")),listOf(180,180,210,contentWidth-570),a.months.map{listOf(it.range.from.toString(),it.range.to.toString(),it.birds.toString(),it.records.toString())})
                fun activity(heading:String,rows:List<ActivityStats>){
                    line(heading,title)
                    table(listOf(tr("الاسم","Name"),tr("الطيور","Birds"),tr("السجلات","Records"),tr("أيام العمل","Work days")),listOf(330,160,140,contentWidth-630),rows.map{listOf(it.name.ifBlank{tr("سجلات قديمة بلا اسم","Legacy unnamed records")},it.birds.toString(),it.records.toString(),it.days.toString())})
                }
                activity(tr("نشاط الهاتشات","Hatch activity"),a.hatches)
                activity(tr("نشاط العملاء","Customer activity"),a.customers)
                line(tr("مقارنة استهلاك الأصناف","Product usage comparison"),title)
                table(listOf(tr("الصنف","Product"),tr("الوحدة","Unit"),tr("الحالي","Current"),tr("السابق","Previous")),listOf(310,140,160,contentWidth-610),a.products.map{listOf(it.name,it.unit.ifBlank{tr("غير محددة","Unspecified")},it.current.toPlainString(),it.previous.toPlainString())})
            }
            if(options.detailed){
            line(tr("السجلات","Records"),title)
            table(listOf(tr("التاريخ","Day"),"Hatch",tr("العميل","Customer"),tr("الطيور","Birds"),tr("الطريقة","Method")),listOf(110,160,180,120,contentWidth-570),rows.map{r->listOf(r.day.toString(),w.hatchName(r),names[r.customerId]?.name?:r.customerId,r.birds.toString(),names[r.methodId]?.name?:r.methodId)})
            line(tr("تفاصيل الاستهلاك والمرفقات","Consumption and attachments"),title)
            rows.forEach{r->
                line(r.day.toString()+"  |  "+w.hatchName(r)+" (#"+r.number+")  |  "+(names[r.customerId]?.name?:r.customerId))
                r.consumption.forEach{(id,amount)->line("  "+(names[id]?.name?:id)+": "+amount.toPlainString()+" "+(names[id]?.unit?:""),small)}
                if(options.notes&&r.notes.isNotBlank())line(tr("ملاحظات: ","Notes: ")+r.notes,small)
                if(options.attachmentReferences)w.attachments.filter{it.recordId==r.id}.forEach{line(tr("مرفق: ","Attachment: ")+it.name+(if(options.notes&&it.notes.isNotBlank())" — "+it.notes else ""),small)}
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
