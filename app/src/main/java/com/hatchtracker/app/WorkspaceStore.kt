package com.hatchtracker.app
import android.content.Context
import android.util.AtomicFile
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileNotFoundException
import java.time.LocalDate
import java.math.BigDecimal

/** Local durable working snapshot; provider sync must not mutate this on failure. */
class WorkspaceStore(context:Context){
    private val file=AtomicFile(File(context.filesDir,"workspace-v1.json"))
    private val legacy=LocalStore(context)
    companion object { private val lock=Any() }
    fun read():Workspace=synchronized(lock){
        val raw=try{file.openRead().bufferedReader().use{it.readText()}}catch(e:FileNotFoundException){
            if(file.baseFile.exists())throw e
            // Preserve the name-only directory data from the first QA build.
            val seed=Workspace.seeded()
            val previous=DirectoryKind.entries.flatMap{kind->legacy.entries(kind).map{entry->
                CatalogItem(entry.id,if(kind==DirectoryKind.CLIENTS)CatalogKind.CUSTOMER else CatalogKind.PRODUCT,entry.name)
            }}
            var result=seed
            previous.forEach{if(result.items.none{x->x.kind==it.kind && x.name.equals(it.name,true)})result=result.save(it)}
            write(result)
            return result
        }
        val root=JSONObject(raw)
        require(root.getInt("schema")==1)
        val items=root.getJSONArray("items")
        val rows=root.getJSONArray("records")
        return Workspace(List(items.length()){i->items.getJSONObject(i).let{
            CatalogItem(it.getString("id"),CatalogKind.valueOf(it.getString("kind")),it.getString("name"),it.getString("unit"),it.getBoolean("archived"),it.optString("phone"),it.optString("address"),it.optString("notes"))
        }},List(rows.length()){i->rows.getJSONObject(i).let{r->
            val c=r.getJSONObject("consumption")
            Hatch(r.getString("id"),LocalDate.parse(r.getString("day")),r.getInt("number"),r.getString("customer"),r.getLong("birds"),r.getString("method"),c.keys().asSequence().associateWith{BigDecimal(c.getString(it))},r.getString("notes"))
        }},root.optJSONArray("attachments")?.let{a->List(a.length()){i->a.getJSONObject(i).let{
            Attachment(it.getString("id"),it.getString("recordId"),it.getString("name"),it.getString("mime"),it.getLong("size"),it.getString("sha256"),it.getString("relativePath"),it.optString("verifiedTree").ifBlank{null})
        }}}?:emptyList(),root.optJSONObject("profile")?.let{ProfessionalProfile(it.optString("engineer"),it.optString("job"),it.optString("company"),it.optString("phone"),it.optString("email"),it.optString("address"))}?:ProfessionalProfile())
    }
    fun replace(expected:Workspace,w:Workspace)=synchronized(lock){
        check(read()==expected){"Local data changed; reopen the screen before saving"}
        write(w)
    }
    private fun write(w:Workspace){
        val items=JSONArray();w.items.forEach{items.put(JSONObject().put("id",it.id).put("kind",it.kind.name).put("name",it.name).put("unit",it.unit).put("archived",it.archived).put("phone",it.phone).put("address",it.address).put("notes",it.notes))}
        val rows=JSONArray();w.records.forEach{r->val c=JSONObject();r.consumption.forEach{(id,n)->c.put(id,n.toPlainString())};rows.put(JSONObject().put("id",r.id).put("day",r.day.toString()).put("number",r.number).put("customer",r.customerId).put("birds",r.birds).put("method",r.methodId).put("consumption",c).put("notes",r.notes))}
        val attachments=JSONArray();w.attachments.forEach{a->attachments.put(JSONObject().put("id",a.id).put("recordId",a.recordId).put("name",a.name).put("mime",a.mime).put("size",a.size).put("sha256",a.sha256).put("relativePath",a.relativePath).put("verifiedTree",a.verifiedTree.orEmpty()))}
        val p=w.profile
        val profile=JSONObject().put("engineer",p.engineer).put("job",p.job).put("company",p.company).put("phone",p.phone).put("email",p.email).put("address",p.address)
        val bytes=JSONObject().put("schema",1).put("items",items).put("records",rows).put("attachments",attachments).put("profile",profile).toString().toByteArray(Charsets.UTF_8)
        val s=file.startWrite()
        try{s.write(bytes);file.finishWrite(s)}catch(e:Exception){file.failWrite(s);throw e}
    }
}
