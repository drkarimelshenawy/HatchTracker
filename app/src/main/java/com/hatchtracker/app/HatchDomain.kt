package com.hatchtracker.app

import java.math.BigDecimal
import java.time.LocalDate
import java.util.UUID

enum class CatalogKind { CUSTOMER, PRODUCT, METHOD, HATCH }
data class CatalogItem(val id:String,val kind:CatalogKind,val name:String,val unit:String="",val archived:Boolean=false,val phone:String="",val address:String="",val notes:String="",val pinned:Boolean=false)
data class Hatch(val id:String,val day:LocalDate,val number:Int,val customerId:String,val birds:Long,val methodId:String,val consumption:Map<String,BigDecimal>,val notes:String="",val hatchId:String="")
data class Attachment(val id:String,val recordId:String,val name:String,val mime:String,val size:Long,val sha256:String,val relativePath:String,val verifiedTree:String?=null,val notes:String="")
data class ProfessionalProfile(val engineer:String="",val job:String="",val company:String="",val phone:String="",val email:String="",val address:String="",val companyLogo:String="",val profilePhoto:String="") {
    fun media()=listOf(companyLogo,profilePhoto).filter{it.isNotBlank()}.distinct()
}
data class Workspace(val items:List<CatalogItem>,val records:List<Hatch>,val attachments:List<Attachment> = emptyList(),val profile:ProfessionalProfile=ProfessionalProfile(),val reportDefaults:ReportOptions?=null) {
    fun pristine()=copy(reportDefaults=null)==seeded()
    fun nextNumber(day:LocalDate):Int = Math.addExact(records.filter{it.day==day}.maxOfOrNull{it.number} ?: 0,1)
    fun save(item:CatalogItem):Workspace {
        require(item.name.isNotBlank())
        val old=items.find{it.id==item.id}
        require(old==null || old.kind==item.kind)
        require(items.none{it.id!=item.id && it.kind==item.kind && (it.name.trim().equals(item.name.trim(),true)||(item.kind!=CatalogKind.PRODUCT&&CatalogSearch.normalize(it.name)==CatalogSearch.normalize(item.name)&&old?.name!=item.name))}){"Duplicate name"}
        if(old!=null && old.kind==CatalogKind.PRODUCT && records.any{it.consumption.containsKey(old.id)})
            require(old.unit==item.unit){"Unit already used; archive and add a new product"}
        val clean=item.copy(name=item.name.trim(),pinned=item.pinned&&!item.archived&&item.kind!=CatalogKind.PRODUCT)
        return copy(items=if(old==null)items+clean else items.map{if(it.id==item.id)clean else it})
    }
    /** Display order only; original eight workbook columns remain fixed. */
    fun addAttachment(a:Attachment):Workspace {
        require(records.any{it.id==a.recordId}){"Hatch no longer exists"}
        val existing=attachments.firstOrNull{it.id==a.id}
        require(existing==null||existing==a){"Attachment identifier collision"}
        if(existing!=null||attachments.any{it.recordId==a.recordId&&it.sha256==a.sha256&&it.size==a.size})return this
        require(attachments.none{it.relativePath==a.relativePath}){"Attachment path collision"}
        return copy(attachments=attachments+a)
    }
    fun noteAttachment(id:String,notes:String):Workspace {
        require(notes.length<=4000){"Attachment note too long"}
        require(attachments.any{it.id==id}){"Attachment not found"}
        return copy(attachments=attachments.map{if(it.id==id)it.copy(notes=notes) else it})
    }
    fun hatchName(record:Hatch):String=items.firstOrNull{it.id==record.hatchId&&it.kind==CatalogKind.HATCH}?.name?:"Hatch "+record.number
    fun isReferenced(id:String)=records.any{it.hatchId==id||it.customerId==id||it.methodId==id||it.consumption.containsKey(id)}
    fun removeCatalog(id:String):Workspace {
        val item=items.first{it.id==id};require(item.kind!=CatalogKind.PRODUCT&&!isReferenced(id)){"Item has existing records; archive instead"}
        return copy(items=items.filterNot{it.id==id})
    }
    fun moveProduct(id:String,delta:Int):Workspace {require(items.any{it.id==id&&it.kind==CatalogKind.PRODUCT});return moveCatalog(id,delta)}
    fun moveCatalog(id:String,delta:Int):Workspace {
        require(delta==1||delta==-1)
        val kind=items.first{it.id==id}.kind
        val indices=items.indices.filter{items[it].kind==kind}
        val at=indices.indexOfFirst{items[it].id==id}
        require(at>=0)
        val next=at+delta
        if(next !in indices.indices)return this
        val updated=items.toMutableList()
        val a=indices[at];val b=indices[next];val first=updated[a];updated[a]=updated[b];updated[b]=first
        return copy(items=updated)
    }
    fun save(record:Hatch):Workspace {
        require(record.number>0 && record.birds>0)
        require(records.none{it.id!=record.id && it.day==record.day && it.number==record.number}){"Duplicate hatch number"}
        val old=records.find{it.id==record.id}
        fun valid(id:String,kind:CatalogKind,previous:Boolean)=items.any{it.id==id && it.kind==kind && (!it.archived || previous)}
        require(record.hatchId.isEmpty()&&old?.hatchId.orEmpty().isEmpty()||valid(record.hatchId,CatalogKind.HATCH,old?.hatchId==record.hatchId))
        require(valid(record.customerId,CatalogKind.CUSTOMER,old?.customerId==record.customerId))
        require(valid(record.methodId,CatalogKind.METHOD,old?.methodId==record.methodId))
        require(record.consumption.all{(id,quantity)->valid(id,CatalogKind.PRODUCT,old?.consumption?.containsKey(id)==true) && quantity.signum()>=0 && quantity.precision()<=15 && quantity.scale() in -9..9})
        return copy(records=records.filterNot{it.id==record.id}+record.copy(consumption=record.consumption.mapValues{BigDecimal(it.value.toPlainString())}))
    }
    fun filtered(from:LocalDate,to:LocalDate,customer:String?=null,product:String?=null,method:String?=null,hatch:String?=null):List<Hatch>{
        require(!from.isAfter(to))
        return records.filter{!it.day.isBefore(from)&&!it.day.isAfter(to)&&(customer==null||it.customerId==customer)&&(method==null||it.methodId==method)&&(hatch==null||it.hatchId==hatch)&&(product==null||(it.consumption[product]?.signum()?:0)>0)}.sortedWith(compareBy<Hatch>{it.day}.thenBy{it.number})
    }
    fun summarize(rows:List<Hatch>):Totals{
        val quantities=mutableMapOf<String,BigDecimal>()
        rows.forEach{r->r.consumption.forEach{(id,n)->quantities[id]=(quantities[id]?:BigDecimal.ZERO).add(n)}}
        return Totals(rows.fold(0L){sum,r->Math.addExact(sum,r.birds)},rows.size,rows.map{it.customerId}.toSet().size,rows.map{it.day}.toSet().size,quantities)
    }
    companion object {
        val originalProducts=listOf("Innovax ND-IBD 2000 D","Innovax ND-IBD 4000 D","Innovax ILT-IBD 2000 D","H9 PAMP","H9+ND PAMP","Excenel","Spray","Other")
        fun seeded()=Workspace(originalProducts.mapIndexed{i,n->CatalogItem("product-"+(i+1),CatalogKind.PRODUCT,n)},emptyList())
        fun newId()=UUID.randomUUID().toString()
    }
}
data class Totals(val birds:Long,val hatches:Int,val customers:Int,val days:Int,val consumption:Map<String,BigDecimal>)
