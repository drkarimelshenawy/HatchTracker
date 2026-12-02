package com.hatchtracker.app

import java.math.BigDecimal
import java.time.LocalDate

internal object HatchInputValidation {
    fun normalized(s:String):String = s.trim().map { c ->
        when {
            c == '٫' || c == ',' -> '.'
            c.isDigit() && c.digitToIntOrNull()!=null -> ('0'.code + c.digitToInt()).toChar()
            else -> c
        }
    }.joinToString("")
    fun quantity(s:String):BigDecimal? = normalized(s).toBigDecimalOrNull()?.takeIf{
        it.signum()>=0 && it.precision()<=15 && it.scale() in -9..9
    }
    fun errors(w:Workspace,old:Hatch?,day:String,number:String,customer:String,birds:String,method:String,amounts:Map<String,String>,ar:Boolean,hatch:String?=null):Map<String,String>{
        fun tr(a:String,b:String)=if(ar)a else b
        val issues=linkedMapOf<String,String>()
        val d=runCatching{LocalDate.parse(day)}.getOrNull()
        val n=normalized(number).toIntOrNull()
        if(d==null)issues["day"]=tr("اختر تاريخًا صحيحًا","Choose a valid date")
        if(n==null||n<=0)issues["number"]=tr("أدخل رقم هاتش أكبر من صفر","Enter a hatch number greater than zero")
        else if(w.records.any{it.id!=old?.id&&it.day==d&&it.number==n})issues["number"]=tr("هذا الرقم مستخدم في نفس اليوم","This number is already used on this date")
        fun valid(id:String,k:CatalogKind,previous:Boolean)=w.items.any{it.id==id&&it.kind==k&&(!it.archived||previous)}
        if(hatch!=null&&!valid(hatch,CatalogKind.HATCH,old?.hatchId==hatch))issues["hatch"]=tr("اختر اسم الهاتش","Choose a hatch name")
        if(!valid(customer,CatalogKind.CUSTOMER,old?.customerId==customer))issues["customer"]=tr("اختر العميل","Choose a customer")
        if((normalized(birds).toLongOrNull()?:0)<=0)issues["birds"]=tr("أدخل عدد طيور صحيحًا أكبر من صفر","Enter a positive whole number of birds")
        if(!valid(method,CatalogKind.METHOD,old?.methodId==method))issues["method"]=tr("اختر طريقة التحصين","Choose a vaccination method")
        amounts.filterValues{it.isNotBlank()}.forEach{(id,v)->
            if(quantity(v)==null||!valid(id,CatalogKind.PRODUCT,old?.consumption?.containsKey(id)==true))
                issues["product:"+id]=tr("أدخل كمية صحيحة غير سالبة","Enter a valid non-negative quantity")
        }
        return issues
    }
}
