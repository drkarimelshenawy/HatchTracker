package com.hatchtracker.app

import android.content.Context
import androidx.work.*
import com.google.android.gms.tasks.Tasks
import com.google.firebase.FirebaseApp
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.playintegrity.PlayIntegrityAppCheckProviderFactory
import javax.net.ssl.HttpsURLConnection
import java.net.URL
import java.util.concurrent.TimeUnit

/** Default FirebaseApp supplies app attestation; named Google Auth session supplies user identity.
 * No debug provider, service credential, Firestore account writes, or enforcement switch. */
internal object AccountAppAttestation {
    @Volatile private var installed=false
    @Synchronized fun install():Boolean{
        if(!BuildConfig.ACCOUNTS_REGISTRY||!AppCoreInstallation.configured())return false
        if(!installed)installed=runCatching{
            FirebaseAppCheck.getInstance(FirebaseApp.getInstance()).installAppCheckProviderFactory(PlayIntegrityAppCheckProviderFactory.getInstance())
            true
        }.getOrDefault(false)
        return installed
    }
    fun token():String{
        check(install())
        return Tasks.await(FirebaseAppCheck.getInstance(FirebaseApp.getInstance()).getAppCheckToken(false),30,TimeUnit.SECONDS).token.also{check(it.isNotBlank())}
    }
}

/** Short-lived authorization from the app-account action, not a migrated consent preference. */
internal object FreshAppAccountRegistration {
    private fun prefs(c:Context)=c.getSharedPreferences("ht-fresh-app-account-v2",Context.MODE_PRIVATE)
    @Synchronized fun start(c:Context,uid:String):Long {
        check(GoogleAccountSession.current(c)?.uid==uid)
        val p=prefs(c)
        val next=p.getLong("generation",0)+1
        check(p.edit().putString("uid",uid).putLong("generation",next).commit())
        return next
    }
    fun permits(c:Context,uid:String,generation:Long,deadline:Long):Boolean {
        val p=prefs(c)
        return AppAccountActionWindow.permits(
            currentUid=GoogleAccountSession.current(c)?.uid, expectedUid=uid,
            generation=generation, expectedGeneration=p.getLong("generation",0),
            actionUid=p.getString("uid",null), now=System.currentTimeMillis(), deadline=deadline
        )
    }
    @Synchronized fun stop(c:Context) {
        val p=prefs(c)
        check(p.edit().remove("uid").putLong("generation",p.getLong("generation",0)+1).commit())
        WorkManager.getInstance(c).cancelUniqueWork(RegisteredAccountWorker.NAME)
    }
}

/** Account registration only after a fresh app-account action; never gates local use or Drive. */
class RegisteredAccountWorker(c:Context,params:WorkerParameters):Worker(c,params){
    companion object{
        const val NAME="ht-gateway-account-report"
        // Deliberately different keys: any old work queued by a prior build is invalid.
        private const val ACTION_GENERATION="app-account-action-generation"
        private const val ACTION_DEADLINE="app-account-action-deadline"
        internal fun enqueueFromSignIn(c:Context,uid:String){
            if(!BuildConfig.ACCOUNTS_REGISTRY)return
            val generation=FreshAppAccountRegistration.start(c,uid)
            val deadline=System.currentTimeMillis()+AppAccountActionWindow.DURATION_MS
            WorkManager.getInstance(c).enqueueUniqueWork(NAME,ExistingWorkPolicy.REPLACE,
                OneTimeWorkRequestBuilder<RegisteredAccountWorker>()
                    .setInputData(workDataOf(ACTION_GENERATION to generation,ACTION_DEADLINE to deadline))
                    .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                    .setBackoffCriteria(BackoffPolicy.EXPONENTIAL,30,TimeUnit.SECONDS).build())
        }
    }
    override fun doWork():Result{
        val c=applicationContext
        if(!BuildConfig.ACCOUNTS_REGISTRY)return Result.success()
        val uid=GoogleAccountSession.current(c)?.uid?:return Result.success()
        val generation=inputData.getLong(ACTION_GENERATION,-1)
        val deadline=inputData.getLong(ACTION_DEADLINE,-1)
        if(generation<0||deadline<0)return Result.success()
        fun permitted()=!isStopped&&FreshAppAccountRegistration.permits(c,uid,generation,deadline)
        if(!permitted())return Result.success()
        val result=try{
            val identity=GoogleAccountSession.identityToken(c,uid)
            val attestation=AccountAppAttestation.token()
            if(!permitted())return Result.success()
            val connection=URL(AccountGatewayContract.ENDPOINT).openConnection() as HttpsURLConnection
            try{
                connection.instanceFollowRedirects=false
                connection.requestMethod="POST"
                connection.connectTimeout=10000;connection.readTimeout=15000
                connection.doOutput=true
                connection.setRequestProperty("Authorization","Bearer "+identity)
                connection.setRequestProperty("X-Firebase-AppCheck",attestation)
                connection.setRequestProperty("Content-Type","application/json")
                connection.setRequestProperty("Cache-Control","no-store")
                val payload=AccountGatewayContract.body(BuildConfig.VERSION_CODE).toByteArray(Charsets.UTF_8)
                connection.setFixedLengthStreamingMode(payload.size)
                if(!permitted())return Result.success()
                connection.outputStream.use{it.write(payload)}
                val code=connection.responseCode
                val response=(if(code in 200..299)connection.inputStream else connection.errorStream)?.use{input->
                    val bytes=ByteArray(4097);var n=0
                    while(n<bytes.size){val got=input.read(bytes,n,bytes.size-n);if(got<=0)break;n+=got}
                    if(n>4096)"" else String(bytes,0,n,Charsets.UTF_8)
                }.orEmpty()
                AccountGatewayContract.result(code,response)
            }finally{connection.disconnect()}
        }catch(_:Exception){AccountGatewayResult.RETRY}
        if(!permitted())return Result.success()
        return if(result==AccountGatewayResult.RETRY&&runAttemptCount<4)Result.retry() else Result.success()
    }
}
