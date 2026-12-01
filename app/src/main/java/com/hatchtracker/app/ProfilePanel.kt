package com.hatchtracker.app
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable fun ProfilePanel(store:WorkspaceStore,ar:Boolean,error:(String)->Unit){
    fun tr(a:String,b:String)=if(ar)a else b
    var original by remember{mutableStateOf<Workspace?>(null)}
    var draft by remember{mutableStateOf(ProfessionalProfile())}
    var saving by remember{mutableStateOf(false)}
    var saved by remember{mutableStateOf(false)}
    val scope=rememberCoroutineScope()
    LaunchedEffect(store){try{val w=withContext(Dispatchers.IO){store.read()};original=w;draft=w.profile}catch(e:Exception){error(e.localizedMessage?:"Read failed")}}
    Text(tr("الملف التعريفي المهني","Professional profile"),style=MaterialTheme.typography.headlineSmall)
    if(original==null){Text(tr("لم يتم تحميل الملف","Profile not loaded"));return}
    OutlinedTextField(draft.engineer,{draft=draft.copy(engineer=it);saved=false},label={Text(tr("اسم المهندس","Engineer name"))},modifier=Modifier.fillMaxWidth())
    OutlinedTextField(draft.job,{draft=draft.copy(job=it);saved=false},label={Text(tr("المسمى الوظيفي","Job title"))},modifier=Modifier.fillMaxWidth())
    OutlinedTextField(draft.company,{draft=draft.copy(company=it);saved=false},label={Text(tr("الشركة","Company"))},modifier=Modifier.fillMaxWidth())
    OutlinedTextField(draft.phone,{draft=draft.copy(phone=it);saved=false},label={Text(tr("الهاتف","Phone"))},modifier=Modifier.fillMaxWidth())
    OutlinedTextField(draft.email,{draft=draft.copy(email=it);saved=false},label={Text(tr("البريد الإلكتروني","Email"))},modifier=Modifier.fillMaxWidth())
    OutlinedTextField(draft.address,{draft=draft.copy(address=it);saved=false},label={Text(tr("العنوان","Address"))},modifier=Modifier.fillMaxWidth())
    Button(enabled=!saving,onClick={val old=original!!;val updated=old.copy(profile=draft);saving=true;scope.launch{try{withContext(Dispatchers.IO){store.replace(old,updated)};original=updated;saved=true}catch(e:Exception){error(e.localizedMessage?:"Save failed")}finally{saving=false}}},modifier=Modifier.fillMaxWidth()){Text(tr("حفظ","Save"))}
    if(saved)Text(tr("تم الحفظ محليًا","Saved locally"))
}
