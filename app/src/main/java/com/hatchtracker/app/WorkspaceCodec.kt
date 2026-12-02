package com.hatchtracker.app
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.math.BigDecimal
import java.util.UUID

object WorkspaceCodec {
    fun decode(raw:String):Workspace{
        val root=JSONObject(raw)
        val schema=root.getInt("schema");require(schema in 1..2)
        val items=root.getJSONArray("items")
        val rows=root.getJSONArray("records")
        return Workspace(List(items.length()){i->items.getJSONObject(i).let{
            CatalogItem(it.getString("id"),CatalogKind.valueOf(it.getString("kind")),it.getString("name"),it.getString("unit"),it.getBoolean("archived"),it.optString("phone"),it.optString("address"),it.optString("notes"),it.optBoolean("pinned",false))
        }},List(rows.length()){i->rows.getJSONObject(i).let{r->
            val c=r.getJSONObject("consumption")
            Hatch(r.getString("id"),LocalDate.parse(r.getString("day")),r.getInt("number"),r.getString("customer"),r.getLong("birds"),r.getString("method"),c.keys().asSequence().associateWith{BigDecimal(c.getString(it))},r.getString("notes"),r.optString("hatchId"))
        }},root.optJSONArray("attachments")?.let{a->List(a.length()){i->a.getJSONObject(i).let{
            Attachment(it.getString("id"),it.getString("recordId"),it.getString("name"),it.getString("mime"),it.getLong("size"),it.getString("sha256"),it.getString("relativePath"),it.optString("verifiedTree").ifBlank{null},it.optString("notes"))
        }}}?:emptyList(),root.optJSONObject("profile")?.let{ProfessionalProfile(it.optString("engineer"),it.optString("job"),it.optString("company"),it.optString("phone"),it.optString("email"),it.optString("address"),it.optString("companyLogo"),it.optString("profilePhoto"))}?:ProfessionalProfile(),root.optJSONObject("reportDefaults")?.let{ReportOptions(it.getBoolean("identity"),it.getBoolean("notes"),it.getBoolean("detailed"),it.getBoolean("refs"),it.getBoolean("logo"),it.getBoolean("photos"))})
    }
    fun encode(w:Workspace,portable:Boolean=false):ByteArray{
        val extended=w.items.any{it.kind==CatalogKind.HATCH||it.pinned}||w.records.any{it.hatchId.isNotBlank()}
        val items=JSONArray();w.items.forEach{items.put(JSONObject().put("id",it.id).put("kind",it.kind.name).put("name",it.name).put("unit",it.unit).put("archived",it.archived).put("phone",it.phone).put("address",it.address).put("notes",it.notes).apply{if(it.pinned)put("pinned",true)})}
        val rows=JSONArray();w.records.forEach{r->val c=JSONObject();r.consumption.forEach{(id,n)->c.put(id,n.toPlainString())};rows.put(JSONObject().put("id",r.id).put("day",r.day.toString()).put("number",r.number).put("customer",r.customerId).put("birds",r.birds).put("method",r.methodId).put("consumption",c).put("notes",r.notes).apply{if(r.hatchId.isNotEmpty())put("hatchId",r.hatchId)})}
        val attachments=JSONArray();w.attachments.forEach{a->attachments.put(JSONObject().put("id",a.id).put("recordId",a.recordId).put("name",a.name).put("mime",a.mime).put("size",a.size).put("sha256",a.sha256).put("relativePath",a.relativePath).put("verifiedTree",if(portable)"" else a.verifiedTree.orEmpty()).apply{if(a.notes.isNotEmpty())put("notes",a.notes)})}
        val p=w.profile
        val profile=JSONObject().put("engineer",p.engineer).put("job",p.job).put("company",p.company).put("phone",p.phone).put("email",p.email).put("address",p.address)
        if(p.companyLogo.isNotBlank())profile.put("companyLogo",p.companyLogo)
        if(p.profilePhoto.isNotBlank())profile.put("profilePhoto",p.profilePhoto)
        val obj=JSONObject().put("schema",if(extended)2 else 1).put("items",items).put("records",rows).put("attachments",attachments).put("profile",profile)
        w.reportDefaults?.let{o->obj.put("reportDefaults",JSONObject().put("identity",o.identity).put("notes",o.notes).put("detailed",o.detailed).put("refs",o.attachmentReferences).put("logo",o.companyLogo).put("photos",o.photos))}
        return obj.toString().toByteArray(Charsets.UTF_8)
    }
    fun validate(w:Workspace,portable:Boolean=true):Workspace{
        require(w.profile.media().all{it.matches(Regex("[0-9a-f]{64}"))})
        require(w.items.map{it.id}.toSet().size==w.items.size)
        require(w.items.all{it.id.isNotBlank()&&it.name.isNotBlank()})
        require(w.items.groupBy{it.kind}.values.all{g->g.map{it.name.trim().lowercase(java.util.Locale.ROOT)}.toSet().size==g.size})
        val byId=w.items.associateBy{it.id}
        require(Workspace.originalProducts.indices.all{byId["product-"+(it+1)]?.kind==CatalogKind.PRODUCT})
        require(w.records.map{it.id}.toSet().size==w.records.size)
        require(w.records.map{it.day to it.number}.toSet().size==w.records.size)
        w.records.forEach{r->
            require(r.id.isNotBlank()&&r.number>0&&r.birds>0)
            require(r.hatchId.isEmpty()||byId[r.hatchId]?.kind==CatalogKind.HATCH)
            require(byId[r.customerId]?.kind==CatalogKind.CUSTOMER&&byId[r.methodId]?.kind==CatalogKind.METHOD)
            require(r.consumption.all{(id,n)->byId[id]?.kind==CatalogKind.PRODUCT&&n.signum()>=0&&n.precision()<=15&&n.scale() in -9..9})
        }
        val ids=w.records.map{it.id}.toSet()
        require(w.attachments.map{it.id}.toSet().size==w.attachments.size)
        require(w.attachments.map{it.relativePath}.toSet().size==w.attachments.size)
        w.attachments.forEach{a->
            require(UUID.fromString(a.id).toString()==a.id&&a.recordId in ids&&a.notes.length<=4000)
            require(a.sha256.matches(Regex("[0-9a-f]{64}"))&&a.size in 1L..(32L*1024*1024))
            require(a.mime.startsWith("image/")||a.mime=="application/pdf")
            val path=a.relativePath.split("/")
            require(path.size==6&&path.first()=="Attachments"&&path.last().startsWith(a.id+".")&&path.all{it.isNotBlank()&&it!="."&&it!=".."})
        }
        return if(portable)w.copy(attachments=w.attachments.map{it.copy(verifiedTree=null)}) else w
    }
}
