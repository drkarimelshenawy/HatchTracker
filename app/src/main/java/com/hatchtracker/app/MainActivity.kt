package com.hatchtracker.app

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.unit.sp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalConfiguration
import android.content.res.Configuration
import android.os.LocaleList
import java.util.Locale
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.collectLatest

class MainActivity : ComponentActivity() {
    private var updateForeground by mutableStateOf(false)
    private var updateTap by mutableStateOf<Long?>(null)
    private var dailyWorkTap by mutableStateOf(false)
    private fun acceptDailyWorkIntent(source:Intent?){if(source?.action==DailyReminder.OPEN){dailyWorkTap=true;source.action=null;source.data=null}}
    private fun acceptUpdateIntent(source:Intent?){
        if(source?.action==UpdateNoticeCenter.OPEN){
            updateTap=UpdateNoticeCenter.tapCode(this,source)
            source.action=null;source.data=null
        }
    }
    override fun onNewIntent(intent:Intent){super.onNewIntent(intent);setIntent(intent);acceptUpdateIntent(intent);acceptDailyWorkIntent(intent)}
    override fun onSaveInstanceState(outState:Bundle){updateTap?.let{outState.putLong("pendingUpdateTap",it)};outState.putBoolean("pendingDailyWorkTap",dailyWorkTap);super.onSaveInstanceState(outState)}
    override fun onPause(){updateForeground=false;super.onPause()}
    override fun onResume() {
        super.onResume()
        updateForeground=true
        runCatching{DailyReminder.refresh(this)}
        AppCoreInstallation.refresh(this)
        RegisteredAccountWorker.enqueue(this)
        SmartStorageWorker.enqueue(this)
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        updateTap=savedInstanceState?.getLong("pendingUpdateTap",0L)?.takeIf{it>0}
        acceptUpdateIntent(intent)
        dailyWorkTap=savedInstanceState?.getBoolean("pendingDailyWorkTap")?:false
        acceptDailyWorkIntent(intent)
        AccountAppAttestation.install()
        val store = LocalStore(this)
        SyncWorker.install(this)
        ScheduledBackup.install(this)
        SmartStorageWorker.install(this)
        setContent {
            var p by remember { mutableStateOf(store.read()) }
            val existingAtLaunch=remember{p.completed}
            var reminderOffer by rememberSaveable{mutableStateOf(existingAtLaunch&&!DailyReminder.offered(this@MainActivity)&&!dailyWorkTap)}
            var reminderSettingsRoute by rememberSaveable{mutableIntStateOf(0)}
            var error by remember { mutableStateOf<String?>(null) }
            val updateScope=rememberCoroutineScope()
            val updates=remember{HatchUpdateSession(this@MainActivity,updateScope)}
            var updateRoute by remember { mutableIntStateOf(0) }
            LaunchedEffect(updateForeground,p.completed){
                if(updateForeground){
                    withContext(Dispatchers.IO){runCatching{UpdateNoticeCenter.reconcileLive(this@MainActivity.applicationContext)}}
                    if(p.completed&&updateTap==null)updates.check(false)
                }
            }
            LaunchedEffect(updateForeground,p.completed,updateTap){
                val code=updateTap
                if(updateForeground&&p.completed&&code!=null){
                    // An explicit tap navigates to the existing update page, but never installs.
                    updateRoute++
                    snapshotFlow{updates.busy}.first{!it}
                    updates.check(true,code)
                    updateTap=null
                }
            }
            LaunchedEffect(updateForeground,p.completed){
                if(updateForeground&&p.completed)UpdateNoticeCenter.foregroundEvents.collectLatest{code->
                    snapshotFlow{updates.busy}.first{!it}
                    if(updateTap==null&&AppCoreInstallation.enabled(this@MainActivity))updates.check(true,code)
                }
            }
            fun save(value: Preferences) {
                try { store.save(value); if(!p.completed&&value.completed)DailyReminder.markOffered(this); p = value; SyncWorker.enqueue(this) }
                catch (e: Exception) { error = e.localizedMessage ?: "Storage error" }
            }
            val dark = when(p.appearance) {
                Appearance.DARK -> true
                Appearance.LIGHT -> false
                Appearance.SYSTEM -> isSystemInDarkTheme()
            }
            SideEffect {
                val style = if (dark) SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                    else SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
                enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
            }
            val colors = hatchColors(dark)
            val systemConfig=LocalConfiguration.current
            val localized=remember(systemConfig,p.arabic){Configuration(systemConfig).apply{setLocales(LocaleList(Locale.forLanguageTag(if(p.arabic)"ar-EG" else "en-US")));setLayoutDirection(locales[0])}}
            CompositionLocalProvider(LocalConfiguration provides localized,LocalLayoutDirection provides if (p.arabic) LayoutDirection.Rtl else LayoutDirection.Ltr) {
                MaterialTheme(colorScheme = colors, typography=hatchTypography(),shapes=Shapes(small=RoundedCornerShape(10.dp),medium=RoundedCornerShape(16.dp),large=RoundedCornerShape(22.dp))) {
                    Surface(Modifier.fillMaxSize(), color = colors.background) {
                        FoundationScreen(p, ::save, store, { error = it },updates,updateRoute,reminderSettingsRoute)
                        if(p.completed&&reminderOffer&&updateForeground&&!dailyWorkTap){
                            fun dismissOffer(){DailyReminder.markOffered(this@MainActivity);reminderOffer=false}
                            AlertDialog(onDismissRequest={dismissOffer()},title={Text(if(p.arabic)"تذكير تسجيل العمل اليومي" else "Daily work reminder")},text={Text(if(p.arabic)"هل ترغب في تذكير يومي بتسجيل بيانات عملك؟" else "Would you like a daily reminder to record your work?")},confirmButton={TextButton(onClick={dismissOffer();reminderSettingsRoute++}){Text(if(p.arabic)"ضبط التذكير" else "Set reminder")}},dismissButton={TextButton(onClick={dismissOffer()}){Text(if(p.arabic)"ليس الآن" else "Not now")}})
                        }
                        if(p.completed&&updateForeground)HatchUpdateDialog(p.arabic,updates)
                        error?.let { message ->
                            AlertDialog(onDismissRequest={error=null}, title={Text(if(p.arabic) "تعذر إتمام العملية" else "Could not complete")},
                                text={Text(UserFacingErrors.message(message,p.arabic))}, confirmButton={TextButton(onClick={error=null}) {Text(if(p.arabic) "حسنًا" else "OK")}})
                        }
                    }
                }
            }
        }
    }

