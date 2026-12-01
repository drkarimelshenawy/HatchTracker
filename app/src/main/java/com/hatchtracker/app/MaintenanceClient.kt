package com.hatchtracker.app
import android.content.Context
import java.net.URL
import java.net.HttpURLConnection
import org.json.JSONObject
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.*

internal data class MaintenancePolicy(val revision:Long,val expiresAt:Long,val maintenance:Boolean)
internal object MaintenanceContract{
    fun decodeFirestore(raw:String):String{
        val f=JSONObject(raw).getJSONObject("fields")
        require(f.keys().asSequence().toSet()==setOf("schemaVersion","projectId","platform","revision","expiresAt","maintenance","flags"))
        fun n(k:String)=f.getJSONObject(k).getString("integerValue").toLong()
        fun s(k:String)=f.getJSONObject(k).getString("stringValue")
        val flags=f.getJSONObject("flags").getJSONObject("mapValue").optJSONObject("fields")?:JSONObject()
        return JSONObject().put("schemaVersion",n("schemaVersion")).put("projectId",s("projectId")).put("platform",s("platform")).put("revision",n("revision")).put("expiresAt",n("expiresAt")).put("maintenance",f.getJSONObject("maintenance").getBoolean("booleanValue")).put("flags",flags).toString()
    }
    fun parse(raw:String,now:Long):MaintenancePolicy{
        val j=JSONObject(raw)
        require(j.keys().asSequence().toSet()==setOf("schemaVersion","projectId","platform","revision","expiresAt","maintenance","flags"))
        require(j.getInt("schemaVersion")==1&&j.getString("projectId")=="hatchtracker"&&j.getString("platform")=="android")
        val revision=j.getLong("revision");val expiry=j.getLong("expiresAt")
        require(revision>0&&expiry>now&&expiry<=now+86400000L)
        require(j.getJSONObject("flags").length()==0){"HatchTracker does not use feature flags"}
        return MaintenancePolicy(revision,expiry,j.getBoolean("maintenance"))
    }
}
class MaintenanceClient(context:Context){
    private val prefs=context.getSharedPreferences("maintenance-v1-"+BuildConfig.APPCORE_PILOT,Context.MODE_PRIVATE)
    internal fun read():MaintenancePolicy?{
        if(!AppCoreInstallation.configured())return null
        val now=System.currentTimeMillis()
        val cached=runCatching{MaintenanceContract.parse(prefs.getString("payload","").orEmpty(),now)}.getOrNull()
        return try{
            val collection=if(BuildConfig.APPCORE_PILOT)"pilotConfigs" else "publicConfigs"
            val c=URL("https://firestore.googleapis.com/v1/projects/appcore-2026/databases/(default)/documents/"+collection+"/hatchtracker_android").openConnection() as HttpURLConnection
            try{
                c.instanceFollowRedirects=false;c.connectTimeout=5000;c.readTimeout=5000;c.useCaches=false
                if(c.responseCode!=200)throw java.io.IOException("Config unavailable")
                val document=c.inputStream.use{i->val out=java.io.ByteArrayOutputStream();val b=ByteArray(4096);while(true){val n=i.read(b);if(n<0)break;require(out.size()+n<=32768);out.write(b,0,n)};out.toString("UTF-8")}
                val raw=MaintenanceContract.decodeFirestore(document)
                val value=MaintenanceContract.parse(raw,now)
                val previous=prefs.getLong("revision",0)
                require(value.revision>=previous)
                if(value.revision==previous&&cached!=null)require(value==cached)
                prefs.edit().putLong("revision",value.revision).putString("payload",raw).apply()
                value
            }finally{c.disconnect()}
        }catch(e:Exception){cached}
    }
}
@Composable fun MaintenanceBanner(ar:Boolean){
    val ctx=LocalContext.current
    var active by remember{mutableStateOf(false)}
    LaunchedEffect(Unit){
        val client=MaintenanceClient(ctx)
        while(true){
            val policy=withContext(Dispatchers.IO){client.read()}
            active=policy?.maintenance==true
            val remaining=policy?.let{(it.expiresAt-System.currentTimeMillis()).coerceAtLeast(1000L)}?:300000L
            delay(minOf(300000L,remaining))
            if(policy!=null&&policy.expiresAt<=System.currentTimeMillis())active=false
        }
    }
    if(active)OutlinedCard(Modifier.fillMaxWidth()){Column(Modifier.padding(12.dp)){
        Text(if(ar)"تنويه صيانة" else "Maintenance notice",style=MaterialTheme.typography.titleMedium)
        Text(if(ar)"توجد صيانة بخدمات التطبيق. يمكنك الاستمرار في استخدام بياناتك المحلية." else "App services are undergoing maintenance. Local data remains available.")
    }}
}
