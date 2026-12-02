package com.hatchtracker.app

import org.json.JSONObject
import java.time.LocalDate
import java.security.MessageDigest

/** Raw form text, including incomplete/invalid input. Never part of Workspace or exports. */
internal data class DraftChoice(val id:String="",val text:String="")
internal data class HatchDraft(
    val recordId:String,val editId:String?,val baseline:String?,val day:String,
    val hatch:DraftChoice=DraftChoice(),val customer:DraftChoice=DraftChoice(),val method:DraftChoice=DraftChoice(),
    val birds:String="",val notes:String="",val amounts:Map<String,String> = emptyMap(),
    val savedAt:Long=0,val submittedFingerprint:String?=null
){
    val key get()=editId?.let{"edit:"+it}?:"new"
    fun number(w:Workspace,old:Hatch?):String{
        val date=runCatching{LocalDate.parse(day)}.getOrNull()?:return ""
        return (if(old?.day==date)old.number else w.nextNumber(date)).toString()
    }
    fun conflicts(w:Workspace):Boolean=editId!=null&&w.records.firstOrNull{it.id==editId}?.let{fingerprint(it)}!=baseline
    fun committed(w:Workspace):Boolean{
        val record=w.records.firstOrNull{it.id==recordId}?:return false
        return if(editId==null)true else submittedFingerprint!=null&&fingerprint(record)==submittedFingerprint
    }
    companion object{
        fun start(w:Workspace,old:Hatch?,day:LocalDate):HatchDraft{
            fun choice(id:String)=DraftChoice(id,w.items.firstOrNull{it.id==id}?.name.orEmpty())
            return HatchDraft(old?.id?:Workspace.newId(),old?.id,old?.let{fingerprint(it)},(old?.day?:day).toString(),
                choice(old?.hatchId.orEmpty()),choice(old?.customerId.orEmpty()),choice(old?.methodId.orEmpty()),
                old?.birds?.toString().orEmpty(),old?.notes.orEmpty(),old?.consumption.orEmpty().mapValues{it.value.toPlainString()})
        }
        fun fingerprint(r:Hatch):String{
            val fields=listOf(r.id,r.day.toString(),r.number.toString(),r.hatchId,r.customerId,r.birds.toString(),r.methodId,r.notes)+
                r.consumption.toSortedMap().flatMap{(k,v)->listOf(k,v.toPlainString())}
            val digest=MessageDigest.getInstance("SHA-256")
            fields.forEach{field->
                val bytes=field.toByteArray(Charsets.UTF_8)
                digest.update(java.nio.ByteBuffer.allocate(4).putInt(bytes.size).array());digest.update(bytes)
            }
            return digest.digest().joinToString(""){"%02x".format(it)}
        }
    }
}
internal object HatchDraftCodec{
    fun encode(d:HatchDraft):String{
        fun choice(c:DraftChoice)=JSONObject().put("id",c.id).put("text",c.text)
        val a=JSONObject();d.amounts.forEach{(k,v)->a.put(k,v)}
        return JSONObject().put("schema",1).put("recordId",d.recordId).put("editId",d.editId.orEmpty()).put("baseline",d.baseline.orEmpty())
            .put("day",d.day).put("hatch",choice(d.hatch)).put("customer",choice(d.customer)).put("method",choice(d.method))
            .put("birds",d.birds).put("notes",d.notes).put("amounts",a).put("savedAt",d.savedAt)
            .put("submitted",d.submittedFingerprint.orEmpty()).toString()
    }
    fun decode(raw:String):HatchDraft{
        val o=JSONObject(raw);require(o.getInt("schema")==1)
        fun choice(k:String)=o.getJSONObject(k).let{DraftChoice(it.getString("id"),it.getString("text"))}
        val a=o.getJSONObject("amounts")
        val d=HatchDraft(o.getString("recordId"),o.getString("editId").ifBlank{null},o.getString("baseline").ifBlank{null},
            o.getString("day"),choice("hatch"),choice("customer"),choice("method"),o.getString("birds"),o.getString("notes"),
            a.keys().asSequence().associateWith{a.getString(it)},o.getLong("savedAt"),o.optString("submitted").ifBlank{null})
        require(d.recordId.isNotBlank()&&((d.editId==null&&d.baseline==null)||(d.editId==d.recordId&&d.baseline?.matches(Regex("[0-9a-f]{64}"))==true)))
        require(d.submittedFingerprint==null||d.submittedFingerprint.matches(Regex("[0-9a-f]{64}")))
        return d
    }
}