    @Composable private fun FoundationScreen(p: Preferences, save: (Preferences)->Unit, store: LocalStore, error:(String)->Unit,updates:HatchUpdateSession,updateRoute:Int,reminderSettingsRoute:Int) {
        fun tr(ar: String,en: String) = if(p.arabic) ar else en
        var page by rememberSaveable { mutableStateOf("home") }
        var accountFromBackup by rememberSaveable{mutableStateOf(false)}
        var directory by rememberSaveable { mutableStateOf<CatalogKind?>(null) }
        var workingPage by rememberSaveable { mutableStateOf("home") }
        val workspaceStore=remember{WorkspaceStore(this)}
        var pending by rememberSaveable { mutableStateOf<StorageKind?>(null) }
        val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
            val kind = pending
            pending = null
            if (uri != null && kind != null) {
                try {
                    contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
                    val access = contentResolver.persistedUriPermissions.any { it.uri == uri && it.isReadPermission && it.isWritePermission }
                    check(access) { tr("لم يتم منح صلاحية القراءة والكتابة","Read/write permission not granted") }
                    save(p.withStorage(kind, StorageChoice(StorageTarget.DRIVE, uri.toString())))
                } catch (e: Exception) { error(e.localizedMessage ?: tr("تعذر اختيار المجلد","Folder selection failed")) }
            }
        }
        fun choose(kind:StorageKind) { pending=kind; picker.launch(null) }
        BackHandler(enabled = directory != null || page != "home" || (p.completed&&workingPage!="home") || (!p.completed && p.step>0)) {
            if(directory!=null) directory=null else if(page=="account"&&accountFromBackup){accountFromBackup=false;page="backup"} else if(page!="home") page=if(page in listOf("profile","account","about","updates","storage","backup","personalization","notifications"))"settings" else "home" else if(p.completed)workingPage="home" else save(p.copy(step=p.step-1))
        }
        var editingWorkspace by remember { mutableStateOf(false) }
        var addRequested by rememberSaveable{mutableStateOf(false)}
        LaunchedEffect(updateRoute){if(updateRoute>0&&p.completed){directory=null;editingWorkspace=false;addRequested=false;accountFromBackup=false;page="updates"}}
        LaunchedEffect(dailyWorkTap,p.completed,editingWorkspace){if(dailyWorkTap&&p.completed){if(!editingWorkspace){directory=null;accountFromBackup=false;page="home";workingPage="home";addRequested=true};dailyWorkTap=false}}
        LaunchedEffect(reminderSettingsRoute){if(reminderSettingsRoute>0&&p.completed&&!editingWorkspace){directory=null;page="notifications"}}
        val showFab=p.completed&&directory==null&&page=="home"&&!editingWorkspace&&workingPage=="records"
        Column(Modifier.fillMaxSize().safeDrawingPadding().imePadding()) {
        if(p.completed&&directory==null&&page in listOf("home","settings")&&!editingWorkspace){
            var engineer by remember{mutableStateOf("")}
            LaunchedEffect(page,workingPage){while(true){engineer=kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO){runCatching{workspaceStore.read().profile.engineer}.getOrDefault("")};kotlinx.coroutines.delay(2500)}}
            CompactHatchHeader(p,engineer){save(p.copy(appearance=if((p.appearance==Appearance.DARK)||(p.appearance==Appearance.SYSTEM&&resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK==Configuration.UI_MODE_NIGHT_YES))Appearance.LIGHT else Appearance.DARK))}
        }
        Box(Modifier.weight(1f).fillMaxWidth()){
        key(page,workingPage,directory,p.completed,p.step){
        val pageScroll=rememberScrollState()
        Column(Modifier.fillMaxSize().verticalScroll(pageScroll).wrapContentWidth(Alignment.CenterHorizontally).widthIn(max=760.dp).fillMaxWidth().padding(horizontal=16.dp).padding(top=12.dp,bottom=if(showFab)92.dp else 20.dp),
            verticalArrangement=Arrangement.spacedBy(8.dp)) {
            val kind=directory
            if(kind!=null) {
                TextButton(enabled=!editingWorkspace,onClick={directory=null}) { Text(tr("رجوع","Back")) }
                WorkspaceUI(workspaceStore,p.arabic,"catalog",kind,{directory=null},error,{editingWorkspace=it},scrollToTop={pageScroll.scrollTo(0)})
            } else if(!p.completed) {
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically) {
                    Text("${(p.step+1).coerceAtMost(5)} / 5")
                    TextButton(onClick={save(p.copy(completed=true))}) {Text(tr("تخطي الإعداد","Skip setup"))}
                }
                LinearProgressIndicator(progress={ (p.step+1).coerceAtMost(5)/5f },modifier=Modifier.fillMaxWidth().height(5.dp))
                when(p.step) {
                    0 -> { BrandLogo(); Heading(tr("مرحبًا بك","Welcome")); Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)){OutlinedButton(onClick={save(p.copy(arabic=true))},modifier=Modifier.weight(1f)){Text("العربية")};OutlinedButton(onClick={save(p.copy(arabic=false))},modifier=Modifier.weight(1f)){Text("English")}}; AccountPanel(this@MainActivity,p.arabic,onContinue={save(p.advance())}) }
                    1 -> { Heading(tr("بياناتك السابقة","Your previous data")); SmartStoragePanel(p.arabic,"discover",onAccount={save(p.copy(step=0))},onStorageChanged={save(store.read())}) }
                    2 -> { ProfilePanel(workspaceStore,p.arabic,error,onSaved={save(p.advance())}) }
                    3 -> { Heading(tr("حفظ بياناتك","Keep your data")); SmartStoragePanel(p.arabic,"setup",onAccount={save(p.copy(step=0))},onStorageChanged={save(store.read())}) }
                    4 -> { Heading(tr("ابقَ على اطلاع","Stay informed")); Text(tr("فعّل الإشعارات لتلقي التنبيهات المهمة. يمكنك تغيير اختيارك لاحقًا.","Enable notifications for important messages. Change your choice anytime.")); AppCoreNotificationSettings(p.arabic); DailyReminderPanel(p.arabic,compact=true,foreground=updateForeground) }
                    else -> Heading(tr("أنت جاهز!","You're ready!"))
                }
                if(p.step!=0&&p.step!=2)Button(onClick={save(if(p.step>=4)p.copy(completed=true,step=5) else p.advance())},modifier=Modifier.fillMaxWidth().heightIn(min=48.dp),shape=RoundedCornerShape(14.dp)){
                    Text(if(p.step>=4)tr("ابدأ استخدام التطبيق","Start using the app") else tr("متابعة","Continue"))
                }
                if(p.step>0) TextButton(onClick={save(p.copy(step=p.step-1))}){Text(tr("السابق","Previous"))}
                if(p.step in 1..3) TextButton(onClick={save(p.advance())}){Text(tr("تخطي هذه الخطوة","Skip this step"))}
            } else {
                when(page) {
                    "settings" -> {
                        SectionTitle(tr("الإعدادات","Settings"))
                        SettingsGroup(tr("الحساب والهوية المهنية","Account & professional identity")){
                            SettingsRow(tr("الحساب وتسجيل الدخول","Account & sign-in"),R.drawable.ht_person){page="account"}
                            HatchDivider()
                            SettingsRow(tr("الملف التعريفي المهني","Professional profile"),R.drawable.ht_person){page="profile"}
                        }
                        SettingsGroup(tr("الإدارة","Management")){
                            SettingsRow(tr("إدارة الهاتشات","Hatch Manager"),R.drawable.ht_egg){directory=CatalogKind.HATCH}
                            HatchDivider()
                            SettingsRow(tr("العملاء","Customers"),R.drawable.ht_people){directory=CatalogKind.CUSTOMER}
                            HatchDivider()
                            SettingsRow(tr("الأصناف والتحصينات","Products"),R.drawable.ht_box){directory=CatalogKind.PRODUCT}
                            HatchDivider()
                            SettingsRow(tr("طرق التحصين","Methods"),R.drawable.ht_layers){directory=CatalogKind.METHOD}
                        }
                        SettingsGroup(tr("التفضيلات","Preferences")){
                            SettingsRow(tr("ملفات العمل","Work files"),R.drawable.ht_storage){page="storage"}
                            HatchDivider()
                            SettingsRow(tr("النسخ الاحتياطي والاستعادة","Backup & restore"),R.drawable.ht_refresh){page="backup"}
                            HatchDivider()
                            SettingsRow(tr("اللغة والمظهر والتقارير","Language, appearance & reports"),R.drawable.nav_settings){page="personalization"}
                        }
                        SettingsGroup(tr("التطبيق","Application")){
                            SettingsRow(tr("الإشعارات","Notifications"),R.drawable.ht_bell){page="notifications"}
                            HatchDivider()
                            SettingsRow(tr("التحقق من التحديثات","Check for updates"),R.drawable.ht_refresh){page="updates"}
                            HatchDivider()
                            SettingsRow(tr("عن التطبيق","About"),R.drawable.ht_info){page="about"}
                            HatchDivider()
                            SettingsRow(tr("إعادة الجولة التعريفية","Show introduction again"),R.drawable.ht_play){save(p.copy(completed=false,step=0));page="home"}
                        }
                    }
                    "account" -> {
                        Heading(tr("حسابي","My account"))
                        AccountPanel(this@MainActivity,p.arabic,onContinue={page=if(accountFromBackup)"backup" else "settings";accountFromBackup=false},onboarding=false)
                        TextButton(onClick={page=if(accountFromBackup)"backup" else "settings";accountFromBackup=false}){Text(tr("تم","Done"))}
                    }
                    "storage" -> {
                        Heading(tr("ملفات العمل","Work files"))
                        WorkbookSettings(workspaceStore,p.arabic)
                        var legacy by rememberSaveable{mutableStateOf(false)}
                        TextButton(onClick={legacy=!legacy}){Text(tr("إعدادات الربط السابقة","Previous folder settings"))}
                        if(legacy){StorageOptions(p,save,::choose);if(ScheduledBackup.tree(this@MainActivity)!=null)ScheduledBackupPanel(p.arabic)}
                        RecoveryPanel(workspaceStore,p.arabic)
                        SettingsGroup(tr("استعادة البيانات","Recover data")){SettingsRow(tr("النسخ الاحتياطي والاستعادة","Backup & restore"),R.drawable.ht_refresh){page="backup"}}
                        TextButton(onClick={page="settings"}){Text(tr("تم","Done"))}
                    }
                    "backup" -> {
                        Heading(tr("النسخ الاحتياطي والمزامنة","Backup & sync"))
                        SmartStoragePanel(p.arabic,onAccount={accountFromBackup=true;page="account"},onStorageChanged={save(store.read())})
                        Button(onClick={page="settings"},modifier=Modifier.fillMaxWidth()){Text(tr("تم","Done"))}
                    }
                    "personalization" -> {
                        PageHeading(tr("التخصيص","Personalization"),tr("اضبط تجربة الاستخدام كما تفضل","Make the app work your way"))
                        FormGroup(tr("اللغة","Language")){
                            Option("العربية",p.arabic){save(p.copy(arabic=true))}
                            Option("English",!p.arabic){save(p.copy(arabic=false))}
                        }
                        FormGroup(tr("المظهر","Appearance")){AppearanceOptions(p,save)}
                        ReportPreferencesPanel(p.arabic)
                        TextButton(onClick={page="settings"}){Text(tr("تم","Done"))}
                    }
                    "notifications" -> {
                        PageHeading(tr("الإشعارات","Notifications"),tr("تحكم في رسائل التطبيق","Manage app messages"))
                        AppCoreNotificationSettings(p.arabic)
                        DailyReminderPanel(p.arabic,foreground=updateForeground)
                        TextButton(onClick={page="settings"}){Text(tr("تم","Done"))}
                    }
                    "profile" -> {
                        ProfilePanel(workspaceStore,p.arabic,error)
                        TextButton(onClick={page="settings"}){Text(tr("تم","Done"))}
                    }
                    "about" -> {
                        BrandLogo()
                        Heading("HatchTracker")
                        FormGroup(tr("معلومات التطبيق","Application information")){
                            DetailLine(tr("الإصدار","Version"),BuildConfig.VERSION_NAME)
                            Text(tr("إدارة التحصينات ومتابعة العمليات والسجلات والتقارير.","Vaccination management, operations tracking, records and reports."))
                        }
                        FormGroup(tr("الخصوصية والدعم","Privacy & support")){
                            listOf(tr("الموقع الرسمي","Official website") to "https://hatchtracker.pages.dev/",tr("سياسة الخصوصية","Privacy policy") to "https://github.com/drkarimelshenawy/HatchTracker/blob/feat/hatchtracker-1.1.0-compact-storage/docs/PRIVACY.md",tr("شروط الاستخدام","Terms of service") to "https://hatchtracker.pages.dev/terms").forEach{(label,url)->TextButton(onClick={try{startActivity(Intent(Intent.ACTION_VIEW,Uri.parse(url)))}catch(e:Exception){error(tr("تعذر فتح الرابط","Could not open link"))}}){Text(label)}}
                        }
                        FormGroup(tr("التطوير","Development")){Text("Developed by K.A");BrandLogo(developer=true)}
                        TextButton(onClick={page="settings"}){Text(tr("تم","Done"))}
                    }
                    "updates" -> {
                        PageHeading(tr("التحقق من التحديثات","Check for updates"),tr("تحديث آمن عند توفر إصدار معتمد","Safe updates when approved releases are available"))
                        FormGroup(tr("الإصدار","Version")){
                            DetailLine(tr("الإصدار الحالي","Installed version"),BuildConfig.VERSION_NAME)
                            AppCoreUpdatePanel(p.arabic,updates)
                        }
                        TextButton(onClick={page="settings"}){Text(tr("تم","Done"))}
                    }
                    else -> {
                        MaintenanceBanner(p.arabic)
                        BulletinBanner(p.arabic)
                        WorkspaceUI(workspaceStore,p.arabic,workingPage,null,{workingPage="home"},error,{editingWorkspace=it},{workingPage=it},addRequested,{addRequested=false},scrollToTop={pageScroll.scrollTo(0)})

                    }
                }
            }
        }
        }
        if(showFab)FloatingActionButton(onClick={addRequested=true},modifier=Modifier.align(Alignment.BottomEnd).padding(end=18.dp,bottom=16.dp).size(58.dp),shape=CircleShape,containerColor=MaterialTheme.colorScheme.primary,contentColor=MaterialTheme.colorScheme.onPrimary){Icon(painterResource(R.drawable.ht_add),tr("تسجيل Hatch جديد","New hatch"),Modifier.size(30.dp))}
        }
        if(p.completed&&directory==null&&page in listOf("home","settings")&&!editingWorkspace){
            NavigationBar(containerColor=MaterialTheme.colorScheme.surface,tonalElevation=0.dp) {
                listOf("home" to tr("الرئيسية","Home"),"records" to tr("السجلات","Records"),"reports" to tr("التقارير","Reports"),"settings" to tr("الإعدادات","Settings")).forEach{(key,label)->
                    NavigationBarItem(selected=(if(page=="settings")"settings" else workingPage)==key,onClick={addRequested=false;if(key=="settings")page="settings" else {page="home";workingPage=key}},colors=NavigationBarItemDefaults.colors(selectedIconColor=MaterialTheme.colorScheme.primary,selectedTextColor=MaterialTheme.colorScheme.primary,indicatorColor=MaterialTheme.colorScheme.primaryContainer,unselectedIconColor=MaterialTheme.colorScheme.onSurfaceVariant,unselectedTextColor=MaterialTheme.colorScheme.onSurfaceVariant),icon={Icon(painterResource(when(key){"home"->R.drawable.nav_home;"records"->R.drawable.nav_records;"reports"->R.drawable.nav_reports;else->R.drawable.nav_settings}),contentDescription=null,modifier=Modifier.size(24.dp))},label={Text(label,maxLines=1,style=MaterialTheme.typography.labelSmall)})
                }
            }
        }
        }
    }
}

