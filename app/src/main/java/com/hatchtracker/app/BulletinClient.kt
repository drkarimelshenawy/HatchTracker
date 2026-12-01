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

internal data class Bulletin(val revision:Long,val active:Boolean,val title:String,val body:String)
internal object BulletinContract{
    fun parse(raw:String):Bulletin{
        val f=JSONObject(raw).getJSONObject("fields")
        require(f.keys().asSequence().toSet()==setOf("appId","title","body","active","revision","updatedAt"))
        fun text(k:String)=f.getJSONObject(k).getString("stringValue")
        require(text("appId")=="hatchtracker")
        val title=text("title");val body=text("body")
        val revision=f.getJSONObject("revision").getString("integerValue").toLong()
        require(title.isNotBlank()&&title.length<=100&&body.isNotBlank()&&body.length<=1000&&revision>0)
        java.time.Instant.parse(f.getJSONObject("updatedAt").getString("timestampValue"))
        return Bulletin(revision,f.getJSONObject("active").getBoolean("booleanValue"),title,body)
    }
}
internal class BulletinClient(context:Context){
    private val prefs=context.getSharedPreferences("appcore-bulletin",Context.MODE_PRIVATE)
    fun fetch():Bulletin? {
        if(!AppCoreInstallation.configured())return null
        val collection=if(BuildConfig.APPCORE_PILOT)"pilotBulletins" else "publicBulletins"
        val c=URL("https://firestore.googleapis.com/v1/projects/appcore-2026/databases/(default)/documents/"+collection+"/hatchtracker").openConnection() as HttpURLConnection
        try{
            c.instanceFollowRedirects=false;c.connectTimeout=6000;c.readTimeout=6000;c.useCaches=false
            if(c.responseCode!=200)return null
            val raw=c.inputStream.use{i->val out=java.io.ByteArrayOutputStream();val b=ByteArray(4096);while(true){val n=i.read(b);if(n<0)break;require(out.size()+n<=16384);out.write(b,0,n)};out.toString("UTF-8")}
            val value=BulletinContract.parse(raw)
            val old=prefs.getLong(collection+"-revision",0)
            require(value.revision>=old)
            if(value.revision==old)require(prefs.getString(collection+"-payload",raw)==raw)
            check(prefs.edit().putLong(collection+"-revision",value.revision).putString(collection+"-payload",raw).commit())
            return value.takeIf{it.active}
        }finally{c.disconnect()}
    }
}
@Composable fun BulletinBanner(ar:Boolean){
    val ctx=LocalContext.current
    var current by remember{mutableStateOf<Bulletin?>(null)}
    var dismissed by remember{mutableLongStateOf(0)}
    LaunchedEffect(Unit){
        dismissed=ctx.getSharedPreferences("appcore-bulletin",Context.MODE_PRIVATE).getLong("dismissed-"+BuildConfig.APPCORE_PILOT,0)
        while(true){
            current=withContext(Dispatchers.IO){runCatching{BulletinClient(ctx).fetch()}.getOrNull()}
            delay(15*60*1000L)
        }
    }
    current?.takeIf{it.revision>dismissed}?.let{b->
        OutlinedCard(Modifier.fillMaxWidth()){Column(Modifier.padding(12.dp)){
            Text(b.title,style=MaterialTheme.typography.titleMedium)
            Text(b.body)
            TextButton(onClick={dismissed=b.revision;ctx.getSharedPreferences("appcore-bulletin",Context.MODE_PRIVATE).edit().putLong("dismissed-"+BuildConfig.APPCORE_PILOT,b.revision).apply()}){Text(if(ar)"إغلاق" else "Dismiss")}
        }}
    }
}
