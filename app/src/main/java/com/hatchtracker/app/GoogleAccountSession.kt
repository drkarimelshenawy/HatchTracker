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
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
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
        SmartStoragePrefs.unlink(c)
        if(available())auth(c).signOut()
        CredentialManager.create(c).clearCredentialState(ClearCredentialStateRequest())
    }
    /** Only activated after the privacy policy and server rules are approved.
     * The authenticated subject/email must be verified again in Firestore rules. */
    suspend fun register(c:Context,account:Account){
        check(BuildConfig.ACCOUNTS_REGISTRY)
        withContext(Dispatchers.IO){
            check(current(c)?.uid==account.uid){"Account changed"}
            val user=auth(c).currentUser?:error("No verified account")
            val claims=Tasks.await(user.getIdToken(true),20,TimeUnit.SECONDS).claims
            check(user.uid==account.uid&&claims["email_verified"]==true&&claims["email"]==account.email){"Verified email unavailable"}
            val verifiedName=(claims["name"] as? String).orEmpty()
            val db=FirebaseFirestore.getInstance(app(c))
            val ref=db.collection("registeredAccounts").document("hatchtracker").collection("items").document(account.uid)
            Tasks.await(db.runTransaction{tx->
                val before=tx.get(ref)
                val fields=mutableMapOf<String,Any>("email" to account.email,"displayName" to verifiedName,
                    "platform" to "android","versionCode" to BuildConfig.VERSION_CODE,"lastSeen" to FieldValue.serverTimestamp())
                if(!before.exists())fields["firstSeen"]=FieldValue.serverTimestamp()
                if(before.exists())tx.update(ref,fields) else tx.set(ref,fields)
                Unit
            },25,TimeUnit.SECONDS)
        }
    }
    suspend fun deleteRegistration(c:Context,account:Account){
        check(BuildConfig.ACCOUNTS_REGISTRY)
        withContext(Dispatchers.IO){
            check(current(c)?.uid==account.uid){"Account changed"}
            Tasks.await(FirebaseFirestore.getInstance(app(c)).collection("registeredAccounts").document("hatchtracker").collection("items").document(account.uid).delete(),25,TimeUnit.SECONDS)
        }
    }
}
@Composable internal fun AccountPanel(activity:ComponentActivity,ar:Boolean,onContinue:()->Unit,onboarding:Boolean=true){
    fun tr(a:String,b:String)=if(ar)a else b
    var account by remember{mutableStateOf(GoogleAccountSession.current(activity))}
    var busy by remember{mutableStateOf(false)}
    var message by remember{mutableStateOf("")}
    var confirm by remember{mutableStateOf(false)}
    var deleteConfirm by remember{mutableStateOf(false)}
    var registryConfirm by remember{mutableStateOf(false)}
    val scope=rememberCoroutineScope()
    fun login(){
        busy=true;message=""
        scope.launch{try{
            val signed=GoogleAccountSession.signIn(activity)
            account=signed
            SmartStoragePrefs.allowDiscovery(activity)
            if(BuildConfig.ACCOUNTS_REGISTRY){
                try{GoogleAccountSession.register(activity,signed)}
                catch(e:CancellationException){throw e}
                catch(_:Exception){message=tr("تم تسجيل الدخول. تعذر تحديث بيانات الحساب؛ يمكنك المتابعة.","Signed in. Account details could not be refreshed; you can continue.");return@launch}
            }
            onContinue()
        }catch(e:CancellationException){throw e}
        catch(_:GetCredentialCancellationException){message=tr("تم إلغاء تسجيل الدخول.","Sign-in cancelled.")}
        catch(_:Exception){account=GoogleAccountSession.current(activity);message=tr("تعذر تسجيل الدخول. يمكنك المتابعة محليًا.","Sign-in unavailable. You can continue locally.")}
        finally{busy=false}}
    }
    FormGroup(tr("طريقة الدخول","Sign-in method")){
        if(account!=null){
            Text(account!!.name.ifBlank{account!!.email},style=MaterialTheme.typography.titleLarge)
            Text(account!!.email,modifier=Modifier.fillMaxWidth(),style=MaterialTheme.typography.bodySmall.copy(textDirection=androidx.compose.ui.text.style.TextDirection.Ltr))
            if(onboarding)Button(enabled=!busy,onClick=onContinue,modifier=Modifier.fillMaxWidth()){Text(tr("متابعة","Continue"))}
            OutlinedButton(enabled=!busy,onClick={busy=true;scope.launch{try{GoogleAccountSession.signOut(activity)}catch(e:CancellationException){throw e}catch(_:Exception){message=tr("تم طلب الخروج؛ تعذر مسح حالة مزود الحساب.","Signed out requested; provider state could not be cleared.")}finally{account=GoogleAccountSession.current(activity);busy=false}}},modifier=Modifier.fillMaxWidth()){Text(tr("تسجيل الخروج / تغيير الحساب","Sign out / change account"))}
            if(BuildConfig.ACCOUNTS_REGISTRY&&!onboarding){
                var privacy by remember{mutableStateOf(false)}
                TextButton(onClick={privacy=!privacy}){Text(tr("الخصوصية والبيانات","Privacy and data"))}
                if(privacy){
                    TextButton(enabled=!busy,onClick={deleteConfirm=true}){Text(tr("حذف بيانات حسابي","Delete my account details"))}
                    TextButton(enabled=!busy,onClick={registryConfirm=true}){Text(tr("تحديث بيانات الحساب","Refresh account details"))}
                }
            }
        }else{
            Text(tr("استخدم حساب Google لاقتراح بيانات ملفك المهني، أو تابع بدون حساب.","Use Google to suggest your professional profile, or continue without an account."),style=MaterialTheme.typography.bodyMedium)
            Button(enabled=!busy&&GoogleAccountSession.available(),onClick={confirm=true},modifier=Modifier.fillMaxWidth()){Text(tr("تسجيل الدخول باستخدام Google","Sign in with Google"))}
            OutlinedButton(enabled=!busy,onClick=onContinue,modifier=Modifier.fillMaxWidth()){Text(tr("المتابعة بدون حساب","Continue without an account"))}
            if(!GoogleAccountSession.available())Text(tr("تسجيل Google يحتاج إعداد الاتصال المعتمد؛ الوضع المحلي متاح.","Google sign-in requires the approved connection configuration; local mode is available."),style=MaterialTheme.typography.bodySmall)
        }
        Text(tr("بيانات العمل تبقى على هذا الجهاز. تغيير الحساب لا يبدل مساحة العمل أو يستعيد الملفات تلقائيًا.","Workspace data remains on this device. Switching accounts does not switch workspaces or automatically restore files."),style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
        if(busy)LinearProgressIndicator(Modifier.fillMaxWidth())
        if(message.isNotBlank())Text(message,style=MaterialTheme.typography.bodySmall)
    }
    if(registryConfirm)AlertDialog(onDismissRequest={registryConfirm=false},title={Text(tr("تحديث بيانات الحساب؟","Refresh account details?"))},text={Text(tr("سيتم تحديث اسمك وبريدك وإصدار التطبيق وتاريخ التسجيل في خدمة الحسابات. لن تُرسل سجلات العمل أو المرفقات.","Your name, verified email, app version and registration date are updated in the account service. Work records and attachments are not sent."))},confirmButton={TextButton(enabled=!busy,onClick={registryConfirm=false;val selected=account?:return@TextButton;busy=true;scope.launch{try{GoogleAccountSession.register(activity,selected);message=tr("تم تحديث تسجيل الحساب.","Account registration updated.")}catch(e:CancellationException){throw e}catch(_:Exception){message=tr("تعذر تأكيد تسجيل الحساب.","Account registration unconfirmed.")}finally{busy=false}}}){Text(tr("موافقة وتسجيل","Agree & register"))}},dismissButton={TextButton(onClick={registryConfirm=false}){Text(tr("إلغاء","Cancel"))}})
    if(deleteConfirm)AlertDialog(onDismissRequest={deleteConfirm=false},title={Text(tr("حذف سجل الحساب؟","Delete account record?"))},text={Text(tr("ستُحذف بيانات حساب التطبيق وسيتم تسجيل خروجك. ستظل سجلات عملك وحساب Google محفوظة. تسجيل الدخول مجددًا قد ينشئ بيانات حساب جديدة.","Your app account details will be removed and you will be signed out. Work records and your Google account remain. Signing in again may create new account details."))},confirmButton={TextButton(enabled=!busy,onClick={deleteConfirm=false;val selected=account?:return@TextButton;busy=true;scope.launch{try{GoogleAccountSession.deleteRegistration(activity,selected);GoogleAccountSession.signOut(activity);message=tr("تم حذف سجل الحساب.","Account record deleted.")}catch(e:CancellationException){throw e}catch(_:Exception){message=tr("تعذر تأكيد العملية؛ تحقق قبل إعادة المحاولة.","Operation unconfirmed; verify before retrying.")}finally{account=GoogleAccountSession.current(activity);busy=false}}}){Text(tr("حذف وتسجيل الخروج","Delete & sign out"))}},dismissButton={TextButton(onClick={deleteConfirm=false}){Text(tr("إلغاء","Cancel"))}})
    if(confirm)AlertDialog(onDismissRequest={confirm=false},title={Text(tr("استخدام حساب Google","Use your Google account"))},text={Text(if(BuildConfig.ACCOUNTS_REGISTRY)tr("خصص ملفك الشخصي باستخدام Google. تُحفظ بيانات حسابك (الاسم والبريد والإصدار وتاريخ الدخول) في خدمة الحسابات، دون إرسال سجلات عملك أو مرفقاتك. يمكنك المتابعة بدون حساب.","Personalize your profile with Google. Your name, email, app version and sign-in time are stored in the account service, without sending work records or attachments. You can continue without an account.") else tr("سيُستخدم حساب Google لتعريفك واقتراح بيانات الملف المهني. لا تمنح العملية صلاحية Gmail أو Drive.","Google identifies your account and suggests profile details. This does not grant Gmail or Drive access."))},confirmButton={TextButton(onClick={confirm=false;login()}){Text(tr("متابعة","Continue"))}},dismissButton={TextButton(onClick={confirm=false}){Text(tr("إلغاء","Cancel"))}})
}
