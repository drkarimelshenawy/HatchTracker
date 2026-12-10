package com.hatchtracker.app

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.Saver
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.math.BigDecimal

private fun kindLabel(k:CatalogKind,ar:Boolean)=when(k){
    CatalogKind.CUSTOMER->if(ar)"العملاء" else "Customers"
    CatalogKind.PRODUCT->if(ar)"الأصناف والتحصينات" else "Products"
    CatalogKind.METHOD->if(ar)"طرق التحصين" else "Methods"
    CatalogKind.HATCH->if(ar)"إدارة الهاتشات" else "Hatch Manager"
}
@Composable fun CatalogLinks(ar:Boolean,open:(CatalogKind)->Unit){
    CatalogKind.entries.forEach{k->OutlinedButton(onClick={open(k)},modifier=Modifier.fillMaxWidth()){Text(kindLabel(k,ar))}}
}
@Composable fun WorkspaceUI(store:WorkspaceStore,ar:Boolean,page:String,kind:CatalogKind?,back:()->Unit,error:(String)->Unit,editingChanged:(Boolean)->Unit={},navigate:(String)->Unit={},addRequested:Boolean=false,consumeAdd:()->Unit={},scrollToTop:suspend ()->Unit={}){
    fun tr(a:String,b:String)=if(ar)a else b
    var w by remember(store){mutableStateOf<Workspace?>(null)}
    var loadError by remember(store){mutableStateOf(false)}
    var busy by remember{mutableStateOf(false)}
    var editId by rememberSaveable{mutableStateOf<String?>(null)}
    val edit=w?.records?.firstOrNull{it.id==editId}
    var newRecord by rememberSaveable{mutableStateOf(false)}
    var newDateText by rememberSaveable{mutableStateOf(LocalDate.now().toString())}
    val newDate=LocalDate.parse(newDateText)
    var editorGeneration by rememberSaveable{mutableIntStateOf(0)}
    var resumeDraftKey by rememberSaveable{mutableStateOf<String?>(null)}
    var activeCatalog by remember{mutableStateOf<CatalogKind?>(null)}
    var calendarOpen by rememberSaveable{mutableStateOf(false)}
    var calendarDate by rememberSaveable{mutableStateOf(LocalDate.now().toString())}
    var from by rememberSaveable(page){mutableStateOf(LocalDate.now().toString())}
    var to by rememberSaveable(page){mutableStateOf(LocalDate.now().toString())}
    LaunchedEffect(addRequested,w!=null){if(addRequested&&w!=null){if(!busy){newDateText=if(page=="records")runCatching{LocalDate.parse(to).toString()}.getOrDefault(LocalDate.now().toString()) else LocalDate.now().toString();newRecord=true};consumeAdd()}}
    var filterCustomer by rememberSaveable{mutableStateOf("")}
    var filterProduct by rememberSaveable{mutableStateOf("")}
    var filterMethod by rememberSaveable{mutableStateOf("")}
    var filterHatch by rememberSaveable{mutableStateOf("")}
    var deleting by remember{mutableStateOf<Hatch?>(null)}
    var attachingId by androidx.compose.runtime.saveable.rememberSaveable{mutableStateOf<String?>(null)}
    val attaching=w?.records?.firstOrNull{it.id==attachingId}
    var search by rememberSaveable(page){mutableStateOf("")}
    var customerHistory by remember{mutableStateOf<CatalogItem?>(null)}
    var detailId by rememberSaveable{mutableStateOf<String?>(null)}
    val detail=w?.records?.firstOrNull{it.id==detailId}
    LaunchedEffect(newRecord,editId,attachingId,detailId,customerHistory?.id,activeCatalog,editorGeneration,calendarOpen){scrollToTop()}
    val isEditing=busy||attaching!=null||activeCatalog!=null||newRecord||edit!=null||customerHistory!=null||detail!=null
    SideEffect{editingChanged(isEditing||calendarOpen)}
    DisposableEffect(Unit){onDispose{editingChanged(false)}}
    val scope=rememberCoroutineScope()
    val context=LocalContext.current
    val draftStore=remember(context){HatchDraftStore(context)}
    val calendarStore=remember(context){WorkCalendarStore(context)}
    var draftRevision by remember{mutableIntStateOf(0)}
    LaunchedEffect(store){try{w=withContext(Dispatchers.IO){store.read()}}catch(e:Exception){loadError=true;error(e.localizedMessage?:"Read failed")}}
    LaunchedEffect(store,isEditing){if(!isEditing)while(true){kotlinx.coroutines.delay(2500);try{w=withContext(Dispatchers.IO){store.read()}}catch(e:kotlinx.coroutines.CancellationException){throw e}catch(_:Exception){}}}
    fun persist(value:Workspace,after:()->Unit={}){
        if(busy)return
        val expected=w?:return
        busy=true
        scope.launch{try{w=withContext(Dispatchers.IO){store.replace(expected,value);store.read()};after()}catch(e:Exception){error(e.localizedMessage?:"Write failed")}finally{busy=false}}
    }
    val value=w
    if(value==null){Text(if(loadError)tr("تعذر قراءة البيانات؛ لم يتم تعديلها.","Could not read data; no changes made.") else tr("جارٍ القراءة","Loading"));return}
    var exportBytes by remember{mutableStateOf<ByteArray?>(null)}
    var exportMessage by remember{mutableStateOf("")}
    var options by remember{mutableStateOf(value.reportDefaults?:ReportPreferences.read(context))}
    var pdfBytes by remember{mutableStateOf<ByteArray?>(null)}
    val pdfPicker=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")){uri->
        val bytes=pdfBytes;pdfBytes=null
        if(uri!=null&&bytes!=null){busy=true;scope.launch{try{withContext(Dispatchers.IO){
            SafeExport.write(context,uri,bytes)
        };exportMessage=tr("تم حفظ PDF والتحقق من القراءة","PDF saved and read back")}catch(e:Exception){error(e.localizedMessage?:"PDF export failed")}finally{busy=false}}}
    }
    val export=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")){uri->
        val bytes=exportBytes;exportBytes=null
        if(uri!=null&&bytes!=null){busy=true;scope.launch{try{
            withContext(Dispatchers.IO){
                SafeExport.write(context,uri,bytes)
            }
            exportMessage=tr("تم حفظ التقرير لدى مزود الملفات والتحقق من القراءة؛ الرفع السحابي غير مؤكد.","Report saved and read back; cloud upload not confirmed.")
        }catch(e:Exception){error(e.localizedMessage?:"Export failed")}finally{busy=false}}}
    }
    BackHandler(enabled=busy||attaching!=null||activeCatalog!=null||newRecord||edit!=null||customerHistory!=null||detail!=null||calendarOpen){
        if(!busy){if(attaching!=null)attachingId=null else if(detail!=null)detailId=null else if(edit!=null||newRecord){editId=null;newRecord=false} else if(customerHistory!=null)customerHistory=null else if(activeCatalog!=null)activeCatalog=null else calendarOpen=false}
    
    }
    if(attaching!=null){
        AttachmentPanel(value,attaching,ar,busy,{updated->persist(updated)},{attachingId=null},error,{w=it})
        return
    }
    if(!newRecord&&edit==null){
    detail?.let{r->
        val names=value.items.associateBy{it.id}
        PageHeading(value.hatchName(r),r.day.toString()+" · "+tr("عملية","Operation")+" #"+r.number)
        FormGroup(tr("بيانات التحصين","Vaccination details")){
            DetailLine(tr("العميل","Customer"),names[r.customerId]?.name.orEmpty())
            HatchDivider()
            DetailLine(tr("عدد الطيور","Birds"),r.birds.toString())
            HatchDivider()
            DetailLine(tr("الطريقة","Method"),names[r.methodId]?.name.orEmpty())
        }
        if(r.consumption.isNotEmpty())FormGroup(tr("الاستهلاك","Product consumption")){
            r.consumption.forEach{(id,n)->DetailLine(names[id]?.name?:id,n.toPlainString()+" "+names[id]?.unit.orEmpty())}
        }
        if(r.notes.isNotBlank())FormGroup(tr("الملاحظات","Notes")){Text(r.notes)}
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)){
            Button(onClick={attachingId=r.id},modifier=Modifier.weight(1f),shape=RoundedCornerShape(12.dp)){Text(tr("المرفقات","Attachments")+" ("+value.attachments.count{it.recordId==r.id}+")")}
            OutlinedButton(onClick={detailId=null;editId=r.id},modifier=Modifier.weight(1f),shape=RoundedCornerShape(12.dp)){Text(tr("تعديل","Edit"))}
        }
        TextButton(onClick={detailId=null}){Text(tr("رجوع","Back"))}
        return
    }
    customerHistory?.let{customer->
        PageHeading(customer.name,if(customer.kind==CatalogKind.HATCH)tr("سجل الهاتش","Hatch history") else tr("سجل العميل","Customer history"))
        val records=value.records.filter{if(customer.kind==CatalogKind.HATCH)it.hatchId==customer.id else it.customerId==customer.id}.sortedWith(compareByDescending<Hatch>{it.day}.thenByDescending{it.number})
        val t=value.summarize(records)
        SummaryTiles(tr("إجمالي الطيور","Birds") to t.birds.toString(),tr("الهاتشات","Hatches") to t.hatches.toString(),tr("العملاء","Customers") to t.customers.toString(),tr("أيام العمل","Working days") to t.days.toString())
        val used=value.items.filter{it.kind==CatalogKind.PRODUCT&&t.consumption.containsKey(it.id)}
        if(used.isNotEmpty())FormGroup(tr("إجمالي الأصناف","Product totals")){used.forEach{DetailLine(it.name,t.consumption[it.id]?.toPlainString().orEmpty()+" "+it.unit)}}
        SectionTitle(tr("السجلات","Records")+" ("+records.size+")")
        records.forEach{r->Card(onClick={detailId=r.id},modifier=Modifier.fillMaxWidth(),colors=CardDefaults.cardColors(containerColor=MaterialTheme.colorScheme.surface)){
            Row(Modifier.padding(12.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)){
                HatchIconTile(R.drawable.ht_egg)
                Column(Modifier.weight(1f)){Text(value.hatchName(r),style=MaterialTheme.typography.titleMedium);Text(r.day.toString(),style=MaterialTheme.typography.bodySmall)}
                Text(r.birds.toString(),style=MaterialTheme.typography.titleMedium)
            }
        }}
        if(records.isNotEmpty())OutlinedButton(enabled=!busy,onClick={busy=true;scope.launch{try{
            val f=withContext(Dispatchers.IO){ReportShare.stage(context,"HatchTracker-History.xlsx",Workbook.make(value,records,true,ReportOptions(),records.last().day.toString()+" — "+records.first().day,ReportMedia.logo(context,value,ReportOptions())))}
            ReportShare.share(context,f,MasterWorkbook.MIME)
        }catch(e:Exception){error(e.localizedMessage?:"Share failed")}finally{busy=false}}},modifier=Modifier.fillMaxWidth()){Text(if(customer.kind==CatalogKind.HATCH)tr("مشاركة تقرير الهاتش","Share hatch report") else tr("مشاركة تقرير العميل","Share customer report"))}
        TextButton(onClick={customerHistory=null}){Text(tr("رجوع","Back"))}
        return
    }
    }
    if((kind!=null||activeCatalog!=null)&&!newRecord&&edit==null){
        val k=kind?:activeCatalog!!
        CatalogEditor(value,k,ar,busy,{item,done->try{persist(value.save(item),done)}catch(e:Exception){error(e.localizedMessage?:"Invalid item")}},{customerHistory=it},{id,delta->try{persist(value.moveCatalog(id,delta))}catch(e:Exception){error(e.localizedMessage?:"Order failed")}},{id,done->try{persist(value.removeCatalog(id),done)}catch(e:Exception){error(e.localizedMessage?:"Cannot delete item")}})
        if(kind==null)TextButton(onClick={activeCatalog=null}){Text(tr("رجوع","Back"))}
        return
    }
    if(newRecord||edit!=null){
        val current=edit
        key(editorGeneration,current?.id) { HatchEditor(value,current,newDate,ar,busy,draftStore,resumeDraftKey==(current?.id?.let{"edit:"+it}?:"new"),{r,draft,next,attach->
            try{persist(value.save(r)){
                runCatching{draftStore.clear(draft,exact=true)}.onFailure{error(tr("تم حفظ السجل؛ تعذر تنظيف المسودة، ولن يتم تكراره.","Record saved; draft cleanup failed. It will not be duplicated."))}
                editId=null;newRecord=next;resumeDraftKey=null;newDateText=r.day.toString();editorGeneration++;draftRevision++;if(attach)attachingId=r.id
            }}catch(e:Exception){error(e.localizedMessage?:"Invalid record")}
        },{editId=null;newRecord=false;resumeDraftKey=null;draftRevision++;editorGeneration++},error,{item,done->
            try{persist(value.save(item)){done(item.id)}}catch(e:Exception){error(e.localizedMessage?:"Invalid item")}
        }) }
        return
    }
    if(calendarOpen){
        val drafts=remember(value,draftRevision,editorGeneration){runCatching{draftStore.list()}.getOrNull()}
        WorkCalendarPanel(value,drafts,calendarStore,LocalDate.parse(calendarDate),{calendarDate=it.toString()},ar,busy,
            onAdd={day->newDateText=day.toString();resumeDraftKey=null;editorGeneration++;newRecord=true},
            onRecord={detailId=it},onDraft={draft->resumeDraftKey=draft.key;editorGeneration++;if(draft.editId==null){newDateText=runCatching{LocalDate.parse(draft.day).toString()}.getOrDefault(LocalDate.now().toString());newRecord=true}else editId=draft.editId},
            onMark={day,mark->if(!busy){busy=true;scope.launch{try{withContext(Dispatchers.IO){DailyReminder.setDayMark(context,day,mark)}}catch(e:Exception){error(tr("تعذر تغيير حالة اليوم. راجع السجلات والمسودات ثم حاول مجددًا.","Could not change day status. Review records and drafts, then retry."))}finally{busy=false}}}},
            back={calendarOpen=false})
        return
    }
    val rows=runCatching{value.filtered(LocalDate.parse(from),LocalDate.parse(to),filterCustomer.ifBlank{null},filterProduct.ifBlank{null},filterMethod.ifBlank{null},filterHatch.ifBlank{null})}.getOrNull()?.filter{r->
        page!="records"||search.isBlank()||r.notes.contains(search,true)||r.number.toString()==search.trim()||value.items.any{it.id in listOf(r.customerId,r.methodId,r.hatchId)&&CatalogSearch.normalize(it.name).contains(CatalogSearch.normalize(search))}
    }
    if(page!="home")SectionTitle(if(page=="records")tr("السجلات","Records") else tr("التقارير","Reports"))
    if(page=="records")OutlinedButton(onClick={calendarOpen=true},modifier=Modifier.fillMaxWidth()){Text(tr("تقويم العمل","Work calendar"))}
    if(page=="home"||page=="records"){
        val loaded=remember(draftRevision,editorGeneration,newRecord,editId,value){runCatching{draftStore.list()}}
        var discardDraft by remember{mutableStateOf<HatchDraft?>(null)}
        if(loaded.isFailure)Text(tr("تعذر قراءة المسودات. لم يتم حذف أي بيانات.","Could not read drafts. No data was deleted."),color=MaterialTheme.colorScheme.error)
        loaded.getOrNull().orEmpty().forEach{draft->key(draft.key){
            val committed=draft.committed(value);val conflict=!committed&&draft.conflicts(value)
            FormGroup(if(committed)tr("مسودة لسجل محفوظ","Draft for saved record") else if(draft.editId==null)tr("مسودة تسجيل غير مكتملة","Unfinished record draft") else tr("مسودة تعديل سجل","Unfinished record edit")){
                Text(listOf(draft.day,draft.hatch.text,draft.customer.text,draft.birds).filter{it.isNotBlank()}.joinToString(" · "),style=MaterialTheme.typography.bodyMedium)
                if(draft.savedAt>0)Text(tr("آخر حفظ تلقائي: ","Last autosave: ")+java.time.Instant.ofEpochMilli(draft.savedAt).atZone(java.time.ZoneId.systemDefault()).format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")),style=MaterialTheme.typography.bodySmall)
                if(conflict)Text(tr("تم تغيير السجل الأصلي أو حذفه؛ لن تستبدله المسودة.","Original record changed or was deleted; the draft cannot overwrite it."),color=MaterialTheme.colorScheme.error)
                if(committed)Text(tr("السجل محفوظ بالفعل؛ يمكن إزالة المسودة بأمان.","The record is already saved; the draft can be removed safely."),style=MaterialTheme.typography.bodySmall)
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)){
                    if(!committed&&!conflict)Button(enabled=!busy,onClick={resumeDraftKey=draft.key;editorGeneration++;if(draft.editId==null){newDateText=runCatching{LocalDate.parse(draft.day).toString()}.getOrDefault(LocalDate.now().toString());newRecord=true}else editId=draft.editId},modifier=Modifier.weight(1f)){Text(tr("استكمال","Resume"))}
                    OutlinedButton(enabled=!busy,onClick={discardDraft=draft},modifier=Modifier.weight(1f)){Text(if(committed)tr("إزالة المسودة","Remove draft") else tr("تجاهل المسودة","Discard draft"))}
                }
            }
        }}
        discardDraft?.let{draft->AlertDialog(onDismissRequest={discardDraft=null},title={Text(tr("حذف المسودة؟","Discard draft?"))},text={Text(tr("لن تتأثر أي سجلات محفوظة.","Saved records will not be affected."))},confirmButton={TextButton(onClick={try{draftStore.clear(draft);draftRevision++;discardDraft=null}catch(e:Exception){error(e.localizedMessage?:"Draft clear failed")}}){Text(tr("حذف المسودة","Discard draft"))}},dismissButton={TextButton(onClick={discardDraft=null}){Text(tr("إلغاء","Cancel"))}})}
    }
    val today=LocalDate.now()
    val periods=buildList<Triple<String,LocalDate,LocalDate>>{
        add(Triple(tr("اليوم","Today"),today,today))
        add(Triple(tr("أمس","Yesterday"),today.minusDays(1),today.minusDays(1)))
        if(page=="reports")add(Triple(tr("الأسبوع","Week"),today.with(java.time.DayOfWeek.MONDAY),today))
        add(Triple(tr("الشهر","Month"),today.withDayOfMonth(1),today))
        if(page=="reports"){
            add(Triple(tr("السنة","Year"),today.withDayOfYear(1),today))
            add(Triple(tr("الكل","All time"),value.records.minOfOrNull{it.day}?:today,value.records.maxOfOrNull{it.day}?:today))
        }
    }
    var customPeriod by rememberSaveable(page){mutableStateOf(false)}
    if(page=="home")Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){SectionTitle(tr("ملخص العمل","Work summary"),Modifier.weight(1f));Text(if(from==to)from else "$from – $to",style=MaterialTheme.typography.labelSmall)}
    val chosen=periods.indexOfFirst{(_,a,b)->from==a.toString()&&to==b.toString()}
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(7.dp)){
        periods.forEachIndexed{i,(label,a,b)->FilterChip(selected=i==chosen&&!customPeriod,onClick={customPeriod=false;from=a.toString();to=b.toString()},label={Text(label)})}
        if(page=="home")FilterChip(selected=customPeriod,onClick={customPeriod=true},label={Text(tr("مخصصة","Custom"))})
    }
    if(page!="home"||customPeriod)Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)){
        DateField(tr("من","From"),from,{from=it},ar,Modifier.weight(1f))
        DateField(tr("إلى","To"),to,{to=it},ar,Modifier.weight(1f))
    }
    if(page=="reports"){
        var previous by remember{mutableStateOf(false)}
        Box{
            TextButton(onClick={previous=true}){Text(tr("الفترات السابقة","Previous periods")+"  ▾")}
            DropdownMenu(expanded=previous,onDismissRequest={previous=false}){
                listOf("day" to tr("أول أمس","Two days ago"),"week" to tr("الأسبوع السابق","Previous week"),"month" to tr("الشهر السابق","Previous month"),"year" to tr("السنة السابقة","Previous year")).forEach{(period,label)->
                    DropdownMenuItem(text={Text(label)},onClick={val range=ReportPeriods.previous(today,period);from=range.first.toString();to=range.second.toString();previous=false})
                }
            }
        }
    }
    if(page=="records"){
        OutlinedTextField(search,{search=it},placeholder={Text(tr("بحث في السجلات","Search records"))},singleLine=true,modifier=Modifier.fillMaxWidth(),shape=RoundedCornerShape(16.dp),leadingIcon={Icon(painterResource(R.drawable.ht_search),null,Modifier.size(21.dp))})
    }
    if(page!="home"){
        val all=tr("الكل","All")
        val selections=listOf(
            Triple(tr("العميل","Customer"),CatalogKind.CUSTOMER,filterCustomer),
            Triple(tr("الصنف","Product"),CatalogKind.PRODUCT,filterProduct),
            Triple(tr("الطريقة","Method"),CatalogKind.METHOD,filterMethod),
            Triple(tr("الهاتش","Hatch"),CatalogKind.HATCH,filterHatch)
        )
        @Composable fun filter(index:Int,modifier:Modifier){
            val (label,k,selected)=selections[index]
            CompactFilter(label,value.items.filter{it.kind==k},selected,all,modifier){id->
                when(k){CatalogKind.CUSTOMER->filterCustomer=id;CatalogKind.PRODUCT->filterProduct=id;CatalogKind.METHOD->filterMethod=id;CatalogKind.HATCH->filterHatch=id}
            }
        }
        BoxWithConstraints(Modifier.fillMaxWidth()){
            if(maxWidth<300.dp||androidx.compose.ui.platform.LocalDensity.current.fontScale>1.3f){
                Column(verticalArrangement=Arrangement.spacedBy(6.dp)){repeat(4){filter(it,Modifier.fillMaxWidth())}}
            }else Column(verticalArrangement=Arrangement.spacedBy(7.dp)){
                Row(horizontalArrangement=Arrangement.spacedBy(7.dp)){filter(0,Modifier.weight(1f));filter(1,Modifier.weight(1f))}
                Row(horizontalArrangement=Arrangement.spacedBy(7.dp)){filter(2,Modifier.weight(1f));filter(3,Modifier.weight(1f))}
            }
        }
        if(listOf(filterCustomer,filterProduct,filterMethod,filterHatch).any{it.isNotBlank()})TextButton(onClick={filterCustomer="";filterProduct="";filterMethod="";filterHatch=""}){Text(tr("مسح الفلاتر","Clear filters"))}
    }
    if(rows==null){Text(tr("تحقق من الفترة","Check date range"),color=MaterialTheme.colorScheme.error);return}
    val totals=value.summarize(rows)
    SummaryTiles(tr("إجمالي الطيور","Birds") to totals.birds.toString(),tr("الهاتشات","Hatches") to totals.hatches.toString(),tr("العملاء","Customers") to totals.customers.toString(),tr("أيام العمل","Working days") to totals.days.toString())
    if(page=="home"){
        Button(onClick={newDateText=today.toString();newRecord=true},modifier=Modifier.fillMaxWidth().heightIn(min=48.dp)){Icon(painterResource(R.drawable.ht_add),null,Modifier.size(22.dp));Spacer(Modifier.width(8.dp));Text(tr("تسجيل هاتش جديد","New hatch"))}
        SectionTitle(tr("إجراءات سريعة","Quick actions"))
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)){
            ActionTile(tr("سجلات اليوم","Today's records"),R.drawable.nav_records,Modifier.weight(1f)){navigate("records")}
            ActionTile(tr("مركز التقارير","Reports center"),R.drawable.nav_reports,Modifier.weight(1f)){navigate("reports")}
        }
        OutlinedButton(onClick={calendarOpen=true},modifier=Modifier.fillMaxWidth()){Text(tr("تقويم العمل","Work calendar"))}
        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){SectionTitle(tr("آخر السجلات","Recent records"),Modifier.weight(1f));TextButton(onClick={navigate("records")}){Text(tr("عرض الكل","View all"))}}
        value.records.sortedWith(compareByDescending<Hatch>{it.day}.thenByDescending{it.number}).take(3).forEach{r->
            Card(onClick={detailId=r.id},modifier=Modifier.fillMaxWidth(),colors=CardDefaults.cardColors(containerColor=MaterialTheme.colorScheme.surface)){
                Row(Modifier.padding(12.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){
                    HatchIconTile(R.drawable.ht_egg)
                    Column(Modifier.weight(1f)){Text(value.hatchName(r));Text(value.items.firstOrNull{it.id==r.customerId}?.name.orEmpty(),style=MaterialTheme.typography.bodySmall)}
                    Column{Text(r.birds.toString()+" "+tr("طائر","birds"));Text(r.day.toString(),style=MaterialTheme.typography.labelSmall)}
                }
            }
        }
        DashboardStorageStatus(ar)
    }
    var showTotals by rememberSaveable(page){mutableStateOf(false)}
    run {
        Card(modifier=Modifier.fillMaxWidth(),colors=CardDefaults.cardColors(containerColor=MaterialTheme.colorScheme.surface)){
            Column(Modifier.padding(12.dp)){
                Row(verticalAlignment=Alignment.CenterVertically){
                    SectionTitle(tr("إجمالي الأصناف","Product totals"),Modifier.weight(1f))
                    TextButton(onClick={showTotals=!showTotals}){Text(if(showTotals)tr("إخفاء","Hide") else tr("عرض","View"))}
                }
                if(showTotals)value.items.filter{it.kind==CatalogKind.PRODUCT}.forEach{item->
                    HatchDivider()
                    Row(Modifier.fillMaxWidth().padding(vertical=8.dp),horizontalArrangement=Arrangement.spacedBy(8.dp),verticalAlignment=Alignment.CenterVertically){
                        Text(item.name,Modifier.weight(1f),style=MaterialTheme.typography.bodyMedium)
                        Text((totals.consumption[item.id]?:BigDecimal.ZERO).toPlainString()+" "+item.unit,fontWeight=FontWeight.SemiBold)
                    }
                }
            }
        }
    }
    if(page=="home"){
        SettingsGroup(tr("الإدارة","Management")){
            SettingsRow(tr("إدارة الهاتشات","Hatch Manager"),R.drawable.ht_egg){activeCatalog=CatalogKind.HATCH}
            HatchDivider()
            SettingsRow(tr("العملاء","Customers"),R.drawable.ht_people){activeCatalog=CatalogKind.CUSTOMER}
            HatchDivider()
            SettingsRow(tr("الأصناف والتحصينات","Products"),R.drawable.ht_box){activeCatalog=CatalogKind.PRODUCT}
            HatchDivider()
            SettingsRow(tr("طرق التحصين","Methods"),R.drawable.ht_layers){activeCatalog=CatalogKind.METHOD}
        }
    }
    if(page=="records"){
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically){
            TextButton(onClick={runCatching{LocalDate.parse(from).minusDays(1)}.getOrNull()?.let{from=it.toString();to=from}}){Text(tr("‹ السابق","‹ Previous"))}
            Text(if(from==to)from else from+" – "+to,Modifier.weight(1f),style=MaterialTheme.typography.labelMedium,textAlign=androidx.compose.ui.text.style.TextAlign.Center)
            TextButton(onClick={runCatching{LocalDate.parse(to).plusDays(1)}.getOrNull()?.let{from=it.toString();to=from}}){Text(tr("التالي ›","Next ›"))}
        }
        SectionTitle(tr("السجلات","Records")+" ("+rows.size+")")
        if(rows.isEmpty()){
            Card(Modifier.fillMaxWidth(),colors=CardDefaults.cardColors(containerColor=MaterialTheme.colorScheme.surface)){
                Column(Modifier.fillMaxWidth().padding(22.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(8.dp)){
                    Icon(painterResource(R.drawable.nav_records),null,Modifier.size(34.dp),tint=MaterialTheme.colorScheme.primary)
                    Text(tr("لا توجد سجلات في هذه الفترة","No records in this period"),style=MaterialTheme.typography.titleSmall)
                    Text(tr("اضغط + لإضافة سجل جديد","Tap + to add a new record"),style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        val names=value.items.associate{it.id to it.name}
        rows.groupBy{it.day}.forEach{(day,group)->
            Text(day.toString()+" · "+tr("طيور","Birds")+": "+value.summarize(group).birds,style=MaterialTheme.typography.labelLarge,color=MaterialTheme.colorScheme.onSurfaceVariant)
            group.forEach{r->
                Card(Modifier.fillMaxWidth(),colors=CardDefaults.cardColors(containerColor=MaterialTheme.colorScheme.surface)){
                    Column(Modifier.padding(12.dp),verticalArrangement=Arrangement.spacedBy(6.dp)){
                        Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)){
                            HatchIconTile(R.drawable.ht_egg)
                            Column(Modifier.weight(1f)){
                                Text(value.hatchName(r),style=MaterialTheme.typography.titleMedium,fontWeight=FontWeight.SemiBold)
                                Text(names[r.customerId]?:r.customerId,style=MaterialTheme.typography.bodyMedium)
                                Text(names[r.methodId]?:r.methodId,style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Column(horizontalAlignment=Alignment.End){Text(r.birds.toString(),style=MaterialTheme.typography.titleLarge,fontWeight=FontWeight.Bold);Text(tr("طيور","Birds"),style=MaterialTheme.typography.labelSmall)}
                        }
                        HatchDivider()
                        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically){
                            TextButton(onClick={detailId=r.id}){Text(tr("التفاصيل","Details"))}
                            TextButton(onClick={attachingId=r.id}){Text(tr("المرفقات","Attachments")+" ("+value.attachments.count{it.recordId==r.id}+")")}
                            var menu by remember(r.id){mutableStateOf(false)}
                            Box{
                                IconButton(onClick={menu=true}){Icon(painterResource(R.drawable.ht_more),tr("المزيد","More"))}
                                DropdownMenu(expanded=menu,onDismissRequest={menu=false}){
                                    DropdownMenuItem(text={Text(tr("تعديل","Edit"))},onClick={menu=false;editId=r.id})
                                    DropdownMenuItem(text={Text(tr("حذف","Delete"))},onClick={menu=false;deleting=r})
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    if(page=="reports"){
        var includeAnalytics by rememberSaveable{mutableStateOf(false)}
        val analyticsRange=AnalyticsRange(LocalDate.parse(from),LocalDate.parse(to))
        val analyticsFilters=AnalyticsFilters(filterCustomer.ifBlank{null},filterProduct.ifBlank{null},filterMethod.ifBlank{null},filterHatch.ifBlank{null})
        var computed by remember(value,analyticsRange,analyticsFilters){mutableStateOf<Result<AnalyticsSnapshot>?>(null)}
        LaunchedEffect(value,analyticsRange,analyticsFilters){computed=withContext(Dispatchers.Default){runCatching{WorkAnalytics.calculate(value,analyticsRange,analyticsFilters)}}}
        val analytics=computed?.getOrNull()
        if(analytics!=null)WorkAnalyticsPanel(analytics,ar,includeAnalytics){includeAnalytics=it}
        else {
            Text(if(computed?.isFailure==true)tr("تعذر حساب الإحصائيات؛ التقارير الحالية متاحة.","Analytics unavailable; existing reports remain available.") else tr("جارٍ حساب الإحصائيات…","Calculating analytics…"),style=MaterialTheme.typography.bodySmall)
            if(includeAnalytics)TextButton(onClick={includeAnalytics=false}){Text(tr("التصدير بدون الإحصائيات","Export without analytics"))}
        }
        val selectedAnalytics=analytics.takeIf{includeAnalytics}
        val canExport=!busy&&(!includeAnalytics||analytics!=null)
        Card(Modifier.fillMaxWidth(),colors=CardDefaults.cardColors(containerColor=MaterialTheme.colorScheme.surface)){Column(Modifier.padding(12.dp)){
            SectionTitle(tr("تخصيص التقرير","Report options"))
            BoxWithConstraints(Modifier.fillMaxWidth()){
                @Composable fun first(){
                    ReportToggle(tr("الملف المهني","Professional identity"),options.identity){options=options.copy(identity=it)}
                    ReportToggle(tr("تقرير تفصيلي","Detailed report"),options.detailed){options=options.copy(detailed=it)}
                    ReportToggle(tr("الملاحظات","Notes"),options.notes){options=options.copy(notes=it)}
                }
                @Composable fun second(){
                    ReportToggle(tr("مراجع المرفقات","Attachment references"),options.attachmentReferences){options=options.copy(attachmentReferences=it)}
                    ReportToggle(tr("شعار الشركة (إن وجد)","Company logo (if set)"),options.companyLogo){options=options.copy(companyLogo=it)}
                    ReportToggle(tr("الصور داخل PDF","Photos in PDF"),options.photos){options=options.copy(photos=it)}
                }
                if(maxWidth>=320.dp&&androidx.compose.ui.platform.LocalDensity.current.fontScale<=1.15f)Row(horizontalArrangement=Arrangement.spacedBy(4.dp)){
                    Column(Modifier.weight(1f)){first()}
                    Column(Modifier.weight(1f)){second()}
                }else Column{first();second()}
            }
        }}
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)){
        Button(enabled=canExport,onClick={busy=true;scope.launch{try{exportBytes=withContext(Dispatchers.Default){Workbook.make(value,rows,true,options,from+" — "+to,ReportMedia.logo(context,value,options),selectedAnalytics)};export.launch("HatchTracker-Report-"+from+"-"+to+".xlsx")}catch(e:Exception){error(e.localizedMessage?:"Export failed")}finally{busy=false}}},modifier=Modifier.weight(1f),shape=RoundedCornerShape(12.dp)){Text(tr("تصدير Excel","Export Excel"))}
        Button(enabled=canExport,onClick={busy=true;scope.launch{try{pdfBytes=withContext(Dispatchers.Default){PdfReport.make(value,rows,from,to,ar,options,context,selectedAnalytics)};pdfPicker.launch("HatchTracker-Report-"+from+"-"+to+".pdf")}catch(e:Exception){error(e.localizedMessage?:"PDF generation failed")}finally{busy=false}}},modifier=Modifier.weight(1f),shape=RoundedCornerShape(12.dp)){Text(tr("تصدير PDF","Export PDF"))}
        }
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)){
        OutlinedButton(enabled=canExport,onClick={busy=true;scope.launch{try{
            val f=withContext(Dispatchers.IO){ReportShare.stage(context,"HatchTracker-Report-"+from+"-"+to+".xlsx",Workbook.make(value,rows,true,options,from+" — "+to,ReportMedia.logo(context,value,options),selectedAnalytics))}
            ReportShare.share(context,f,MasterWorkbook.MIME)
        }catch(e:Exception){error(e.localizedMessage?:"Share failed")}finally{busy=false}}},modifier=Modifier.weight(1f),shape=RoundedCornerShape(12.dp)){Text(tr("مشاركة Excel","Share Excel"))}
        OutlinedButton(enabled=canExport,onClick={busy=true;scope.launch{try{
            val f=withContext(Dispatchers.IO){ReportShare.stage(context,"HatchTracker-Report-"+from+"-"+to+".pdf",PdfReport.make(value,rows,from,to,ar,options,context,selectedAnalytics))}
            ReportShare.share(context,f,"application/pdf")
        }catch(e:Exception){error(e.localizedMessage?:"Share failed")}finally{busy=false}}},modifier=Modifier.weight(1f),shape=RoundedCornerShape(12.dp)){Text(tr("مشاركة PDF","Share PDF"))}
        }
        if(exportMessage.isNotEmpty())Text(exportMessage)
    }
    deleting?.let{r->AlertDialog(onDismissRequest={deleting=null},title={Text(tr("حذف السجل؟","Delete record?"))},text={Text(r.day.toString()+" · "+value.hatchName(r)+" #"+r.number)},confirmButton={TextButton(enabled=!busy,onClick={persist(value.copy(records=value.records.filterNot{it.id==r.id},attachments=value.attachments.filterNot{it.recordId==r.id})){deleting=null}}){Text(tr("حذف","Delete"))}},dismissButton={TextButton(onClick={deleting=null}){Text(tr("إلغاء","Cancel"))}})}
}

@Composable private fun CompactFilter(label:String,items:List<CatalogItem>,selected:String,empty:String,modifier:Modifier,change:(String)->Unit){
    var open by remember{mutableStateOf(false)}
    Box(modifier){
        Card(onClick={open=true},modifier=Modifier.fillMaxWidth(),colors=CardDefaults.cardColors(containerColor=MaterialTheme.colorScheme.surface)){
            Column(Modifier.padding(horizontal=10.dp,vertical=9.dp),verticalArrangement=Arrangement.spacedBy(3.dp)){
                Text(label,style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.onSurfaceVariant,maxLines=1,overflow=TextOverflow.Ellipsis)
                Row(verticalAlignment=Alignment.CenterVertically){
                    Text(items.find{it.id==selected}?.name?:empty,Modifier.weight(1f),maxLines=1,overflow=TextOverflow.Ellipsis,style=MaterialTheme.typography.bodyMedium,fontWeight=FontWeight.SemiBold)
                    Text("▾",color=MaterialTheme.colorScheme.primary)
                }
            }
        }
        DropdownMenu(expanded=open,onDismissRequest={open=false}){
            DropdownMenuItem(text={Text(empty)},onClick={change("");open=false})
            items.forEach{i->DropdownMenuItem(text={Text(i.name)},onClick={change(i.id);open=false})}
        }
    }
}
@Composable private fun SelectItem(label:String,items:List<CatalogItem>,selected:String,change:(String)->Unit,empty:String){
    var open by remember{mutableStateOf(false)}
    Box{OutlinedButton(onClick={open=true},modifier=Modifier.fillMaxWidth()){Text(label+": "+(items.find{it.id==selected}?.name?:empty))}
        DropdownMenu(expanded=open,onDismissRequest={open=false}){
            DropdownMenuItem(text={Text(empty)},onClick={change("");open=false})
            items.forEach{i->DropdownMenuItem(text={Text(i.name)},onClick={change(i.id);open=false})}
        }
    }
}
@Composable private fun CatalogEditor(w:Workspace,k:CatalogKind,ar:Boolean,busy:Boolean,save:(CatalogItem,()->Unit)->Unit,history:(CatalogItem)->Unit,move:(String,Int)->Unit,remove:(String,()->Unit)->Unit){
    fun tr(a:String,b:String)=if(ar)a else b
    var query by rememberSaveable{mutableStateOf("")}
    var editId by rememberSaveable{mutableStateOf<String?>(null)}
    val edit=w.items.firstOrNull{it.id==editId}
    var name by rememberSaveable{mutableStateOf("")}
    var unit by rememberSaveable{mutableStateOf("")}
    var phone by rememberSaveable{mutableStateOf("")}
    var address by rememberSaveable{mutableStateOf("")}
    var notes by rememberSaveable{mutableStateOf("")}
    var form by rememberSaveable{mutableStateOf(false)}
    var archive by remember{mutableStateOf<CatalogItem?>(null)}
    var deleteItem by remember{mutableStateOf<CatalogItem?>(null)}
    val items=w.items.filter{it.kind==k}
    fun clear(){editId=null;name="";unit="";phone="";address="";notes=""}
    PageHeading(kindLabel(k,ar),tr("إدارة البيانات المستخدمة في التسجيل","Manage your recording directory"))
    Button(enabled=!busy,onClick={clear();form=true},modifier=Modifier.fillMaxWidth(),shape=RoundedCornerShape(12.dp)){
        Icon(painterResource(R.drawable.ht_add),null,Modifier.size(20.dp));Spacer(Modifier.width(8.dp));Text(tr("إضافة جديد","Add new"))
    }
    if(form){
        AlertDialog(onDismissRequest={if(!busy)form=false},title={Text(if(edit==null)tr("إضافة جديد","Add new") else tr("تعديل","Edit"))},text={
            Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)){
                OutlinedTextField(name,{name=it},label={Text(tr("الاسم","Name"))},modifier=Modifier.fillMaxWidth(),singleLine=true)
                if(k==CatalogKind.PRODUCT)OutlinedTextField(unit,{unit=it},label={Text(tr("الوحدة","Unit"))},modifier=Modifier.fillMaxWidth(),singleLine=true)
                if(k==CatalogKind.CUSTOMER){
                    OutlinedTextField(phone,{phone=it},label={Text(tr("الهاتف","Phone"))},modifier=Modifier.fillMaxWidth(),keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Phone))
                    OutlinedTextField(address,{address=it},label={Text(tr("العنوان","Address"))},modifier=Modifier.fillMaxWidth())
                    OutlinedTextField(notes,{notes=it},label={Text(tr("ملاحظات","Notes"))},modifier=Modifier.fillMaxWidth())
                }
            }
        },confirmButton={TextButton(enabled=!busy&&name.isNotBlank(),onClick={save(CatalogItem(edit?.id?:Workspace.newId(),k,name,unit,edit?.archived?:false,phone,address,notes,edit?.pinned?:false)){clear();form=false}}){Text(tr("حفظ","Save"))}},
            dismissButton={TextButton(enabled=!busy,onClick={form=false}){Text(tr("إلغاء","Cancel"))}})
    }
    OutlinedTextField(query,{query=it},placeholder={Text(tr("بحث","Search"))},modifier=Modifier.fillMaxWidth(),singleLine=true,shape=RoundedCornerShape(16.dp),leadingIcon={Icon(painterResource(R.drawable.ht_search),null,Modifier.size(20.dp))})
    val visible=if(query.isBlank())items else CatalogSearch.matches(items,query)
    SectionTitle(tr("القائمة","Directory")+" ("+visible.size+")")
    if(visible.isEmpty())FormGroup(tr("لا توجد عناصر","No items")){Text(tr("اضغط إضافة جديد للبدء.","Tap Add new to get started."),style=MaterialTheme.typography.bodySmall)}
    visible.forEach{i->key(i.id){
        Card(Modifier.fillMaxWidth(),colors=CardDefaults.cardColors(containerColor=MaterialTheme.colorScheme.surface)){
            Column(Modifier.padding(12.dp),verticalArrangement=Arrangement.spacedBy(4.dp)){
                Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)){
                    HatchIconTile(when(k){CatalogKind.CUSTOMER->R.drawable.ht_people;CatalogKind.PRODUCT->R.drawable.ht_box;CatalogKind.METHOD->R.drawable.ht_layers;CatalogKind.HATCH->R.drawable.ht_egg})
                    Column(Modifier.weight(1f)){
                        Text(i.name,style=MaterialTheme.typography.titleMedium)
                        if(i.pinned)Text(tr("مثبت","Pinned"),style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.primary)
                        if(i.unit.isNotBlank())Text(i.unit,style=MaterialTheme.typography.bodySmall)
                        if(i.archived)Text(tr("مؤرشف","Archived"),style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    var menu by remember{mutableStateOf(false)}
                    Box{
                        IconButton(enabled=!busy,onClick={menu=true}){Icon(painterResource(R.drawable.ht_more),tr("المزيد","More"))}
                        DropdownMenu(expanded=menu,onDismissRequest={menu=false}){
                            DropdownMenuItem(text={Text(tr("تعديل","Edit"))},onClick={menu=false;editId=i.id;name=i.name;unit=i.unit;phone=i.phone;address=i.address;notes=i.notes;form=true})
                            DropdownMenuItem(text={Text(if(i.archived)tr("استعادة","Restore") else tr("أرشفة","Archive"))},onClick={menu=false;archive=i})
                            if(k!=CatalogKind.PRODUCT&&!i.archived)DropdownMenuItem(text={Text(if(i.pinned)tr("إلغاء التثبيت","Unpin") else tr("تثبيت","Pin"))},onClick={menu=false;save(i.copy(pinned=!i.pinned)){} })
                            if(k!=CatalogKind.PRODUCT&&!w.isReferenced(i.id))DropdownMenuItem(text={Text(tr("حذف نهائي","Delete permanently"))},onClick={menu=false;deleteItem=i})
                            if(query.isBlank()){
                                DropdownMenuItem(text={Text(tr("تحريك لأعلى","Move up"))},onClick={menu=false;move(i.id,-1)})
                                DropdownMenuItem(text={Text(tr("تحريك لأسفل","Move down"))},onClick={menu=false;move(i.id,1)})
                            }
                        }
                    }
                }
                if(k==CatalogKind.CUSTOMER||k==CatalogKind.HATCH)TextButton(onClick={history(i)}){Text(if(k==CatalogKind.HATCH)tr("سجل الهاتش","Hatch history") else tr("سجل العميل","Customer history"))}
            }
        }
    }}
    deleteItem?.let{i->AlertDialog(onDismissRequest={deleteItem=null},title={Text(tr("حذف نهائي؟","Delete permanently?"))},text={Text(i.name)},confirmButton={TextButton(enabled=!busy,onClick={remove(i.id){deleteItem=null}}){Text(tr("حذف","Delete"))}},dismissButton={TextButton(onClick={deleteItem=null}){Text(tr("إلغاء","Cancel"))}})}
    archive?.let{i->AlertDialog(onDismissRequest={archive=null},title={Text(if(i.archived)tr("استعادة العنصر؟","Restore item?") else tr("أرشفة العنصر؟","Archive item?"))},text={Text(i.name+" — "+tr("السجلات السابقة محفوظة.","Existing records are retained."))},confirmButton={TextButton(enabled=!busy,onClick={save(i.copy(archived=!i.archived)){archive=null}}){Text(tr("تأكيد","Confirm"))}},dismissButton={TextButton(onClick={archive=null}){Text(tr("إلغاء","Cancel"))}})}
}
@OptIn(ExperimentalFoundationApi::class)
@Composable private fun HatchEditor(w:Workspace,old:Hatch?,start:LocalDate,ar:Boolean,busy:Boolean,drafts:HatchDraftStore,resumeImmediately:Boolean,save:(Hatch,HatchDraft,Boolean,Boolean)->Unit,cancel:()->Unit,error:(String)->Unit,addItem:(CatalogItem,(String)->Unit)->Unit){
    fun tr(a:String,b:String)=if(ar)a else b
    val initial=remember(old?.id,start){HatchDraft.start(w,old,start)}
    val loaded=remember(initial.key){runCatching{drafts.read(initial.key)}}
    if(loaded.isFailure){
        PageHeading(tr("تعذر فتح المسودة","Could not open draft"),tr("لم يتم حذف أي بيانات. ارجع وحاول مرة أخرى.","No data was deleted. Go back and retry."))
        BackHandler{cancel()}
        TextButton(onClick=cancel){Text(tr("رجوع","Back"))}
        return
    }
    var form by remember(initial.key){mutableStateOf(loaded.getOrNull()?:initial)}
    var offer by remember(initial.key){mutableStateOf(loaded.getOrNull()!=null&&!resumeImmediately)}
    var persisted by remember(initial.key){mutableStateOf(loaded.getOrNull()!=null)}
    var draftError by remember{mutableStateOf(false)}
    var discard by remember{mutableStateOf(false)}
    var submitted by remember{mutableStateOf(false)}
    fun change(next:HatchDraft){
        if(next==form)return
        val updated=next.copy(submittedFingerprint=null)
        form=updated
        try{form=drafts.save(updated);persisted=true;draftError=false}catch(_:Exception){draftError=true}
    }
    fun removeDraft():Boolean=try{
        drafts.clear(form);persisted=false;draftError=false;true
    }catch(_:Exception){draftError=true;false}
    val committed=form.committed(w)
    val conflict=!committed&&form.conflicts(w)
    if(offer||committed||conflict){
        PageHeading(tr("مسودة محفوظة","Saved draft"),tr("يمكنك استكمال بياناتك أو تجاهل المسودة دون تغيير السجلات.","Resume your work or discard the draft without changing records."))
        FormGroup(tr("بيانات المسودة","Draft details")){
            Text(listOf(form.day,form.hatch.text,form.customer.text,form.birds).filter{it.isNotBlank()}.joinToString(" · "))
            if(committed)Text(tr("السجل محفوظ بالفعل؛ لن يتم تسجيله مرة أخرى.","The record is already saved; it will not be duplicated."))
            if(conflict)Text(tr("السجل الأصلي تغير أو حُذف. لا يمكن استبداله بهذه المسودة.","The original record changed or was deleted. This draft cannot overwrite it."),color=MaterialTheme.colorScheme.error)
        }
        if(!committed&&!conflict)Button(enabled=!busy,onClick={offer=false},modifier=Modifier.fillMaxWidth()){Text(tr("استكمال التسجيل","Resume draft"))}
        OutlinedButton(enabled=!busy,onClick={discard=true},modifier=Modifier.fillMaxWidth()){Text(if(committed)tr("إزالة المسودة","Remove saved draft") else tr("تجاهل المسودة","Discard draft"))}
        TextButton(enabled=!busy,onClick=cancel){Text(tr("رجوع","Back"))}
        BackHandler{if(!busy)cancel()}
        if(draftError)Text(tr("تعذر حفظ أو حذف المسودة. حاول مرة أخرى.","Could not save or clear the draft. Try again."),color=MaterialTheme.colorScheme.error)
        if(discard)AlertDialog(onDismissRequest={discard=false},title={Text(tr("حذف المسودة؟","Discard draft?"))},text={Text(tr("لن تتأثر السجلات المحفوظة.","Saved records will not be affected."))},
            confirmButton={TextButton(onClick={if(removeDraft()){discard=false;if(conflict||committed&&old!=null)cancel() else {form=HatchDraft.start(w,old,start);offer=false;submitted=false}}}){Text(tr("حذف","Discard"))}},
            dismissButton={TextButton(onClick={discard=false}){Text(tr("إلغاء","Cancel"))}})
        return
    }
    val day=form.day
    val number=form.number(w,old)
    val hatch=form.hatch.id
    val customer=form.customer.id
    val method=form.method.id
    val birds=form.birds
    val notes=form.notes
    val amounts=form.amounts
    fun validation():Map<String,String>{
        val errors=HatchInputValidation.errors(w,old,day,number,customer,birds,method,amounts,ar,hatch).toMutableMap()
        if(!CustomerFeedback.allowedMethod(w,method,old))errors["method"]=tr("اختر نوع الحقن: يدوي أو مكن","Choose manual or machine injection")
        return errors
    }
    val issues=if(submitted) validation() else emptyMap()
    val requests=remember(w.items){(listOf("day","number","hatch","customer","birds","method")+w.items.map{"product:"+it.id}).associateWith{BringIntoViewRequester()}}
    var attempt by remember{mutableIntStateOf(0)}
    LaunchedEffect(attempt){if(attempt>0)issues.keys.firstOrNull()?.let{requests[it]?.bringIntoView()}}
    @Composable fun issue(key:String){issues[key]?.let{Text(it,Modifier.bringIntoViewRequester(requireNotNull(requests[key])),color=MaterialTheme.colorScheme.error,style=MaterialTheme.typography.bodySmall)}}
    fun keepAndExit(){
        if(busy)return
        if(draftError){try{form=drafts.save(form);persisted=true;draftError=false}catch(_:Exception){return}}
        cancel()
    }
    BackHandler{keepAndExit()}
    PageHeading(if(old==null)tr("تسجيل Hatch جديد","New hatch") else tr("تعديل Hatch","Edit hatch"),tr("أدخل بيانات التحصين والكميات المستخدمة","Enter vaccination details and quantities"))
    if(persisted&&!draftError)Text(tr("تم حفظ المسودة تلقائيًا على هذا الهاتف","Draft autosaved on this device"),style=MaterialTheme.typography.labelMedium,color=MaterialTheme.colorScheme.primary)
    if(draftError)Text(tr("تعذر حفظ المسودة تلقائيًا؛ لا تغلق التطبيق قبل إعادة المحاولة.","Autosave failed; do not close the app before retrying."),color=MaterialTheme.colorScheme.error)
    FormGroup(tr("بيانات العملية","Hatch details")){
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp),verticalAlignment=Alignment.CenterVertically){
            DateField(tr("التاريخ","Day"),day,{change(form.copy(day=it))},ar,Modifier.weight(1f),enabled=!busy)
            Column(Modifier.weight(1f)){Text(tr("رقم العملية التلقائي","Automatic operation no."),style=MaterialTheme.typography.labelSmall);Text("#"+number,style=MaterialTheme.typography.titleMedium);issue("number")}
        }
        issue("day")
        SmartCatalogField(tr("اسم الهاتش *","Hatch name *"),w,CatalogKind.HATCH,form.hatch,{change(form.copy(hatch=it))},ar,busy,addItem)
        issue("hatch")
        SmartCatalogField(tr("العميل *","Customer *"),w,CatalogKind.CUSTOMER,form.customer,{change(form.copy(customer=it))},ar,busy,addItem)
        issue("customer")
        OutlinedTextField(birds,{change(form.copy(birds=it))},label={Text(tr("عدد الطيور *","Flock Size *"))},enabled=!busy,keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Number),modifier=Modifier.fillMaxWidth(),singleLine=true,isError=issues.containsKey("birds"),supportingText=if(issues.containsKey("birds")) {{issue("birds")}} else null)
        Text(tr("نوع الحقن *","Injection type *"),style=MaterialTheme.typography.labelLarge)
        val selectedMethod=CustomerFeedback.method(w,method)
        val selectedInjection=selectedMethod?.let{CustomerFeedback.injection(it.name)}
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)){
            CustomerFeedback.Injection.entries.forEach{type->
                val selected=selectedInjection==type
                val select:()->Unit={
                    val item=CustomerFeedback.findMethod(w,type)
                    if(item!=null&&!item.archived)change(form.copy(method=DraftChoice(item.id,item.name)))
                    else {
                        val choice=item?.copy(archived=false)?:CatalogItem(Workspace.newId(),CatalogKind.METHOD,type.ar)
                        addItem(choice){id->change(form.copy(method=DraftChoice(id,choice.name)))}
                    }
                }
                if(selected)Button(onClick=select,enabled=!busy,modifier=Modifier.weight(1f).heightIn(min=48.dp)){Text(if(ar)type.ar else type.en)}
                else OutlinedButton(onClick=select,enabled=!busy,modifier=Modifier.weight(1f).heightIn(min=48.dp)){Text(if(ar)type.ar else type.en)}
            }
        }
        if(selectedMethod!=null&&selectedInjection==null)Text(tr("الطريقة السابقة: ","Previous method: ")+selectedMethod.name,style=MaterialTheme.typography.bodySmall)
        issue("method")
    }
    FormGroup(tr("الأصناف المستخدمة","Product consumption")){
        Text(tr("أدخل الكميات المستخدمة فقط؛ اترك غير المستخدم فارغًا.","Enter only used quantities; leave unused products blank."),style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
        w.items.filter{CustomerFeedback.visibleProduct(it,amounts)}.forEachIndexed{index,i->
            if(index>0)HatchDivider()
            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)){
                Column(Modifier.weight(1f)){
                    Text(i.name,style=MaterialTheme.typography.bodyMedium,fontWeight=FontWeight.Medium)
                    if(i.unit.isNotBlank())Text(i.unit,style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                }
                OutlinedTextField(amounts[i.id].orEmpty(),{if(CustomerFeedback.quantityInput(it))change(form.copy(amounts=form.amounts+(i.id to it)))},enabled=!busy,placeholder={Text("0")},label={Text(tr("الكمية","Qty"))},keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Decimal),modifier=Modifier.widthIn(min=88.dp,max=112.dp),singleLine=true,isError=issues.containsKey("product:"+i.id))
            }
            issue("product:"+i.id)
        }
        HatchDivider()
        Text(tr("إجمالي الكميات المستخدمة","Total quantities used"),style=MaterialTheme.typography.titleMedium)
        val entered=amounts.filterValues{it.isNotBlank()}
        val parsed=entered.mapValues{HatchInputValidation.quantity(it.value)}
        if(parsed.values.any{it==null}||parsed.keys.any{id->w.items.none{it.kind==CatalogKind.PRODUCT&&it.id==id}}){
            Text(tr("أكمل الكميات الصحيحة لحساب الإجمالي","Complete valid quantities to calculate the total"),color=MaterialTheme.colorScheme.onSurfaceVariant)
        }else{
            val totals=CustomerFeedback.totals(w.items,parsed.mapValues{requireNotNull(it.value)})
            if(totals.isEmpty())Text("0",style=MaterialTheme.typography.headlineSmall,color=MaterialTheme.colorScheme.primary)
            else totals.forEach{(unit,total)->
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically){
                    Text(unit.ifBlank{tr("الوحدة غير محددة","Unit unspecified")},style=MaterialTheme.typography.bodySmall)
                    Text(total.stripTrailingZeros().toPlainString(),style=MaterialTheme.typography.headlineSmall,color=MaterialTheme.colorScheme.primary)
                }
            }
        }
        val unavailable=amounts.filter{(id,v)->v.isNotBlank()&&w.items.none{it.id==id&&it.kind==CatalogKind.PRODUCT}}
        unavailable.forEach{(id,v)->
            Text(tr("صنف غير متاح في المسودة: ","Unavailable product in draft: ")+id+" — "+v,color=MaterialTheme.colorScheme.error)
            TextButton(enabled=!busy,onClick={change(form.copy(amounts=form.amounts-id))}){Text(tr("إزالة هذه الكمية","Remove this quantity"))}
        }
    }
    FormGroup(tr("ملاحظات اختيارية","Optional notes")){
        OutlinedTextField(notes,{change(form.copy(notes=it))},enabled=!busy,placeholder={Text(tr("ملاحظات","Notes"))},modifier=Modifier.fillMaxWidth(),minLines=2)
    }
    fun submit(next:Boolean,attach:Boolean=false){
        if(busy)return
        submitted=true
        val errors=validation()
        if(errors.isNotEmpty()){attempt++;return}
        try{
            val r=Hatch(form.recordId,LocalDate.parse(day),HatchInputValidation.normalized(number).toInt(),customer,HatchInputValidation.normalized(birds).toLong(),method,amounts.filterValues{it.isNotBlank()}.mapValues{HatchInputValidation.quantity(it.value)!!},notes,hatch)
            val pending=drafts.save(form.copy(submittedFingerprint=HatchDraft.fingerprint(r)))
            form=pending;persisted=true;draftError=false
            save(r,pending,next,attach)
        }catch(_:Exception){error(tr("تعذر حفظ العملية أو المسودة. بياناتك الحالية باقية.","Could not save the record or draft. Your current entries are retained."))}
    }
    Button(enabled=!busy,onClick={submit(false)},modifier=Modifier.fillMaxWidth().heightIn(min=52.dp),shape=RoundedCornerShape(14.dp)){Text(tr("حفظ","Save Hatch"))}
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)){
        OutlinedButton(enabled=!busy,onClick={submit(true)},modifier=Modifier.weight(1f),shape=RoundedCornerShape(12.dp)){Text(tr("حفظ وإضافة التالي","Save & add next"))}
        OutlinedButton(enabled=!busy,onClick={submit(false,true)},modifier=Modifier.weight(1f),shape=RoundedCornerShape(12.dp)){Text(tr("حفظ وإضافة مرفقات","Save & attach"))}
    }
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){
        TextButton(enabled=!busy,onClick={keepAndExit()}){Text(if(persisted||draftError)tr("خروج وحفظ المسودة","Exit & keep draft") else tr("إلغاء","Cancel"))}
        if(persisted||draftError)TextButton(enabled=!busy,onClick={discard=true}){Text(tr("تجاهل المسودة","Discard draft"),color=MaterialTheme.colorScheme.error)}
    }
    if(discard)AlertDialog(onDismissRequest={discard=false},title={Text(tr("حذف المسودة؟","Discard draft?"))},
        text={Text(tr("سيتم حذف المدخلات غير المحفوظة فقط. السجلات السابقة باقية.","Only unsaved entries will be removed. Saved records are retained."))},
        confirmButton={TextButton(onClick={if(removeDraft()){discard=false;cancel()}}){Text(tr("تجاهل","Discard"))}},
        dismissButton={TextButton(onClick={discard=false}){Text(tr("متابعة التحرير","Continue editing"))}})
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable private fun DateField(label:String,value:String,change:(String)->Unit,ar:Boolean,modifier:Modifier=Modifier.fillMaxWidth(),enabled:Boolean=true){
    var open by remember{mutableStateOf(false)}
    OutlinedButton(enabled=enabled,onClick={open=true},modifier=modifier,shape=RoundedCornerShape(12.dp),contentPadding=PaddingValues(horizontal=8.dp,vertical=8.dp)){Column(horizontalAlignment=Alignment.CenterHorizontally){Text(label,style=MaterialTheme.typography.labelSmall);Text(value,style=MaterialTheme.typography.labelMedium,maxLines=1)}}
    if(open){
        val d=runCatching{LocalDate.parse(value)}.getOrDefault(LocalDate.now())
        val state=rememberDatePickerState(initialSelectedDateMillis=d.atStartOfDay(java.time.ZoneOffset.UTC).toInstant().toEpochMilli())
        DatePickerDialog(onDismissRequest={open=false},confirmButton={TextButton(enabled=enabled&&state.selectedDateMillis!=null,onClick={
            state.selectedDateMillis?.let{change(java.time.Instant.ofEpochMilli(it).atOffset(java.time.ZoneOffset.UTC).toLocalDate().toString())};open=false
        }){Text(if(ar)"تأكيد" else "Confirm")}},dismissButton={TextButton(onClick={open=false}){Text(if(ar)"إلغاء" else "Cancel")}}){DatePicker(state=state)}
    }
}
@Composable private fun QuickAdd(label:String,kind:CatalogKind,busy:Boolean,ar:Boolean,add:(CatalogItem,(String)->Unit)->Unit,selected:(String)->Unit){
    var open by remember{mutableStateOf(false)}
    var name by remember{mutableStateOf("")}
    TextButton(enabled=!busy,onClick={name="";open=true}){Text("+ "+label)}
    if(open)AlertDialog(onDismissRequest={if(!busy)open=false},title={Text(label)},text={
        OutlinedTextField(name,{name=it},label={Text(if(ar)"الاسم" else "Name")},singleLine=true)
    },confirmButton={TextButton(enabled=!busy&&name.isNotBlank(),onClick={
        add(CatalogItem(Workspace.newId(),kind,name.trim())){id->selected(id);open=false}
    }){Text(if(ar)"حفظ" else "Save")}},dismissButton={TextButton(enabled=!busy,onClick={open=false}){Text(if(ar)"إلغاء" else "Cancel")}})
}

@Composable private fun ReportToggle(label:String,checked:Boolean,change:(Boolean)->Unit){Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){Checkbox(checked=checked,onCheckedChange=change);Text(label,style=MaterialTheme.typography.bodySmall,modifier=Modifier.weight(1f))}}
