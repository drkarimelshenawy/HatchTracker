package com.hatchtracker.app

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable internal fun WorkCalendarPanel(w:Workspace,drafts:List<HatchDraft>?,store:WorkCalendarStore,
    selected:LocalDate,select:(LocalDate)->Unit,ar:Boolean,busy:Boolean,
    onAdd:(LocalDate)->Unit,onRecord:(String)->Unit,onDraft:(HatchDraft)->Unit,
    onMark:(LocalDate,WorkDayMark?)->Unit,back:()->Unit){
    fun tr(a:String,b:String)=if(ar)a else b
    val today=LocalDate.now()
    val month=YearMonth.from(selected)
    val locale=Locale.forLanguageTag(if(ar)"ar-EG" else "en-US")
    var revision by remember{mutableIntStateOf(0)}
    DisposableEffect(store){val stop=store.observe{revision++};onDispose{stop()}}
    val cells=remember(month){WorkCalendar.cells(month)}
    val days=remember(w,drafts,month,revision,store){
        (cells.filterNotNull()).associateWith{day->
            runCatching{WorkCalendar.day(w,drafts.orEmpty(),day,store.read(day))}
        }
    }
    val current=days[selected]?.getOrNull()
    val stateKnown=drafts!=null&&current!=null
    val scheme=MaterialTheme.colorScheme
    fun label(status:WorkDayStatus)=when(status){
        WorkDayStatus.EMPTY->tr("بدون سجلات","No records")
        WorkDayStatus.RECORDED->tr("عمل مسجل","Work recorded")
        WorkDayStatus.DRAFT->tr("مسودة / غير مكتمل","Draft / incomplete")
        WorkDayStatus.COMPLETE->tr("مكتمل","Complete")
        WorkDayStatus.NO_WORK->tr("لا يوجد عمل","No work")
    }
    fun tone(status:WorkDayStatus)=when(status){
        WorkDayStatus.EMPTY->scheme.surfaceVariant
        WorkDayStatus.RECORDED->scheme.secondaryContainer
        WorkDayStatus.DRAFT->scheme.errorContainer
        WorkDayStatus.COMPLETE->scheme.primaryContainer
        WorkDayStatus.NO_WORK->scheme.tertiaryContainer
    }
    fun marker(status:WorkDayStatus)=when(status){
        WorkDayStatus.EMPTY->""
        WorkDayStatus.RECORDED->"•"
        WorkDayStatus.DRAFT->"!"
        WorkDayStatus.COMPLETE->"✓"
        WorkDayStatus.NO_WORK->"–"
    }
    PageHeading(tr("تقويم العمل","Work calendar"),tr("تابع سجلاتك وحالة كل يوم","Review records and daily work status"))
    TextButton(onClick=back,enabled=!busy){Text(tr("رجوع","Back"))}
    FormGroup(tr("التقويم","Calendar")){
        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
            TextButton(onClick={select(selected.minusMonths(1))}){Text(tr("السابق","Prev"))}
            Text(month.atDay(1).format(DateTimeFormatter.ofPattern("MMMM yyyy",locale)),Modifier.weight(1f),
                textAlign=androidx.compose.ui.text.style.TextAlign.Center,fontWeight=FontWeight.SemiBold)
            TextButton(onClick={select(selected.plusMonths(1))}){Text(tr("التالي","Next"))}
        }
        TextButton(onClick={select(today)},modifier=Modifier.align(Alignment.CenterHorizontally)){Text(tr("اليوم","Today"))}
        val weekdays=if(ar)listOf("س","ح","ن","ث","ر","خ","ج") else listOf("Sa","Su","Mo","Tu","We","Th","Fr")
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(3.dp)){
            weekdays.forEach{Text(it,Modifier.weight(1f),style=MaterialTheme.typography.labelSmall,textAlign=androidx.compose.ui.text.style.TextAlign.Center)}
        }
        cells.chunked(7).forEach{week->
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(3.dp)){
                week.forEach{day->
                    if(day==null){Spacer(Modifier.weight(1f).height(52.dp))}
                    else{
                        val status=if(drafts!=null)days[day]?.getOrNull()?.status else null
                        val shape=RoundedCornerShape(8.dp)
                        val description=day.toString()+" · "+(status?.let{label(it)}?:tr("حالة غير متاحة","Status unavailable"))
                        Column(Modifier.weight(1f).heightIn(min=52.dp)
                            .background(if(status==null)scheme.surfaceVariant else tone(status),shape)
                            .border(if(day==selected)2.dp else if(day==today)1.dp else 0.dp,if(day==selected||day==today)scheme.primary else Color.Transparent,shape)
                            .clickable{select(day)}.semantics{contentDescription=description}.padding(vertical=4.dp),
                            horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.Center){
                            Text(day.dayOfMonth.toString(),style=MaterialTheme.typography.bodyMedium,fontWeight=if(day==selected)FontWeight.Bold else FontWeight.Normal)
                            Text(if(status==null)"?" else marker(status).ifBlank{" "},style=MaterialTheme.typography.labelMedium,color=scheme.onSurface)
                        }
                    }
                }
            }
        }
        WorkDayStatus.entries.filter{it!=WorkDayStatus.EMPTY}.chunked(2).forEach{pair->
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(6.dp)){
                pair.forEach{status->Row(Modifier.weight(1f),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(4.dp)){
                    Box(Modifier.size(19.dp).background(tone(status),RoundedCornerShape(5.dp)),contentAlignment=Alignment.Center){Text(marker(status),style=MaterialTheme.typography.labelSmall)}
                    Text(label(status),style=MaterialTheme.typography.labelSmall)
                }}
            }
        }
    }
    val rows=current?.records?:w.records.filter{it.day==selected}.sortedBy{it.number}
    val totals=w.summarize(rows)
    FormGroup(selected.format(DateTimeFormatter.ofPattern("EEE, d MMMM yyyy",locale))){
        Text(if(stateKnown)label(current!!.status) else tr("تعذر تحديد حالة اليوم بأمان","Day status unavailable"),fontWeight=FontWeight.SemiBold,color=if(stateKnown)scheme.primary else scheme.error)
        SummaryTiles(tr("إجمالي الطيور","Birds") to totals.birds.toString(),tr("السجلات","Records") to totals.hatches.toString(),tr("العملاء","Customers") to totals.customers.toString(),tr("الهاتشات","Hatches") to rows.map{it.hatchId}.filter{it.isNotBlank()}.distinct().size.toString())
        Button(enabled=!busy,onClick={onAdd(selected)},modifier=Modifier.fillMaxWidth()){Text(tr("إضافة سجل لهذا اليوم","Add record for this day"))}
        if(rows.isEmpty())Text(tr("لا توجد سجلات محفوظة في هذا اليوم.","No saved records for this day."),style=MaterialTheme.typography.bodySmall)
        val names=w.items.associateBy{it.id}
        rows.forEach{r->
            OutlinedCard(onClick={onRecord(r.id)},modifier=Modifier.fillMaxWidth()){
                Column(Modifier.padding(10.dp),verticalArrangement=Arrangement.spacedBy(3.dp)){
                    Text(w.hatchName(r),style=MaterialTheme.typography.titleSmall)
                    Text((names[r.customerId]?.name?:r.customerId)+" · "+r.birds+" "+tr("طائر","birds")+" · #"+r.number,style=MaterialTheme.typography.bodySmall)
                }
            }
        }
        if(totals.consumption.isNotEmpty()){
            HatchDivider();SectionTitle(tr("استهلاك اليوم","Daily consumption"))
            w.items.filter{it.kind==CatalogKind.PRODUCT&&totals.consumption[it.id]?.signum()!=0&&totals.consumption.containsKey(it.id)}.forEach{p->
                DetailLine(p.name,totals.consumption.getValue(p.id).toPlainString()+" "+p.unit)
            }
        }
        if(current?.drafts?.isNotEmpty()==true){
            HatchDivider();SectionTitle(tr("المسودات","Drafts"))
            current.drafts.forEach{draft->
                Text(listOf(draft.hatch.text,draft.customer.text,draft.birds).filter{it.isNotBlank()}.joinToString(" · ").ifBlank{tr("مسودة غير مكتملة","Unfinished draft")})
                if(draft.conflicts(w))Text(tr("تعارض مع سجل محفوظ؛ راجع المسودة من الرئيسية.","Conflict with a saved record; review draft from Home."),color=scheme.error,style=MaterialTheme.typography.bodySmall)
                else TextButton(enabled=!busy,onClick={onDraft(draft)}){Text(tr("استكمال المسودة","Resume draft"))}
            }
        }
        if(stateKnown&&current!=null&&!selected.isAfter(today)){
            HatchDivider()
            if(current.closed){
                OutlinedButton(enabled=!busy,onClick={onMark(selected,null)},modifier=Modifier.fillMaxWidth()){Text(tr("إعادة فتح يوم العمل","Reopen work day"))}
            }else if(current.drafts.isNotEmpty()){
                Text(tr("أكمل المسودات أو تجاهلها قبل إغلاق اليوم.","Finish or discard drafts before closing the day."),style=MaterialTheme.typography.bodySmall)
            }else{
                OutlinedButton(enabled=!busy,onClick={onMark(selected,if(rows.isEmpty())WorkDayMark.NO_WORK else WorkDayMark.COMPLETE)},modifier=Modifier.fillMaxWidth()){
                    Text(if(rows.isEmpty())tr("لا يوجد عمل في هذا اليوم","No work on this day") else tr("تحديد العمل كمكتمل","Mark work complete"))
                }
            }
            Text(tr("حالة اليوم محلية على هذا الهاتف، ولا تغيّر السجلات.","Day status stays on this device and does not change records."),style=MaterialTheme.typography.labelSmall)
        }
    }
}
