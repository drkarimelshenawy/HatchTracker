package com.hatchtracker.app

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.Role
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
        runCatching{AccountGatewayConsent.stop(c)}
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
    var share by rememberSaveable{mutableStateOf(false)}
    var sharing by remember{mutableStateOf(account?.let{AccountGatewayConsent.allowed(activity,it.uid)}==true)}
    val scope=rememberCoroutineScope()
    fun login(allowReporting:Boolean){
        busy=true;message=""
        scope.launch{
            try{
                val before=account?.uid
                val signed=GoogleAccountSession.signIn(activity)
                if(before!=null&&before!=signed.uid){
                    runCatching{AccountGatewayConsent.stop(activity)}
                    SmartStoragePrefs.unlink(activity)
                }
                account=signed
                SmartStoragePrefs.allowDiscovery(activity)
                if(BuildConfig.ACCOUNTS_REGISTRY){
                    // Bind the inline choice to this successful Google session. Network reporting stays in WorkManager.
                    sharing=withContext(Dispatchers.IO){
                        runCatching{
                            AccountGatewayConsent.record(activity,signed.uid,allowReporting)
                            if(allowReporting) RegisteredAccountWorker.enqueue(activity,freshSignIn=true)
                            allowReporting
                        }.getOrDefault(false)
                    }
                }
                share=false
                onContinue()
            }catch(e:CancellationException){throw e}
            catch(_:GetCredentialCancellationException){message=tr("تم إلغاء تسجيل الدخول.","Sign-in cancelled.")}
            catch(_:Exception){account=GoogleAccountSession.current(activity);message=tr("تعذر تسجيل الدخول. يمكنك المتابعة بدون حساب.","Sign-in unavailable. You can continue without an account.")}
            finally{busy=false}
        }
    }
    FormGroup(tr("حساب Google","Google account")){
        val active=account
        if(active!=null){
            Text(active.name.ifBlank{active.email},style=MaterialTheme.typography.titleLarge)
            Text(active.email,modifier=Modifier.fillMaxWidth(),style=MaterialTheme.typography.bodySmall.copy(textDirection=androidx.compose.ui.text.style.TextDirection.Ltr))
            if(onboarding)Button(enabled=!busy,onClick=onContinue,modifier=Modifier.fillMaxWidth()){Text(tr("متابعة","Continue"))}
            if(BuildConfig.ACCOUNTS_REGISTRY&&!onboarding&&sharing){
                TextButton(enabled=!busy,onClick={
                    val stopped=runCatching{AccountGatewayConsent.record(activity,active.uid,false)}.isSuccess
                    sharing=AccountGatewayConsent.allowed(activity,active.uid)
                    if(!stopped) message=tr("تعذر حفظ اختيارك. حاول مرة أخرى.","Could not save your choice. Try again.")
                }){Text(tr("إيقاف مشاركة بيانات الحساب","Stop sharing account details"))}
            }
            OutlinedButton(enabled=!busy,onClick={
                busy=true;message=""
                scope.launch{
                    try{GoogleAccountSession.signOut(activity)}
                    catch(e:CancellationException){throw e}
                    catch(_:Exception){message=tr("تعذر إكمال تسجيل الخروج.","Sign-out could not be completed.")}
                    finally{account=GoogleAccountSession.current(activity);sharing=account?.let{AccountGatewayConsent.allowed(activity,it.uid)}==true;share=false;busy=false}
                }
            },modifier=Modifier.fillMaxWidth()){Text(tr("تسجيل الخروج / تغيير الحساب","Sign out / change account"))}
        }else{
            Text(tr("اربط حساب Google لتسهيل النسخ الاحتياطي والمزامنة. يُستخدم بريدك الإلكتروني للتعريف بحسابك وتقديم الدعم الفني.","Connect your Google account to simplify backup and sync. Your email address is used to identify your account and provide technical support."),style=MaterialTheme.typography.bodyMedium)
            if(BuildConfig.ACCOUNTS_REGISTRY){
                Row(
                    modifier=Modifier.fillMaxWidth().toggleable(value=share,enabled=!busy,role=Role.Checkbox,onValueChange={share=it}).heightIn(min=48.dp),
                    verticalAlignment=Alignment.CenterVertically,
                    horizontalArrangement=Arrangement.spacedBy(8.dp)
                ){
                    Checkbox(checked=share,onCheckedChange=null,enabled=!busy)
                    Text(tr("أوافق على مشاركة بيانات الحساب للدعم (اختياري)","Share account details for support (optional)"),modifier=Modifier.weight(1f))
                }
                Text(tr("تشمل المشاركة الاسم والبريد الموثق ومعرّف الحساب والتطبيق والمنصة والإصدار وأوقات التسجيل. يمكنك تسجيل الدخول بدون تفعيل هذا الاختيار.","This shares your name, verified email, account identifier, app, platform, version and registration times. Leave it unchecked to sign in without sharing."),style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Button(enabled=!busy&&GoogleAccountSession.available(),onClick={login(share)},modifier=Modifier.fillMaxWidth()){Text(tr("تسجيل الدخول باستخدام Google","Sign in with Google"))}
            OutlinedButton(enabled=!busy,onClick=onContinue,modifier=Modifier.fillMaxWidth()){Text(tr("المتابعة بدون حساب","Continue without an account"))}
        }
        Text(tr("بيانات عملك محفوظة على جهازك. ربط Drive واستعادة النسخ من إعدادات التخزين.","Work data is saved on your device. Connect Drive and restore backups in storage settings."),style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
        HatchPrivacyLink(ar)
        if(busy)LinearProgressIndicator(Modifier.fillMaxWidth())
        if(message.isNotBlank())Text(message,style=MaterialTheme.typography.bodySmall)
    }
}
