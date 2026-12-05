package com.hatchtracker.app

import android.content.Context
import androidx.work.*
import com.google.android.gms.tasks.Tasks
import com.google.firebase.FirebaseApp
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.playintegrity.PlayIntegrityAppCheckProviderFactory
import org.json.JSONObject
import java.net.HttpURLConnection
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

internal enum class AccountGatewayResult(val state:String){
    ACCEPTED("accepted"), FRESH_CONSENT("fresh_consent_required"), DISABLED("disabled"), REJECTED("rejected"), RETRY("pending")
}
internal object AccountGatewayContract{
    const val ENDPOINT="https://appcore-poc.dr-karimelshenawy.workers.dev/api/v1/apps/hatchtracker/registered-account"
    fun body(version:Int,consent:Boolean):String{
        require(version in 1..2100000000)
        return JSONObject().put("versionCode",version).put("consent",consent).toString()
    }
    fun result(code:Int,body:String):AccountGatewayResult{
        val status=runCatching{JSONObject(body).optString("status")}.getOrDefault("")
        return when{
            code==200&&status in setOf("registered","already_registered")->AccountGatewayResult.ACCEPTED
            code==409&&status=="fresh_consent_required"->AccountGatewayResult.FRESH_CONSENT
            code==403||code==503&&status=="integration_disabled"->AccountGatewayResult.DISABLED
            code==408||code==429||code>=500->AccountGatewayResult.RETRY
            else->AccountGatewayResult.REJECTED
        }
    }
}

internal object AccountGatewayConsent{
    private fun p(c:Context)=c.getSharedPreferences("ht-account-gateway-v1",Context.MODE_PRIVATE)
    fun allowed(c:Context,uid:String):Boolean{
        val prefs=p(c)
        return AccountSharingChoice.permits(uid,prefs.getString("uid",null),prefs.getInt("policy",0),prefs.getBoolean("consent",false))
    }
    fun state(c:Context,uid:String?)=if(uid!=null&&p(c).getString("uid",null)==uid)p(c).getString("state","").orEmpty() else ""
    @Synchronized fun record(c:Context,uid:String,allow:Boolean){
        check(GoogleAccountSession.current(c)?.uid==uid)
        val prefs=p(c)
        val saved=prefs.edit().putString("uid",uid).putBoolean("consent",allow)
            .putInt("policy",AccountSharingChoice.INLINE_NOTICE).putString("state",if(allow)"pending" else "declined")
            .putLong("generation",prefs.getLong("generation",0)+1).remove("last").remove("version").commit()
        if(!saved&&allow)stop(c)
        if(!allow)cancel(c)
        check(saved)
    }
    fun generation(c:Context)=p(c).getLong("generation",0)
    @Synchronized fun update(c:Context,uid:String,generation:Long,result:AccountGatewayResult){
        if(!allowed(c,uid)||generation(c)!=generation)return
        check(p(c).edit().putString("state",result.state).putLong("last",System.currentTimeMillis())
            .putInt("version",BuildConfig.VERSION_CODE).commit())
    }
    fun due(c:Context,uid:String):Boolean{
        if(!allowed(c,uid)||state(c,uid)=="fresh_consent_required")return false
        val last=p(c).getLong("last",0)
        val now=System.currentTimeMillis()
        return p(c).getInt("version",0)!=BuildConfig.VERSION_CODE||now<last||now-last>=if(state(c,uid)=="accepted")86400000L else 300000L
    }
    @Synchronized fun stop(c:Context){
        check(p(c).edit().remove("uid").remove("consent").remove("policy").remove("state").remove("last").remove("version")
            .putLong("generation",p(c).getLong("generation",0)+1).commit())
        cancel(c)
    }
    private fun cancel(c:Context){runCatching{WorkManager.getInstance(c).cancelUniqueWork(RegisteredAccountWorker.NAME)}}
}

/** Independent, optional account reporting; failures never affect login or local data. */
class RegisteredAccountWorker(c:Context,params:WorkerParameters):Worker(c,params){
    companion object{
        const val NAME="ht-gateway-account-report"
        private const val DECISION_GENERATION="decision-generation"
        private const val DECISION_DEADLINE="decision-deadline"
        fun enqueue(c:Context,freshSignIn:Boolean=false){
            if(!freshSignIn||!BuildConfig.ACCOUNTS_REGISTRY)return
            val uid=GoogleAccountSession.current(c)?.uid?:return
            if(!AccountGatewayConsent.due(c,uid))return
            runCatching{
                val generation=AccountGatewayConsent.generation(c)
                val deadline=System.currentTimeMillis()+AccountSharingChoice.DECISION_WINDOW_MS
                WorkManager.getInstance(c).enqueueUniqueWork(NAME,ExistingWorkPolicy.REPLACE,
                    OneTimeWorkRequestBuilder<RegisteredAccountWorker>()
                        .setInputData(workDataOf(DECISION_GENERATION to generation,DECISION_DEADLINE to deadline))
                        .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                        .setBackoffCriteria(BackoffPolicy.EXPONENTIAL,30,TimeUnit.SECONDS).build())
            }
        }
    }
    override fun doWork():Result{
        val c=applicationContext
        if(!BuildConfig.ACCOUNTS_REGISTRY)return Result.success()
        val uid=GoogleAccountSession.current(c)?.uid?:return Result.success()
        val generation=inputData.getLong(DECISION_GENERATION,-1)
        val deadline=inputData.getLong(DECISION_DEADLINE,-1)
        if(generation<0||deadline<0)return Result.success()
        fun permitted()=AccountSharingChoice.isFresh(System.currentTimeMillis(),deadline)&&!isStopped&&GoogleAccountSession.current(c)?.uid==uid&&AccountGatewayConsent.allowed(c,uid)&&AccountGatewayConsent.generation(c)==generation
        if(!permitted()||AccountGatewayConsent.state(c,uid)=="fresh_consent_required")return Result.success()
        val result=try{
            val identity=GoogleAccountSession.identityToken(c,uid)
            val attestation=AccountAppAttestation.token()
            if(!permitted())return Result.success()
            val connection=URL(AccountGatewayContract.ENDPOINT).openConnection() as HttpURLConnection
            try{
                connection.instanceFollowRedirects=false
                connection.requestMethod="POST"
                connection.connectTimeout=10000;connection.readTimeout=15000
                connection.doOutput=true
                connection.setRequestProperty("Authorization","Bearer "+identity)
                connection.setRequestProperty("X-Firebase-AppCheck",attestation)
                connection.setRequestProperty("Content-Type","application/json")
                connection.setRequestProperty("Cache-Control","no-store")
                val payload=AccountGatewayContract.body(BuildConfig.VERSION_CODE,true).toByteArray(Charsets.UTF_8)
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
        AccountGatewayConsent.update(c,uid,generation,result)
        return if(result==AccountGatewayResult.RETRY&&runAttemptCount<4)Result.retry() else Result.success()
    }
}
