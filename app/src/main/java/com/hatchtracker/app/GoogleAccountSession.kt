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
        runCatching{FreshAppAccountRegistration.stop(c)}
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
    val scope=rememberCoroutineScope()
    fun login(){
        busy=true;message=""
        scope.launch{
            try{
                val before=GoogleAccountSession.current(activity)?.uid
                val signed=GoogleAccountSession.signIn(activity)
                if(before!=null&&before!=signed.uid){
                    runCatching{FreshAppAccountRegistration.stop(activity)}
                    SmartStoragePrefs.unlink(activity)
                }
                account=signed
                SmartStoragePrefs.allowDiscovery(activity)
                if(BuildConfig.ACCOUNTS_REGISTRY){
                    // Only the explicit account button reaches this after a newly verified Google sign-in.
                    // Schedule best-effort delivery separately from Drive and the UI lifecycle.
                    runCatching{RegisteredAccountWorker.enqueueFromSignIn(activity,signed.uid)}
                }
                onContinue()
            }catch(e:CancellationException){throw e}
            catch(_:GetCredentialCancellationException){message=tr("تم إلغاء تسجيل الدخول.","Sign-in cancelled.")}
            catch(_:Exception){account=GoogleAccountSession.current(activity);message=tr("تعذر تسجيل الدخول. يمكنك المتابعة بدون حساب.","Sign-in unavailable. You can continue without an account.")}
            finally{busy=false}
        }
    }
    FormGroup(tr("حساب HatchTracker","HatchTracker account")){
        val active=account
        if(active!=null){
            Text(active.name.ifBlank{active.email},style=MaterialTheme.typography.titleLarge)
            Text(active.email,modifier=Modifier.fillMaxWidth(),style=MaterialTheme.typography.bodySmall.copy(textDirection=androidx.compose.ui.text.style.TextDirection.Ltr))
            if(onboarding)Button(enabled=!busy,onClick=onContinue,modifier=Modifier.fillMaxWidth()){Text(tr("متابعة","Continue"))}
            else HatchGoogleAccountAction(ar, switching=true, enabled=!busy&&GoogleAccountSession.available(), onSignIn=::login)
            OutlinedButton(enabled=!busy,onClick={
                busy=true;message=""
                scope.launch{
                    try{GoogleAccountSession.signOut(activity)}
                    catch(e:CancellationException){throw e}
                    catch(_:Exception){message=tr("تعذر إكمال تسجيل الخروج.","Sign-out could not be completed.")}
                    finally{account=GoogleAccountSession.current(activity);busy=false}
                }
            },modifier=Modifier.fillMaxWidth()){Text(tr("تسجيل الخروج","Sign out"))}
        }else{
            HatchGoogleAccountAction(ar, switching=false, enabled=!busy&&GoogleAccountSession.available(), onSignIn=::login)
            OutlinedButton(enabled=!busy,onClick=onContinue,modifier=Modifier.fillMaxWidth()){Text(tr("المتابعة بدون حساب","Continue without an account"))}
        }
        Text(tr("بيانات عملك محفوظة على جهازك. ربط Drive واستعادة النسخ من إعدادات التخزين.","Work data is saved on your device. Connect Drive and restore backups in storage settings."),style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
        HatchPrivacyLink(ar)
        if(busy)LinearProgressIndicator(Modifier.fillMaxWidth())
        if(message.isNotBlank())Text(message,style=MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun HatchGoogleAccountAction(ar:Boolean,switching:Boolean,enabled:Boolean,onSignIn:()->Unit) {
    fun tr(a:String,b:String)=if(ar)a else b
    if(BuildConfig.ACCOUNTS_REGISTRY) Text(
        tr("نستخدم اسمك وبريدك للتعريف بحساب HatchTracker وتقديم الدعم.","We use your name and email to identify your HatchTracker account and provide support."),
        style=MaterialTheme.typography.bodySmall,
        color=MaterialTheme.colorScheme.onSurfaceVariant
    )
    Button(enabled=enabled,onClick=onSignIn,modifier=Modifier.fillMaxWidth()){
        Text(when {
            switching && BuildConfig.ACCOUNTS_REGISTRY -> tr("تبديل حساب HatchTracker باستخدام Google","Switch HatchTracker account with Google")
            switching -> tr("تبديل حساب Google","Switch Google account")
            BuildConfig.ACCOUNTS_REGISTRY -> tr("إنشاء حساب HatchTracker أو الدخول باستخدام Google","Create or sign in to HatchTracker with Google")
            else -> tr("تسجيل الدخول باستخدام Google","Sign in with Google")
        })
    }
}