@Composable private fun Heading(value:String) { Text(value,style=MaterialTheme.typography.headlineMedium) }
@Composable private fun LinkRow(value:String, action:()->Unit) {
    OutlinedButton(onClick=action,modifier=Modifier.fillMaxWidth().heightIn(min=52.dp),shape=RoundedCornerShape(14.dp)){
        Text(value,modifier=Modifier.weight(1f));Text("›")
    }
}
@Composable private fun Option(value:String, selected:Boolean, action:()->Unit) {
    Surface(onClick=action,modifier=Modifier.fillMaxWidth(),shape=RoundedCornerShape(12.dp),color=if(selected)MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant){
        Row(Modifier.heightIn(min=50.dp).padding(horizontal=12.dp,vertical=8.dp),verticalAlignment=Alignment.CenterVertically){
            Text(value,modifier=Modifier.weight(1f),color=if(selected)MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface)
            RadioButton(selected=selected,onClick=null)
        }
    }
}
@Composable private fun AppearanceOptions(p:Preferences,save:(Preferences)->Unit) {
    val labels=if(p.arabic) listOf("اتباع إعدادات الجهاز","فاتح","داكن") else listOf("System","Light","Dark")
    Appearance.entries.forEachIndexed { i,a -> Option(labels[i],p.appearance==a){save(p.copy(appearance=a))} }
}
@Composable private fun StorageOptions(p:Preferences,save:(Preferences)->Unit,choose:(StorageKind)->Unit) {
    fun tr(a:String,b:String)=if(p.arabic)a else b
    StorageKind.entries.forEach { kind ->
        val s=if(kind==StorageKind.EXCEL)p.excel else p.attachments
        FormGroup(if(kind==StorageKind.EXCEL)tr("ملفات Excel","Excel files") else tr("الصور والمرفقات","Photos and attachments")) {
                Option(tr("محلي","Local"),s.target==StorageTarget.LOCAL){save(p.withStorage(kind,StorageChoice()))}
                Option(tr("مجلد Google Drive / مزود الملفات","Google Drive / document provider"),s.target==StorageTarget.DRIVE){choose(kind)}
                if(s.target==StorageTarget.DRIVE) {
                    val authority=runCatching{Uri.parse(s.treeUri.orEmpty()).authority}.getOrNull()
                    Text(if(authority=="com.google.android.apps.docs.storage")"Google Drive" else tr("مزود ملفات Android","Android document provider"),style=MaterialTheme.typography.bodySmall)
                    Text(tr("تم حفظ اختيار المجلد؛ المزامنة السحابية غير مؤكدة.","Folder selected; cloud sync is not confirmed."),style=MaterialTheme.typography.bodySmall)
                }
        }
    }
}
private fun directoryLabel(kind:DirectoryKind,arabic:Boolean)=when(kind){
    DirectoryKind.CLIENTS->if(arabic)"إدارة العملاء" else "Clients"
    DirectoryKind.MEDICINES->if(arabic)"إدارة الأدوية" else "Medicines"
    DirectoryKind.VACCINES->if(arabic)"إدارة التحصينات" else "Vaccinations"
}
@Composable private fun DirectoryLinks(arabic:Boolean,open:(DirectoryKind)->Unit){
    DirectoryKind.entries.forEach { kind->LinkRow(directoryLabel(kind,arabic)){open(kind)} }
}
@Composable private fun DirectoryScreen(kind:DirectoryKind,arabic:Boolean,store:LocalStore,error:(String)->Unit){
    fun tr(a:String,b:String)=if(arabic)a else b
    val loaded=remember(kind){runCatching{store.entries(kind)}}
    var items by remember(kind){mutableStateOf(loaded.getOrDefault(emptyList()))}
    var input by remember(kind){mutableStateOf("")}
    var editing by remember(kind){mutableStateOf<String?>(null)}
    var deleting by remember(kind){mutableStateOf<DirectoryEntry?>(null)}
    fun persist(next:List<DirectoryEntry>){
        try {store.saveEntries(kind,next);items=next;input="";editing=null}
        catch(e:Exception){error(e.localizedMessage ?: "Write failed")}
    }
    Heading(directoryLabel(kind,arabic))
    if(loaded.isFailure){Text(tr("تعذر قراءة السجل؛ الكتابة معطلة لحماية البيانات.","Read failed; editing disabled to protect data."));return}
    OutlinedTextField(value=input,onValueChange={input=it},label={Text(tr("الاسم","Name"))},singleLine=true,modifier=Modifier.fillMaxWidth())
    Button(enabled=input.isNotBlank(),onClick={
        val id=editing
        val name=input.trim()
        if(name.isNotEmpty()) persist(if(id==null)items+DirectoryEntry(UUID.randomUUID().toString(),name) else items.map{if(it.id==id)it.copy(name=name) else it})
    },modifier=Modifier.fillMaxWidth()){Text(if(editing==null)tr("إضافة","Add") else tr("حفظ","Save"))}
    if(editing!=null)TextButton(onClick={editing=null;input=""}){Text(tr("إلغاء","Cancel"))}
    items.forEach { item->
        OutlinedCard(Modifier.fillMaxWidth()){
            Column(Modifier.padding(12.dp)){
                Text(item.name)
                Row {TextButton(onClick={editing=item.id;input=item.name}){Text(tr("تعديل","Edit"))}
                    TextButton(onClick={deleting=item}){Text(tr("حذف","Delete"))}}
            }
        }
    }
    deleting?.let{item->AlertDialog(onDismissRequest={deleting=null},title={Text(tr("حذف السجل؟","Delete entry?"))},text={Text(item.name)},
        confirmButton={TextButton(onClick={persist(items.filterNot{it.id==item.id});deleting=null}){Text(tr("حذف","Delete"))}},
        dismissButton={TextButton(onClick={deleting=null}){Text(tr("إلغاء","Cancel"))}})}
}
