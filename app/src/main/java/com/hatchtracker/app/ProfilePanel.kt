package com.hatchtracker.app
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import android.graphics.BitmapFactory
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
    val ctx=LocalContext.current
    val media=remember{ProfileMedia(ctx)}
    var selecting by androidx.compose.runtime.saveable.rememberSaveable{mutableStateOf("logo")}
    val picker=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){uri->
        if(uri!=null){val target=selecting;saving=true;scope.launch{try{val id=withContext(Dispatchers.IO){media.stage(uri)};draft=if(target=="logo")draft.copy(companyLogo=id) else draft.copy(profilePhoto=id);saved=false}catch(e:Exception){error(e.localizedMessage?:"Image selection failed")}finally{saving=false}}}
    }
    LaunchedEffect(store){try{val w=withContext(Dispatchers.IO){store.read()};original=w;val account=GoogleAccountSession.current(ctx);draft=if(account==null)w.profile else w.profile.copy(engineer=w.profile.engineer.ifBlank{account.name},email=w.profile.email.ifBlank{account.email})}catch(e:Exception){error(e.localizedMessage?:"Read failed")}}
    PageHeading(tr("الملف التعريفي المهني","Professional profile"),tr("هوية اختيارية لعرضها في التقارير","Optional identity for your reports"))
    if(original==null){Text(tr("لم يتم تحميل الملف","Profile not loaded"));return}
    if(GoogleAccountSession.current(ctx)!=null)Text(tr("تم اقتراح البيانات الفارغة من حساب Google. راجع الاسم قبل الحفظ؛ لن تُستبدل بياناتك المحفوظة تلقائيًا.","Blank fields are suggested from Google. Review the name before saving; existing saved details are never replaced automatically."),style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
    FormGroup(tr("البيانات المهنية","Professional details")){
    OutlinedTextField(draft.engineer,{draft=draft.copy(engineer=it);saved=false},label={Text(tr("اسم المهندس","Engineer name"))},prefix={Text(tr("م. ","Eng. "))},modifier=Modifier.fillMaxWidth())
    OutlinedTextField(draft.job,{draft=draft.copy(job=it);saved=false},label={Text(tr("المسمى الوظيفي","Job title"))},modifier=Modifier.fillMaxWidth())
    OutlinedTextField(draft.company,{draft=draft.copy(company=it);saved=false},label={Text(tr("الشركة","Company"))},modifier=Modifier.fillMaxWidth())
    }
    FormGroup(tr("بيانات التواصل","Contact details")){
    OutlinedTextField(draft.phone,{draft=draft.copy(phone=it);saved=false},label={Text(tr("الهاتف","Phone"))},modifier=Modifier.fillMaxWidth())
    OutlinedTextField(draft.email,{draft=draft.copy(email=it);saved=false},label={Text(tr("البريد الإلكتروني","Email"))},modifier=Modifier.fillMaxWidth())
    OutlinedTextField(draft.address,{draft=draft.copy(address=it);saved=false},label={Text(tr("العنوان","Address"))},modifier=Modifier.fillMaxWidth())
    }
    FormGroup(tr("شعار الشركة","Company logo")){
    ProfileImage(draft.companyLogo,media,tr("شعار الشركة","Company logo"))
    OutlinedButton(enabled=!saving,onClick={selecting="logo";picker.launch(arrayOf("image/*"))},modifier=Modifier.fillMaxWidth()){Text(tr("اختيار شعار الشركة","Choose company logo"))}
    if(draft.companyLogo.isNotBlank())TextButton(enabled=!saving,onClick={draft=draft.copy(companyLogo="");saved=false}){Text(tr("إزالة الشعار","Remove logo"))}
    }
    FormGroup(tr("الصورة الشخصية","Profile photo")){
    ProfileImage(draft.profilePhoto,media,tr("الصورة الشخصية","Profile photo"))
    OutlinedButton(enabled=!saving,onClick={selecting="photo";picker.launch(arrayOf("image/*"))},modifier=Modifier.fillMaxWidth()){Text(tr("اختيار الصورة الشخصية","Choose profile photo"))}
    if(draft.profilePhoto.isNotBlank())TextButton(enabled=!saving,onClick={draft=draft.copy(profilePhoto="");saved=false}){Text(tr("إزالة الصورة","Remove photo"))}
    }
    Button(enabled=!saving,onClick={val old=original!!;val updated=old.copy(profile=draft);saving=true;scope.launch{try{withContext(Dispatchers.IO){store.replace(old,updated)};original=updated;saved=true}catch(e:Exception){error(e.localizedMessage?:"Save failed")}finally{saving=false}}},modifier=Modifier.fillMaxWidth()){Text(tr("حفظ","Save"))}
    if(saved)Text(tr("تم الحفظ محليًا","Saved locally"))
}

@Composable private fun ProfileImage(id:String,media:ProfileMedia,label:String){
    var image by remember(id){mutableStateOf<android.graphics.Bitmap?>(null)}
    LaunchedEffect(id){image=if(id.isBlank())null else withContext(Dispatchers.IO){runCatching{val b=media.bytes(id);BitmapFactory.decodeByteArray(b,0,b.size)}.getOrNull()}}
    image?.let{Image(it.asImageBitmap(),label,modifier=Modifier.fillMaxWidth().height(100.dp))}
}
