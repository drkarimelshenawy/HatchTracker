package com.hatchtracker.app
import android.content.Context
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.Alignment
object ReportPreferences{
    private fun prefs(c:Context)=c.getSharedPreferences("report-preferences",Context.MODE_PRIVATE)
    fun read(c:Context)=prefs(c).let{ReportOptions(it.getBoolean("identity",true),it.getBoolean("notes",true),it.getBoolean("detail",true),it.getBoolean("refs",false),it.getBoolean("logo",true),it.getBoolean("photos",false))}
    fun save(c:Context,o:ReportOptions)=prefs(c).edit().putBoolean("identity",o.identity).putBoolean("notes",o.notes).putBoolean("detail",o.detailed).putBoolean("refs",o.attachmentReferences).putBoolean("logo",o.companyLogo).putBoolean("photos",o.photos).commit()
}
@Composable fun ReportPreferencesPanel(ar:Boolean){
    val c=LocalContext.current
    var o by remember{mutableStateOf(ReportPreferences.read(c))}
    var failed by remember{mutableStateOf(false)}
    fun set(v:ReportOptions){if(ReportPreferences.save(c,v)){o=v;failed=false}else failed=true}
    fun tr(a:String,b:String)=if(ar)a else b
    Text(tr("تفضيلات التقارير الافتراضية","Default report options"),style=MaterialTheme.typography.titleMedium)
    val items=listOf(
        Triple(tr("الملف المهني","Professional identity"),o.identity,{v:Boolean->set(o.copy(identity=v))}),
        Triple(tr("التقرير التفصيلي","Detailed report"),o.detailed,{v:Boolean->set(o.copy(detailed=v))}),
        Triple(tr("الملاحظات","Notes"),o.notes,{v:Boolean->set(o.copy(notes=v))}),
        Triple(tr("مراجع المرفقات","Attachment references"),o.attachmentReferences,{v:Boolean->set(o.copy(attachmentReferences=v))}),
        Triple(tr("شعار الشركة","Company logo"),o.companyLogo,{v:Boolean->set(o.copy(companyLogo=v))}),
        Triple(tr("الصور في PDF","Photos in PDF"),o.photos,{v:Boolean->set(o.copy(photos=v))}))
    items.forEach{(label,checked,change)->Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){Text(label,Modifier.weight(1f));Switch(checked,change)}}
    if(failed)Text(tr("تعذر حفظ التفضيلات","Could not save preferences"),color=MaterialTheme.colorScheme.error)
}
