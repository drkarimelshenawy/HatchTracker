package com.hatchtracker.app

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.text.NumberFormat
import java.util.Locale

/** Read-only statistics, deliberately kept within the existing reports page. */
@Composable internal fun WorkAnalyticsPanel(a:AnalyticsSnapshot,ar:Boolean,include:Boolean,setInclude:(Boolean)->Unit){
    fun tr(x:String,y:String)=if(ar)x else y
    val nf=remember(ar){NumberFormat.getIntegerInstance(Locale.forLanguageTag(if(ar)"ar-EG" else "en-US"))}
    fun n(v:Long)=nf.format(v)
    var expanded by rememberSaveable{mutableStateOf(true)}
    var byRecords by rememberSaveable{mutableStateOf(false)}
    var category by rememberSaveable{mutableStateOf("hatch")}
    var all by rememberSaveable{mutableStateOf(false)}
    FormGroup(tr("إحصائيات العمل","Work analytics")){
        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
            Text(tr("مقارنة وتحليل البيانات","Compare and analyze work"),Modifier.weight(1f),style=MaterialTheme.typography.titleSmall)
            TextButton(onClick={expanded=!expanded}){Text(if(expanded)tr("إخفاء","Hide") else tr("عرض","Show"))}
        }
        if(expanded){
            Text(tr("الفترة الحالية: ","Current: ")+a.currentRange,style=MaterialTheme.typography.bodySmall)
            Text(tr("الفترة السابقة المماثلة: ","Previous equal-length period: ")+a.previousRange,style=MaterialTheme.typography.bodySmall)
            if(a.filters.isNotEmpty())Text(tr("تطبق الفلاتر الحالية على جميع النتائج.","Current filters apply to all results."),style=MaterialTheme.typography.labelSmall)
            SummaryTiles(tr("إجمالي الطيور","Birds") to n(a.current.birds),tr("السجلات","Records") to n(a.current.records.toLong()),tr("الهاتشات المختلفة","Distinct hatches") to n(a.current.hatches.toLong()),tr("العملاء","Customers") to n(a.current.customers.toLong()))
            if(a.current.unnamedRecords>0)Text(tr("سجلات قديمة بدون اسم هاتش: ","Legacy unnamed records: ")+a.current.unnamedRecords,style=MaterialTheme.typography.bodySmall)
            HatchDivider()
            SectionTitle(tr("مقارنة الفترتين","Period comparison"))
            Text(tr("الحالي / السابق","Current / previous"),style=MaterialTheme.typography.labelSmall)
            listOf(Triple(tr("الطيور","Birds"),a.current.birds,a.previous.birds),
                Triple(tr("السجلات","Records"),a.current.records.toLong(),a.previous.records.toLong()),
                Triple(tr("الهاتشات المختلفة","Distinct hatches"),a.current.hatches.toLong(),a.previous.hatches.toLong()),
                Triple(tr("العملاء","Customers"),a.current.customers.toLong(),a.previous.customers.toLong()),
                Triple(tr("أيام العمل","Work days"),a.current.days.toLong(),a.previous.days.toLong())).forEach{(label,current,previous)->
                val pct=WorkAnalytics.percent(current,previous)
                Column(Modifier.fillMaxWidth().padding(vertical=3.dp)){
                    Row(verticalAlignment=Alignment.CenterVertically){Text(label,Modifier.weight(1f),style=MaterialTheme.typography.bodyMedium);Text(n(current)+" / "+n(previous),fontWeight=FontWeight.SemiBold)}
                    Text(if(pct==null)tr("لا توجد قيمة سابقة للمقارنة","No previous baseline") else (if(pct.signum()>0)"+" else "")+pct.toPlainString()+"%",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            HatchDivider()
            SectionTitle(tr("آخر 6 أشهر حتى نهاية الفترة","Six months ending at selected end date"))
            Text(tr("الشهر الأخير قد يكون غير مكتمل؛ الأرقام فعلية حتى تاريخ النهاية.","The last month may be partial; counts are actual through the selected end date."),style=MaterialTheme.typography.bodySmall)
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(6.dp)){
                FilterChip(selected=!byRecords,onClick={byRecords=false},label={Text(tr("الطيور","Birds"))})
                FilterChip(selected=byRecords,onClick={byRecords=true},label={Text(tr("السجلات","Records"))})
            }
            val maxMonth=a.months.maxOfOrNull{if(byRecords)it.records.toLong() else it.birds}?:0
            a.months.forEach{m->
                val v=if(byRecords)m.records.toLong() else m.birds
                AnalyticsBar(m.range.from.toString().take(7),n(v),v,maxMonth)
            }
            HatchDivider()
            SectionTitle(tr("الأكثر نشاطًا","Most active"))
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(5.dp)){
                listOf("hatch" to tr("الهاتشات","Hatches"),"customer" to tr("العملاء","Customers"),"products" to tr("الاستهلاك","Usage")).forEach{(key,label)->
                    FilterChip(selected=category==key,onClick={category=key;all=false},label={Text(label)})
                }
            }
            if(category=="products"){
                Text(tr("كل صنف بوحدته الخاصة: الحالي / السابق","Each product in its own unit: current / previous"),style=MaterialTheme.typography.bodySmall)
                val items=a.products.filter{it.current.signum()!=0||it.previous.signum()!=0}
                if(items.isEmpty())Text(tr("لا يوجد استهلاك مسجل في الفترتين.","No recorded consumption in either period."))
                (if(all)items else items.take(5)).forEach{p->
                    Text(p.name,fontWeight=FontWeight.Medium)
                    Text(p.current.toPlainString()+" / "+p.previous.toPlainString()+" "+p.unit.ifBlank{tr("وحدة غير محددة","unit unspecified")},style=MaterialTheme.typography.bodyMedium)
                }
                if(items.size>5)TextButton(onClick={all=!all}){Text(if(all)tr("عرض أقل","Show less") else tr("عرض الكل","Show all"))}
            }else{
                val ranked=WorkAnalytics.rank(if(category=="hatch")a.hatches else a.customers,byRecords)
                val max=ranked.maxOfOrNull{if(byRecords)it.records.toLong() else it.birds}?:0
                if(ranked.isEmpty())Text(tr("لا توجد سجلات في الفترة.","No records in this period."))
                (if(all)ranked else ranked.take(5)).forEach{r->
                    val v=if(byRecords)r.records.toLong() else r.birds
                    AnalyticsBar(r.name.ifBlank{tr("سجلات قديمة بلا اسم","Legacy unnamed records")},n(v),v,max)
                    Text(n(r.birds)+" "+tr("طائر","birds")+" · "+n(r.records.toLong())+" "+tr("سجل","records"),style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if(ranked.size>5)TextButton(onClick={all=!all}){Text(if(all)tr("عرض أقل","Show less") else tr("عرض الكل","Show all"))}
            }
        }
        HatchDivider()
        Row(verticalAlignment=Alignment.CenterVertically){
            Checkbox(checked=include,onCheckedChange=setInclude)
            Text(tr("إدراج الإحصائيات في تقارير Excel وPDF","Include analytics in Excel and PDF reports"),Modifier.weight(1f),style=MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable private fun AnalyticsBar(label:String,value:String,count:Long,max:Long){
    val f=if(max<=0)0f else (count.toDouble()/max.toDouble()).toFloat().coerceIn(0f,1f)
    Column(Modifier.fillMaxWidth().padding(vertical=3.dp),verticalArrangement=Arrangement.spacedBy(3.dp)){
        Row(verticalAlignment=Alignment.CenterVertically){Text(label,Modifier.weight(1f),style=MaterialTheme.typography.bodyMedium);Text(value,style=MaterialTheme.typography.labelLarge)}
        Box(Modifier.fillMaxWidth().height(9.dp).background(MaterialTheme.colorScheme.surfaceVariant,RoundedCornerShape(6.dp))){
            if(f>0f)Box(Modifier.fillMaxWidth(f).fillMaxHeight().background(MaterialTheme.colorScheme.primary,RoundedCornerShape(6.dp)))
        }
    }
}
