package com.hatchtracker.app

import java.io.ByteArrayOutputStream
import java.math.BigDecimal
import java.util.zip.ZipOutputStream
import java.util.zip.ZipEntry

/** Minimal real OOXML, adapted from the supplied TestWorkbook ZIP/XML writer.
 * Text is inline-string (never executable formula). No external dependencies. */
object Workbook {
    private const val NS="http://schemas.openxmlformats.org/spreadsheetml/2006/main"
    private const val R="http://schemas.openxmlformats.org/officeDocument/2006/relationships"
    private const val PKG="http://schemas.openxmlformats.org/package/2006/relationships"
    private data class Sheet(val name:String,val rows:List<List<Any?>>,val totalColumns:Set<Int> = emptySet(),val hidden:Boolean=false)
    private fun esc(s:String)=buildString{
        s.codePoints().forEach{c->if(c==9||c==10||c==13||c in 32..55295||c in 57344..65533||c in 65536..1114111){
            when(c){38->append("&amp;");60->append("&lt;");62->append("&gt;");34->append("&quot;");else->appendCodePoint(c)}
        }}
    }
    private fun col(n:Int):String {var i=n+1;var s="";while(i>0){i--;s=('A'+i%26)+s;i/=26};return s}
    private fun cell(ref:String,v:Any?,style:Int=0):String=when(v){
        null->""
        is BigDecimal->"<c r=\"$ref\" s=\"$style\"><v>${v.toPlainString()}</v></c>"
        is Int,is Long->"<c r=\"$ref\" s=\"$style\"><v>$v</v></c>"
        else->"<c r=\"$ref\" s=\"$style\" t=\"inlineStr\"><is><t xml:space=\"preserve\">${esc(v.toString())}</t></is></c>"
    }
    private fun sheet(s:Sheet,report:Boolean=false):String{
        val width=s.rows.maxOfOrNull{it.size}?:1
        require(width<=16384 && s.rows.size<1048576)
        val body=s.rows.mapIndexed{i,row->val n=i+1;"<row r=\"$n\">"+row.mapIndexed{j,v->cell(col(j)+n,v,if(i==0)1 else if(report&&i%2==0)2 else if(report)3 else 0)}.joinToString("")+"</row>"}.joinToString("")
        val total=if(s.totalColumns.isNotEmpty()&&s.rows.size>1){val n=s.rows.size+1
            "<row r=\"$n\">"+cell("A"+n,"TOTAL",1)+s.totalColumns.sorted().joinToString(""){j->
                val c=col(j)
                val cached=s.rows.drop(1).fold(BigDecimal.ZERO){sum,row->
                    val value=when(val v=row.getOrNull(j)){
                        is BigDecimal->v
                        is Int->BigDecimal.valueOf(v.toLong())
                        is Long->BigDecimal.valueOf(v)
                        else->BigDecimal.ZERO
                    }
                    sum.add(value)
                }
                "<c r=\"$c$n\" s=\"1\"><f>SUM($c"+"2:$c"+s.rows.size+")</f><v>"+cached.toPlainString()+"</v></c>"
            }+"</row>"
        }else ""
        return "<worksheet xmlns=\"$NS\"><sheetViews><sheetView workbookViewId=\"0\"><pane ySplit=\"1\" topLeftCell=\"A2\" activePane=\"bottomLeft\" state=\"frozen\"/></sheetView></sheetViews><cols><col min=\"1\" max=\"$width\" width=\"23\" customWidth=\"1\"/></cols><sheetData>$body$total</sheetData><autoFilter ref=\"A1:${col(width-1)}${s.rows.size.coerceAtLeast(1)}\"/><pageMargins left=\"0.3\" right=\"0.3\" top=\"0.5\" bottom=\"0.5\" header=\"0.2\" footer=\"0.2\"/><pageSetup paperSize=\"9\" orientation=\"landscape\"/></worksheet>"
    }
    fun make(w:Workspace,rows:List<Hatch> = w.records,report:Boolean=false,options:ReportOptions=ReportOptions(),period:String="",logo:ByteArray?=null,analytics:AnalyticsSnapshot?=null):ByteArray{
        val products=w.items.filter{it.kind==CatalogKind.PRODUCT}
        val productIds=Workspace.originalProducts.indices.map{"product-"+(it+1)}
        val ordered=productIds.map{id->products.first{it.id==id}}+products.filter{it.id !in productIds}
        val names=w.items.associate{it.id to it.name}
        val extended=w.items.any{it.kind==CatalogKind.HATCH||it.pinned}||w.records.any{it.hatchId.isNotBlank()}
        val headers=listOf("Day","Hatch","Customer Name","Flock Size","Method")+ordered.map{it.name}+listOf("Notes","Record ID","Customer ID","Method ID")+(if(extended)listOf("Hatch Name","Hatch ID") else emptyList())
        val records=listOf(headers)+rows.sortedWith(compareBy<Hatch>{it.day}.thenBy{it.number}).map{r->
            listOf(r.day.toString(),r.number,names[r.customerId],r.birds,names[r.methodId])+ordered.map{r.consumption[it.id]?:BigDecimal.ZERO}+listOf(r.notes,r.id,r.customerId,r.methodId)+(if(extended)listOf(w.hatchName(r),r.hatchId) else emptyList())}
        fun catalogue(kind:CatalogKind)=listOf((listOf("ID","Name","Unit","Archived","Phone","Address","Notes")+(if(extended)listOf("Pinned") else emptyList())))+w.items.filter{it.kind==kind}.map{listOf(it.id,it.name,it.unit,it.archived.toString(),it.phone,it.address,it.notes)+(if(extended)listOf(it.pinned.toString()) else emptyList())}
        val totals=w.summarize(rows)
        val reportProducts=CustomerFeedback.reportProducts(ordered,rows)
        val reportUnits=reportProducts.map{CustomerFeedback.unit(it)}.distinct()
        fun totalLabel(unit:String)="Total quantity ("+unit.ifBlank{"unit unspecified"}+")"
        val summary=listOf(listOf("Metric","Value","Unit"),listOf("Birds",totals.birds,"birds"),listOf("Hatches",totals.hatches,""),listOf("Customers",totals.customers,""),listOf("Work days",totals.days,""))+
            (if(report)reportProducts else ordered).map{listOf(it.name,totals.consumption[it.id]?:BigDecimal.ZERO,it.unit)}+
            (if(report){
                val usage=CustomerFeedback.totals(reportProducts,totals.consumption)
                reportUnits.map{unit->listOf(totalLabel(unit),usage[unit]?:BigDecimal.ZERO,unit)}+
                    rows.groupBy{r->CustomerFeedback.reportMethod(names[r.methodId].orEmpty()).ifBlank{"Unknown legacy method"}}.map{(method,group)->
                        listOf("Flock size — "+method,w.summarize(group).birds,"birds")
                    }
            }else emptyList())
        val attachmentNotes=w.attachments.any{it.notes.isNotEmpty()}
        val sheets=if(report){
            val reportHeaders=listOf("Day",if(extended)"Hatch Name" else "Hatch","Customer Name","Flock Size","Injection type")+
                reportProducts.map{it.name}+reportUnits.map{totalLabel(it)}+
                (if(options.notes)listOf("Notes") else emptyList())+(if(extended)listOf("Operation No.") else emptyList())
            val reportRecords=listOf(reportHeaders)+rows.sortedWith(compareBy<Hatch>{it.day}.thenBy{it.number}).map{r->
                val usage=CustomerFeedback.totals(reportProducts,r.consumption)
                listOf(r.day.toString(),if(extended)w.hatchName(r) else r.number,names[r.customerId],r.birds,CustomerFeedback.reportMethod(names[r.methodId].orEmpty()))+
                    reportProducts.map{r.consumption[it.id]?:BigDecimal.ZERO}+reportUnits.map{usage[it]?:BigDecimal.ZERO}+
                    (if(options.notes)listOf(r.notes) else emptyList())+(if(extended)listOf(r.number) else emptyList())
            }
            val customerSummary=listOf(listOf("Customer","Birds","Hatches","Work days"))+rows.groupBy{it.customerId}.map{(id,group)->val t=w.summarize(group);listOf(names[id],t.birds,t.hatches,t.days)}
            val cover=listOf(listOf("HatchTracker — Vaccination report","Value"),listOf("Period",period),listOf("Generated",java.time.LocalDate.now().toString()))+
                (if(options.identity)listOf(listOf("Company",w.profile.company),listOf("Engineer",w.profile.engineer),listOf("Job",w.profile.job)) else emptyList())
            val refs=listOf(listOf("Record ID","Day","Hatch","Attachment","Relative Path")+(if(options.notes)listOf("Notes") else emptyList())+(if(extended)listOf("Hatch Name") else emptyList()))+w.attachments.filter{a->rows.any{it.id==a.recordId}}.map{a->val r=rows.first{it.id==a.recordId};listOf(a.recordId,r.day.toString(),r.number,a.name,a.relativePath)+(if(options.notes)listOf(a.notes) else emptyList())+(if(extended)listOf(w.hatchName(r)) else emptyList())}
            listOf(Sheet("Report",cover),Sheet("Summary",summary),Sheet("Customer totals",customerSummary))+(if(extended)listOf(Sheet("Hatch totals",listOf(listOf("Hatch Name","Birds","Operations","Work days"))+rows.groupBy{it.hatchId}.map{(id,group)->val t=w.summarize(group);listOf(names[id]?:"Legacy (unnamed)",t.birds,t.hatches,t.days)})) else emptyList())+
                (if(options.detailed)listOf(Sheet("Records",reportRecords,(listOf(3)+(5 until 5+reportProducts.size+reportUnits.size)).toSet())) else emptyList())+
                (if(options.attachmentReferences)listOf(Sheet("Attachments",refs)) else emptyList())+
                (analytics?.let{a->
                    val c=a.current;val p=a.previous
                    val measures=listOf(Triple("Birds",c.birds,p.birds),Triple("Records",c.records.toLong(),p.records.toLong()),Triple("Distinct named hatches",c.hatches.toLong(),p.hatches.toLong()),Triple("Customers",c.customers.toLong(),p.customers.toLong()),Triple("Work days",c.days.toLong(),p.days.toLong()),Triple("Legacy unnamed records",c.unnamedRecords.toLong(),p.unnamedRecords.toLong()))
                    val comparison=listOf(listOf("Metric","Current","Previous","Change (%)"),listOf("Period",a.currentRange.toString(),a.previousRange.toString(),"Equal number of days"))+measures.map{(label,now,prior)->listOf(label,now,prior,WorkAnalytics.percent(now,prior)?:"N/A")}
                    val filters=listOf(listOf("Filter","Value"))+(if(a.filters.isEmpty())listOf(listOf("All","All records")) else a.filters.map{listOf(it.first,it.second)})
                    fun activity(title:String,items:List<ActivityStats>)=Sheet(title,listOf(listOf("Name","Birds","Records","Work days"))+items.map{listOf(it.name.ifBlank{"Legacy unnamed records"},it.birds,it.records,it.days)})
                    listOf(Sheet("Period comparison",comparison),Sheet("Analytics filters",filters),Sheet("Six-month trend",listOf(listOf("From","To","Birds","Records","Work days"))+a.months.map{listOf(it.range.from.toString(),it.range.to.toString(),it.birds,it.records,it.days)}),activity("Hatch activity",a.hatches),activity("Customer activity",a.customers),Sheet("Usage comparison",listOf(listOf("Product","Unit","Current","Previous"))+a.products.map{listOf(it.name,it.unit,it.current,it.previous)}))
                }?:emptyList())
        }
        else listOf(Sheet("Records",records),Sheet("Customers",catalogue(CatalogKind.CUSTOMER)),Sheet("Products",catalogue(CatalogKind.PRODUCT)),Sheet("Methods",catalogue(CatalogKind.METHOD)),Sheet("Profile",listOf(listOf("Key","Value"),listOf("Engineer",w.profile.engineer),listOf("Job",w.profile.job),listOf("Company",w.profile.company),listOf("Phone",w.profile.phone),listOf("Email",w.profile.email),listOf("Address",w.profile.address))),Sheet("Settings",listOf(listOf("Key","Value"),listOf("Schema",if(extended)2 else 1))+(w.reportDefaults?.let{o->listOf(listOf("Report identity",o.identity.toString()),listOf("Report notes",o.notes.toString()),listOf("Report detailed",o.detailed.toString()),listOf("Report attachment references",o.attachmentReferences.toString()),listOf("Report company logo",o.companyLogo.toString()),listOf("Report photos",o.photos.toString()))}?:emptyList())),Sheet("Attachments",listOf(listOf("Attachment ID","Record ID","Relative Path","MIME","SHA256","Size","Name")+(if(attachmentNotes)listOf("Notes") else emptyList()))+w.attachments.filter{a->w.records.any{it.id==a.recordId}}.map{a->listOf(a.id,a.recordId,a.relativePath,a.mime,a.sha256,a.size,a.name)+(if(attachmentNotes)listOf(a.notes) else emptyList())}),Sheet("Summary",summary),Sheet("_Recovery",listOf(listOf("HatchTracker portable recovery v1"))+java.util.Base64.getEncoder().encodeToString(WorkspaceCodec.encode(w,true)).chunked(24000).map{listOf(it)},hidden=true))+(if(extended)listOf(Sheet("Hatches",catalogue(CatalogKind.HATCH))) else emptyList())
        val reportLogo=logo?.takeIf{report}?.also{require(it.size in 24..(8*1024*1024)&&it.copyOfRange(0,8).contentEquals(byteArrayOf(-119,80,78,71,13,10,26,10)))}
        val out=ByteArrayOutputStream()
        ZipOutputStream(out).use{z->
            fun add(path:String,xml:String){val e=ZipEntry(path);e.time=946684800000L;z.putNextEntry(e);z.write(("<?xml version=\"1.0\" encoding=\"UTF-8\"?>"+xml).toByteArray(Charsets.UTF_8));z.closeEntry()}
            val parts=sheets.indices.joinToString(""){i->"<Override PartName=\"/xl/worksheets/sheet${i+1}.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml\"/>"}
            add("[Content_Types].xml","<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\"><Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/><Default Extension=\"xml\" ContentType=\"application/xml\"/><Override PartName=\"/xl/workbook.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml\"/><Override PartName=\"/xl/styles.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml\"/>$parts${if(reportLogo!=null) "<Default Extension=\"png\" ContentType=\"image/png\"/><Override PartName=\"/xl/drawings/drawing1.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.drawing+xml\"/>" else ""}</Types>")
            add("_rels/.rels","<Relationships xmlns=\"$PKG\"><Relationship Id=\"rId1\" Type=\"$R/officeDocument\" Target=\"xl/workbook.xml\"/></Relationships>")
            val namesXml=sheets.mapIndexed{i,s->"<sheet name=\"${s.name}\" sheetId=\"${i+1}\" r:id=\"rId${i+1}\"${if(s.hidden) " state=\"hidden\"" else ""}/>"}.joinToString("")
            add("xl/workbook.xml","<workbook xmlns=\"$NS\" xmlns:r=\"$R\"><sheets>$namesXml</sheets><calcPr fullCalcOnLoad=\"1\"/></workbook>")
            val rels=sheets.indices.joinToString(""){i->"<Relationship Id=\"rId${i+1}\" Type=\"$R/worksheet\" Target=\"worksheets/sheet${i+1}.xml\"/>"}
            add("xl/_rels/workbook.xml.rels","<Relationships xmlns=\"$PKG\">$rels<Relationship Id=\"rId${sheets.size+1}\" Type=\"$R/styles\" Target=\"styles.xml\"/></Relationships>")
            val styleXml="<styleSheet xmlns=\"$NS\"><fonts count=\"2\"><font><sz val=\"11\"/><name val=\"Calibri\"/></font><font><b/><color rgb=\"FFFFFFFF\"/><sz val=\"11\"/><name val=\"Calibri\"/></font></fonts><fills count=\"3\"><fill><patternFill patternType=\"none\"/></fill><fill><patternFill patternType=\"gray125\"/></fill><fill><patternFill patternType=\"solid\"><fgColor rgb=\"FF102B3B\"/><bgColor indexed=\"64\"/></patternFill></fill></fills><borders count=\"1\"><border><left/><right/><top/><bottom/><diagonal/></border></borders><cellStyleXfs count=\"1\"><xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\"/></cellStyleXfs><cellXfs count=\"2\"><xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\" xfId=\"0\"/><xf numFmtId=\"0\" fontId=\"1\" fillId=\"2\" borderId=\"0\" xfId=\"0\" applyFont=\"1\" applyFill=\"1\" applyAlignment=\"1\"><alignment wrapText=\"1\"/></xf></cellXfs><cellStyles count=\"1\"><cellStyle name=\"Normal\" xfId=\"0\" builtinId=\"0\"/></cellStyles></styleSheet>"
            val reportStyle=if(report)styleXml.replace("<fills count=\"3\">","<fills count=\"4\">").replace("</fills>","<fill><patternFill patternType=\"solid\"><fgColor rgb=\"FFF0F6F4\"/><bgColor indexed=\"64\"/></patternFill></fill></fills>").replace("<cellXfs count=\"2\">","<cellXfs count=\"4\">").replace("</cellXfs>","<xf numFmtId=\"0\" fontId=\"0\" fillId=\"3\" borderId=\"0\" xfId=\"0\" applyFill=\"1\" applyAlignment=\"1\"><alignment wrapText=\"1\" vertical=\"top\"/></xf><xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\" xfId=\"0\" applyAlignment=\"1\"><alignment wrapText=\"1\" vertical=\"top\"/></xf></cellXfs>") else styleXml
            add("xl/styles.xml",reportStyle)
            sheets.forEachIndexed{i,s->
                val xml=sheet(s,report)
                add("xl/worksheets/sheet${i+1}.xml",if(i==0&&reportLogo!=null)xml.replace("</worksheet>","<drawing xmlns:r=\"$R\" r:id=\"rId1\"/></worksheet>") else xml)
            }
            if(reportLogo!=null){
                val header=java.nio.ByteBuffer.wrap(reportLogo)
                val width=header.getInt(16);val height=header.getInt(20)
                require(width in 1..10000&&height in 1..10000)
                val scale=minOf(260.0/width,130.0/height)
                val cx=(width*scale*9525).toLong();val cy=(height*scale*9525).toLong()
                val xdr="http://schemas.openxmlformats.org/drawingml/2006/spreadsheetDrawing"
                val a="http://schemas.openxmlformats.org/drawingml/2006/main"
                add("xl/worksheets/_rels/sheet1.xml.rels","<Relationships xmlns=\"$PKG\"><Relationship Id=\"rId1\" Type=\"$R/drawing\" Target=\"../drawings/drawing1.xml\"/></Relationships>")
                add("xl/drawings/_rels/drawing1.xml.rels","<Relationships xmlns=\"$PKG\"><Relationship Id=\"rId1\" Type=\"$R/image\" Target=\"../media/logo.png\"/></Relationships>")
                add("xl/drawings/drawing1.xml","<xdr:wsDr xmlns:xdr=\"$xdr\" xmlns:a=\"$a\" xmlns:r=\"$R\"><xdr:oneCellAnchor><xdr:from><xdr:col>3</xdr:col><xdr:colOff>0</xdr:colOff><xdr:row>0</xdr:row><xdr:rowOff>0</xdr:rowOff></xdr:from><xdr:ext cx=\"$cx\" cy=\"$cy\"/><xdr:pic><xdr:nvPicPr><xdr:cNvPr id=\"1\" name=\"Report logo\"/><xdr:cNvPicPr/></xdr:nvPicPr><xdr:blipFill><a:blip r:embed=\"rId1\"/><a:stretch><a:fillRect/></a:stretch></xdr:blipFill><xdr:spPr><a:xfrm><a:off x=\"0\" y=\"0\"/><a:ext cx=\"$cx\" cy=\"$cy\"/></a:xfrm><a:prstGeom prst=\"rect\"><a:avLst/></a:prstGeom></xdr:spPr></xdr:pic><xdr:clientData/></xdr:oneCellAnchor></xdr:wsDr>")
                val e=ZipEntry("xl/media/logo.png");e.time=946684800000L;z.putNextEntry(e);z.write(reportLogo);z.closeEntry()
            }
        }
        return out.toByteArray()
    }
}
