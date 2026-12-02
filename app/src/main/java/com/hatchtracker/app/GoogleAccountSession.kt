package com.hatchtracker.app

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.google.android.gms.tasks.Tasks
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.GoogleAuthProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

/** Google identity is separate from anonymous AppCore installation authentication.
 * No Google ID token is written to preferences, exports or the account registry. */
internal object GoogleAccountSession {
    private const val NAME="hatchtracker-google-account"
    private const val WEB_CLIENT="85827306772-4evv5g7hgcmsvi4oschu2cn0a00su2gm.apps.googleusercontent.com"
    data class Account(val uid:String,val name:String,val email:String)
    fun available()=AppCoreInstallation.configured()
    @Synchronized private fun app(c:Context):FirebaseApp {
        check(available()){"Google sign-in is not configured in this build"}
        return FirebaseApp.getApps(c).firstOrNull{it.name==NAME}
            ?:FirebaseApp.initializeApp(c.applicationContext,FirebaseApp.getInstance().options,NAME)
    }
    private fun auth(c:Context)=FirebaseAuth.getInstance(app(c))
    fun current(c:Context):Account?=runCatching{
        val u=auth(c).currentUser?:return null
        if(u.isAnonymous||!u.isEmailVerified||u.providerData.none{it.providerId=="google.com"})return null
        Account(u.uid,u.displayName.orEmpty(),u.email.orEmpty()).takeIf{it.email.isNotBlank()}
    }.getOrNull()
    suspend fun signIn(activity:ComponentActivity):Account{
        check(available())
        val option=GetSignInWithGoogleOption.Builder(WEB_CLIENT).build()
        val result=CredentialManager.create(activity).getCredential(activity,GetCredentialRequest.Builder().addCredentialOption(option).build())
        val cred=result.credential
        require(cred is CustomCredential&&cred.type==GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL){"Unexpected credential"}
        val id=GoogleIdTokenCredential.createFrom(cred.data).idToken
        withContext(Dispatchers.IO){
            Tasks.await(auth(activity).signInWithCredential(GoogleAuthProvider.getCredential(id,null)),30,TimeUnit.SECONDS)
        }
        return current(activity)?:error("Verified Google account unavailable")
    }
    suspend fun signOut(c:Context){
        AccountGatewayConsent.stop(c)
        SmartStoragePrefs.unlink(c)
        if(available())auth(c).signOut()
        CredentialManager.create(c).clearCredentialState(ClearCredentialStateRequest())
    }
    /** Token stays in memory, never preferences or request logs. */
    internal fun identityToken(c:Context,uid:String):String{
        check(current(c)?.uid==uid)
        val user=requireNotNull(auth(c).currentUser)
        val result=Tasks.await(user.getIdToken(true),20,TimeUnit.SECONDS)
        check(user.uid==uid&&current(c)?.uid==uid&&result.claims["email_verified"]==true)
        return requireNotNull(result.token).also{check(it.isNotBlank())}
    }
}
@Composable internal fun AccountPanel(activity:ComponentActivity,ar:Boolean,onContinue:()->Unit,onboarding:Boolean=true){
    fun tr(a:String,b:String)=if(ar)a else b
    var account by remember{mutableStateOf(GoogleAccountSession.current(activity))}
    var busy by remember{mutableStateOf(false)}
    var message by remember{mutableStateOf("")}
    var confirm by remember{mutableStateOf(false)}
    var share by remember{mutableStateOf(false)}
    var consentDialog by remember{mutableStateOf(false)}
    var state by remember{mutableStateOf("")}
    val scope=rememberCoroutineScope()
    LaunchedEffect(account?.uid){while(true){state=AccountGatewayConsent.state(activity,account?.uid);kotlinx.coroutines.delay(1500)}}
    fun login(allowReporting:Boolean){
        busy=true;message=""
        scope.launch{try{
            val before=account?.uid
            val signed=GoogleAccountSession.signIn(activity)
            if(before!=null&&before!=signed.uid){AccountGatewayConsent.stop(activity);SmartStoragePrefs.unlink(activity)}
            account=signed
            SmartStoragePrefs.allowDiscovery(activity)
            if(BuildConfig.ACCOUNTS_REGISTRY){
                AccountGatewayConsent.record(activity,signed.uid,allowReporting)
                if(allowReporting)RegisteredAccountWorker.enqueue(activity)
            }
            onContinue()
        }catch(e:CancellationException){throw e}
        catch(_:GetCredentialCancellationException){message=tr("تم إلغاء تسجيل الدخول.","Sign-in cancelled.")}
        catch(_:Exception){account=GoogleAccountSession.current(activity);message=tr("تعذر تسجيل الدخول. يمكنك المتابعة بدون حساب.","Sign-in unavailable. You can continue without an account.")}
        finally{busy=false}}
    }
    val notice=tr("إذا وافقت، يُحفظ اسمك وبريدك الموثقان، والمنصة والإصدار وتواريخ الدخول في خدمة الحسابات ويطلع عليها مالك التطبيق فقط. لا تُرسل سجلات العمل أو المرفقات أو محتويات Gmail أو Drive. يمكنك الرفض دون التأثير على استخدام التطبيق.","If you agree, your verified name and email, platform, version and sign-in dates are stored in the account service, visible only to the app owner. Work records, attachments, Gmail and Drive contents are not sent. Declining does not affect app use.")
    FormGroup(tr("حساب Google","Google account")){
        val active=account
        if(active!=null){
            Text(active.name.ifBlank{active.email},style=MaterialTheme.typography.titleLarge)
            Text(active.email,modifier=Modifier.fillMaxWidth(),style=MaterialTheme.typography.bodySmall.copy(textDirection=androidx.compose.ui.text.style.TextDirection.Ltr))
            if(onboarding)Button(enabled=!busy,onClick=onContinue,modifier=Modifier.fillMaxWidth()){Text(tr("متابعة","Continue"))}
            if(BuildConfig.ACCOUNTS_REGISTRY&&!onboarding){
                val allowed=AccountGatewayConsent.allowed(activity,active.uid)
                if(!allowed||state=="fresh_consent_required")TextButton(enabled=!busy,onClick={consentDialog=true}){Text(tr("مشاركة بيانات الحساب (اختياري)","Share account details (optional)"))}
                else TextButton(enabled=!busy,onClick={AccountGatewayConsent.record(activity,active.uid,false);state="declined"}){Text(tr("إيقاف مشاركة بيانات الحساب","Stop sharing account details"))}
            }
            OutlinedButton(enabled=!busy,onClick={busy=true;scope.launch{try{GoogleAccountSession.signOut(activity)}catch(e:CancellationException){throw e}catch(_:Exception){message=tr("تعذر إكمال تسجيل الخروج.","Sign-out could not be completed.")}finally{account=GoogleAccountSession.current(activity);busy=false}}},modifier=Modifier.fillMaxWidth()){Text(tr("تسجيل الخروج / تغيير الحساب","Sign out / change account"))}
        }else{
            Text(tr("استخدم حساب Google لإعداد ملفك الشخصي بسهولة، أو تابع بدون حساب.","Use Google to set up your profile easily, or continue without an account."),style=MaterialTheme.typography.bodyMedium)
            Button(enabled=!busy&&GoogleAccountSession.available(),onClick={share=false;confirm=true},modifier=Modifier.fillMaxWidth()){Text(tr("تسجيل الدخول باستخدام Google","Sign in with Google"))}
            OutlinedButton(enabled=!busy,onClick=onContinue,modifier=Modifier.fillMaxWidth()){Text(tr("المتابعة بدون حساب","Continue without an account"))}
        }
        Text(tr("بيانات عملك محفوظة على جهازك. يمكنك ربط Drive واستعادة النسخ من إعدادات التخزين.","Work data is saved on your device. Connect Drive and restore copies in storage settings."),style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
        TextButton(onClick={runCatching{activity.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW,android.net.Uri.parse("https://github.com/drkarimelshenawy/HatchTracker/blob/feat/hatchtracker-1.1.0-compact-storage/docs/PRIVACY.md")))}}){Text(tr("سياسة الخصوصية","Privacy policy"))}
        if(busy)LinearProgressIndicator(Modifier.fillMaxWidth())
        if(message.isNotBlank())Text(message,style=MaterialTheme.typography.bodySmall)
    }
    if(confirm)AlertDialog(onDismissRequest={confirm=false},title={Text(tr("مرحبًا بك","Welcome"))},text={
        Column(verticalArrangement=Arrangement.spacedBy(8.dp)){
            Text(tr("استخدم Google لتخصيص ملفك الشخصي بسهولة.","Use Google to personalize your profile easily."))
            if(BuildConfig.ACCOUNTS_REGISTRY){
                Row(verticalAlignment=androidx.compose.ui.Alignment.CenterVertically){Checkbox(checked=share,onCheckedChange={share=it});Text(tr("أوافق على مشاركة بيانات حسابي (اختياري)","I agree to share my account details (optional)"),Modifier.weight(1f))}
                Text(notice,style=MaterialTheme.typography.bodySmall)
            }
        }
    },confirmButton={TextButton(onClick={confirm=false;login(share)}){Text(tr("متابعة","Continue"))}},dismissButton={TextButton(onClick={confirm=false}){Text(tr("إلغاء","Cancel"))}})
    if(consentDialog)AlertDialog(onDismissRequest={consentDialog=false},title={Text(tr("مشاركة بيانات الحساب","Share account details"))},text={Text(notice)},confirmButton={TextButton(onClick={
        consentDialog=false
        val uid=account?.uid?:return@TextButton
        if(state=="fresh_consent_required")login(true) else {AccountGatewayConsent.record(activity,uid,true);state="pending";RegisteredAccountWorker.enqueue(activity)}
    }){Text(tr("أوافق","I agree"))}},dismissButton={TextButton(onClick={consentDialog=false}){Text(tr("ليس الآن","Not now"))}})
}
