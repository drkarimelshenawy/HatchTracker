package com.hatchtracker.app
import android.content.Context
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.Alignment
import kotlinx.coroutines.launch
object ReportPreferences{
    private fun prefs(c:Context)=c.getSharedPreferences("report-preferences",Context.MODE_PRIVATE)
    fun read(c:Context)=prefs(c).let{ReportOptions(it.getBoolean("identity",true),it.getBoolean("notes",true),it.getBoolean("detail",true),it.getBoolean("refs",false),it.getBoolean("logo",true),it.getBoolean("photos",false))}
    fun save(c:Context,o:ReportOptions)=prefs(c).edit().putBoolean("identity",o.identity).putBoolean("notes",o.notes).putBoolean("detail",o.detailed).putBoolean("refs",o.attachmentReferences).putBoolean("logo",o.companyLogo).putBoolean("photos",o.photos).commit()
}
@Composable fun ReportPreferencesPanel(ar:Boolean){
    val c=LocalContext.current
    val store=remember{WorkspaceStore(c)}
    val scope=rememberCoroutineScope()
    var o by remember{mutableStateOf(ReportPreferences.read(c))}
    var loaded by remember{mutableStateOf(false)}
    var saving by remember{mutableStateOf(false)}
    var failed by remember{mutableStateOf(false)}
    LaunchedEffect(Unit){try{o=kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO){store.read().reportDefaults?:ReportPreferences.read(c)};loaded=true}catch(e:Exception){failed=true}}
    fun set(v:ReportOptions){
        if(!loaded||saving)return
        saving=true
        scope.launch{try{
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO){val old=store.read();store.replace(old,old.copy(reportDefaults=v))}
            o=v;failed=false
        }catch(e:Exception){failed=true}finally{saving=false}}
    }
    fun tr(a:String,b:String)=if(ar)a else b
    FormGroup(tr("تفضيلات التقارير الافتراضية","Default report options")){
    val items=listOf(
        Triple(tr("الملف المهني","Professional identity"),o.identity,{v:Boolean->set(o.copy(identity=v))}),
        Triple(tr("التقرير التفصيلي","Detailed report"),o.detailed,{v:Boolean->set(o.copy(detailed=v))}),
        Triple(tr("الملاحظات","Notes"),o.notes,{v:Boolean->set(o.copy(notes=v))}),
        Triple(tr("مراجع المرفقات","Attachment references"),o.attachmentReferences,{v:Boolean->set(o.copy(attachmentReferences=v))}),
        Triple(tr("شعار الشركة","Company logo"),o.companyLogo,{v:Boolean->set(o.copy(companyLogo=v))}),
        Triple(tr("الصور في PDF","Photos in PDF"),o.photos,{v:Boolean->set(o.copy(photos=v))}))
    items.forEachIndexed{index,(label,checked,change)->if(index>0)HatchDivider();Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){Text(label,Modifier.weight(1f));Switch(checked,change,enabled=loaded&&!saving)}}
    if(failed)Text(tr("تعذر حفظ التفضيلات","Could not save preferences"),color=MaterialTheme.colorScheme.error)
    }
}
