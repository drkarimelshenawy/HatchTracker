package com.hatchtracker.app

import android.accounts.Account
import android.content.Context
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.auth.api.identity.ClearTokenRequest
import com.google.android.gms.common.api.Scope
import com.google.android.gms.tasks.Tasks
import org.json.JSONObject
import org.json.JSONArray
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest
import java.time.Instant
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.TimeUnit

internal class DriveConsentRequired:IOException("Drive permission required")
internal class SmartStorageConflict:IOException("Conflicting changes; copies retained")
internal object DriveAuthorization {
    const val SCOPE="https://www.googleapis.com/auth/drive.file"
    fun request(c:Context,a:GoogleAccountSession.Account):AuthorizationResult{
        check(GoogleAccountSession.current(c)?.uid==a.uid)
        return try{Tasks.await(Identity.getAuthorizationClient(c).authorize(AuthorizationRequest.builder()
            .setAccount(Account(a.email,"com.google")).setRequestedScopes(listOf(Scope(SCOPE))).build()),30,TimeUnit.SECONDS)}
        catch(e:java.util.concurrent.ExecutionException){val cause=e.cause;if(cause is com.google.android.gms.common.api.ApiException)throw DriveAuthorizationFailure(cause.statusCode);throw e}
        catch(e:com.google.android.gms.common.api.ApiException){throw DriveAuthorizationFailure(e.statusCode)}
    }
    fun grantedToken(result:AuthorizationResult):String{
        if(result.hasResolution())throw DriveConsentRequired()
        if(!result.grantedScopes.contains(SCOPE))throw DriveConsentRequired()
        return result.accessToken?.takeIf{it.isNotBlank()}?:throw DriveConsentRequired()
    }
    fun token(c:Context,a:GoogleAccountSession.Account)=grantedToken(request(c,a))
    fun renew(c:Context,a:GoogleAccountSession.Account,rejected:String):String{
        check(GoogleAccountSession.current(c)?.uid==a.uid)
        try{Tasks.await(Identity.getAuthorizationClient(c).clearToken(ClearTokenRequest.Builder().setToken(rejected).build()),30,TimeUnit.SECONDS)}
        catch(e:java.util.concurrent.ExecutionException){val cause=e.cause;if(cause is com.google.android.gms.common.api.ApiException)throw DriveAuthorizationFailure(cause.statusCode);throw e}
        return token(c,a)
    }
}

/** Only app-authorized files. Immutable uploads, server checksum verification, no blind overwrite.
 * Account is rechecked before network operations; no OAuth token is persisted. */
internal class DriveSmartStorage(private val c:Context,private val account:GoogleAccountSession.Account,private var token:String){
    companion object{
        private const val API="https://www.googleapis.com/drive/v3"
        private const val UPLOAD="https://www.googleapis.com/upload/drive/v3"
        private const val FOLDER="application/vnd.google-apps.folder"
        private const val FIELDS="id,name,mimeType,parents,appProperties,modifiedTime,size,md5Checksum,trashed,capabilities(canListChildren,canAddChildren)"
        fun open(c:Context):DriveSmartStorage{
            val account=GoogleAccountSession.current(c)?:throw DriveConsentRequired()
            return openAuthorized(c,account,DriveAuthorization.token(c,account))
        }
        fun openAuthorized(c:Context,account:GoogleAccountSession.Account,token:String):DriveSmartStorage{
            check(GoogleAccountSession.current(c)?.uid==account.uid&&token.isNotBlank())
            return DriveSmartStorage(c,account,token).also{it.verifyAccount()}
        }
    }
    private fun active(){check(GoogleAccountSession.current(c)?.uid==account.uid){"Google account changed"}}
    private fun renew(){
        active();token=DriveAuthorization.renew(c,account,token)
        // Confirm the new token belongs to the same account before any replay.
        try{verifyAccountRaw()}catch(e:DriveTokenExpired){throw DriveAuthorizationFailure(401)}
    }
    private fun <T> safe(action:()->T):T=DriveRecovery.execute(::renew,action=action)
    private val journal get()=c.getSharedPreferences("ht-drive-create-v1",Context.MODE_PRIVATE)
    private fun stableId(parent:String,name:String):String{
        active()
        val key=DriveRecovery.key(account.uid,parent,name)
        return journal.getString(key,null)?:run{
            val id=json(API+"/files/generateIds?count=1&space=drive&type=files").getJSONArray("ids").getString(0)
            require(id.matches(Regex("[A-Za-z0-9_-]{1,256}")))
            check(journal.edit().putString(key,id).commit())
            id
        }
    }
    private fun existingId(id:String):JSONObject?=try{get(id)}catch(e:DriveServiceFailure){if(e.status==404)null else throw e}
    private fun checkIdentity(f:JSONObject,id:String,parent:String,name:String,mime:String,properties:JSONObject):JSONObject{
        val actualParent=if(parent=="root")get("root").getString("id") else parent
        val parents=f.optJSONArray("parents")?:throw SmartStorageConflict()
        if(f.optString("id")!=id||f.optString("name")!=name||f.optString("mimeType")!=mime||f.optBoolean("trashed")||(0 until parents.length()).none{parents.optString(it)==actualParent}||properties.keys().asSequence().any{prop(f,it)!=properties.getString(it)})throw SmartStorageConflict()
        return f
    }
    private fun encode(s:String)=URLEncoder.encode(s,"UTF-8")
    private fun q(s:String)="'"+s.replace("\\","\\\\").replace("'","\\'")+"'"
    private fun connect(url:String,method:String):HttpURLConnection{
        active()
        val parsed=URL(url)
        require(parsed.protocol=="https"&&parsed.host in setOf("www.googleapis.com","content.googleapis.com"))
        return (parsed.openConnection() as HttpURLConnection).apply{
            requestMethod=method;instanceFollowRedirects=false;connectTimeout=25000;readTimeout=60000
            setRequestProperty("Authorization","Bearer "+token)
            setRequestProperty("Accept","application/json")
        }
    }
    private fun requireSuccess(h:HttpURLConnection){
        val code=h.responseCode
        if(code !in 200..299){
            val body=h.errorStream?.use{input->val buf=ByteArray(16384);var n=0;while(n<buf.size){val read=input.read(buf,n,buf.size-n);if(read<=0)break;n+=read};String(buf,0,n,Charsets.UTF_8)}.orEmpty()
            throw StorageReliability.error(code,body)
        }
    }
    private fun response(h:HttpURLConnection):JSONObject{
        requireSuccess(h)
        val body=h.inputStream.bufferedReader(Charsets.UTF_8).use{it.readText()}
        return JSONObject(body)
    }
    private fun json(url:String,body:JSONObject?=null):JSONObject=if(body==null)safe{jsonRaw(url)}else jsonRaw(url,body)
    private fun jsonRaw(url:String,body:JSONObject?=null):JSONObject{
        val h=connect(url,if(body==null)"GET" else "POST")
        try{
            if(body!=null){val bytes=body.toString().toByteArray(Charsets.UTF_8);h.doOutput=true;h.setRequestProperty("Content-Type","application/json; charset=UTF-8");h.setFixedLengthStreamingMode(bytes.size);h.outputStream.use{it.write(bytes)}}
            return response(h)
        }finally{h.disconnect()}
    }
    private fun verifyAccount(){safe{verifyAccountRaw()}}
    private fun verifyAccountRaw(){
        val user=jsonRaw(API+"/about?fields="+encode("user(emailAddress)")).getJSONObject("user")
        if(!user.optString("emailAddress").equals(account.email,true))throw DriveAccountMismatch()
    }
    private fun list(query:String):List<JSONObject>{
        val out=mutableListOf<JSONObject>();var page:String?=null;var count=0
        do{
            check(++count<=100){"Drive listing too large"}
            val v=json(API+"/files?spaces=drive&pageSize=100&q="+encode("trashed = false and ("+query+")")+"&fields="+encode("nextPageToken,incompleteSearch,files("+FIELDS+")")+(page?.let{"&pageToken="+encode(it)}?:""))
            check(!v.optBoolean("incompleteSearch")){"Incomplete Drive listing"}
            val a=v.optJSONArray("files")?:JSONArray()
            for(i in 0 until a.length())out.add(a.getJSONObject(i))
            page=v.optString("nextPageToken").ifBlank{null}
        }while(page!=null)
        return out
    }
    private fun get(id:String)=json(API+"/files/"+encode(id)+"?fields="+encode(FIELDS))
    private fun prop(f:JSONObject,key:String)=f.optJSONObject("appProperties")?.optString(key).orEmpty()
    private fun childFolders(parent:String,name:String)=list(q(parent)+" in parents and name = "+q(name)+" and mimeType = "+q(FOLDER))
    private fun createFolder(parent:String,name:String,marker:String,star:Boolean=false):JSONObject{
        val id=stableId(parent,name)
        val properties=JSONObject().put("htFolder",marker)
        val body=JSONObject().put("id",id).put("name",name).put("mimeType",FOLDER).put("parents",JSONArray().put(parent))
            .put("appProperties",properties)
        if(star)body.put("starred",true).put("folderColorRgb","#16a765").put("description","HatchTracker work files and backups. Keep this folder to restore your data.")
        return safe{
            val found=existingId(id)?:try{json(API+"/files?fields="+encode(FIELDS),body)}catch(e:DriveServiceFailure){if(e.status==409)existingId(id)?:throw e else throw e}
            checkIdentity(found,id,parent,name,FOLDER,properties)
        }
    }
    private fun one(items:List<JSONObject>):JSONObject?{
        if(items.size>1)throw SmartStorageConflict()
        return items.firstOrNull()
    }
    data class Root(val id:String,val path:String)
    private fun roots():List<Root>{
        val myRoot="root"
        val direct=one(childFolders(myRoot,"HatchTracker"))
        val docs=childFolders(myRoot,"Documents")
        val fallback=one(docs.flatMap{childFolders(it.getString("id"),"HatchTracker")})
        val marked=list("mimeType = "+q(FOLDER)+" and appProperties has { key='htFolder' and value='root' }")
        val candidates=(listOfNotNull(direct,fallback)+marked).distinctBy{it.getString("id")}
        return candidates.map{known->
            val id=known.getString("id")
            val path=when(id){direct?.optString("id")->"My Drive/HatchTracker";fallback?.optString("id")->"My Drive/Documents/HatchTracker";else->"Google Drive/"+known.optString("name","HatchTracker")}
            Root(id,path)
        }
    }
    private fun root(create:Boolean):Root?{
        val known=roots().firstOrNull()
        if(known!=null||!create)return known
        val made=createFolder("root","HatchTracker","root",true)
        return Root(made.getString("id"),"My Drive/HatchTracker")
    }
    private fun sub(root:Root,name:String,create:Boolean):String?{
        val existing=one(childFolders(root.id,name))
        return existing?.getString("id")?:if(create)createFolder(root.id,name,name.lowercase(java.util.Locale.ROOT)).getString("id") else null
    }
    fun location():String?=root(false)?.path
    fun folderLink():String?=root(false)?.let{"https://drive.google.com/drive/folders/"+encode(it.id)}
    fun ensureLayout():Root{
        val root=root(true)?:error("Drive folder unavailable")
        listOf("Data","Attachments","Backups","Exports").forEach{sub(root,it,true)}
        return root
    }
    /** Explicit connect verifies a fixed, non-personal marker by upload and actual download.
     * Existing marker is reused, never overwritten. No work data is used by this probe. */
    fun verifyLayout(create:Boolean):Root?{
        val root=root(create)?:return null
        fun writable(id:String){
            val f=get(id);val caps=f.optJSONObject("capabilities")?:throw DriveServiceFailure(DriveFailureKind.FORBIDDEN)
            if(!StorageReliability.canWriteFolder(caps.optBoolean("canListChildren"),caps.optBoolean("canAddChildren"),f.optBoolean("trashed")))throw DriveServiceFailure(DriveFailureKind.FORBIDDEN)
        }
        writable(root.id)
        val folders=listOf("Data","Attachments","Backups","Exports").associateWith{name->
            (sub(root,name,create)?:return null).also{writable(it)}
        }
        val parent=folders.getValue("Backups")
        val marker="HatchTracker-Connection-v1.txt"
        val expected="HatchTracker connection verification v1\n".toByteArray(Charsets.UTF_8)
        val existing=one(list(q(parent)+" in parents and name = "+q(marker)))
        val id=if(existing!=null){
            if(prop(existing,"htKind")!="connection"||existing.optString("size").toLongOrNull()!=expected.size.toLong())throw SmartStorageConflict()
            existing.getString("id")
        }else{
            if(!create)return null
            val tmp=File.createTempFile("ht-connection-", ".txt",c.cacheDir)
            try{tmp.writeBytes(expected);upload(parent,marker,JSONObject().put("htKind","connection"),tmp,"text/plain").getString("id")}finally{tmp.delete()}
        }
        safe{
        val h=connect(API+"/files/"+encode(id)+"?alt=media","GET")
        try{
            requireSuccess(h)
            val read=h.inputStream.use{input->val bytes=ByteArray(expected.size+1);var n=0;while(n<bytes.size){val got=input.read(bytes,n,bytes.size-n);if(got<=0)break;n+=got};bytes.copyOf(n)}
            if(!read.contentEquals(expected))throw SmartStorageConflict()
        }finally{h.disconnect()}
        }
        active()
        return root
    }
    private fun archiveEntries(parent:String,kind:String,path:String):List<SmartBackupEntry>{
        val all=list(q(parent)+" in parents and appProperties has { key='htKind' and value="+q(kind)+" }")
        return all.map{f->
            val name=f.getString("name")
            require(name.endsWith(".htb"))
            SmartBackupEntry(f.getString("id"),name,runCatching{Instant.parse(f.getString("modifiedTime")).toEpochMilli()}.getOrDefault(0),path,true,
                prop(f,"htRev").ifBlank{null},prop(f,"htHash").ifBlank{null},account.uid)
        }.sortedByDescending{it.modified}
    }
    fun backups():List<SmartBackupEntry>{
        return roots().flatMap{root->sub(root,"Backups",false)?.let{archiveEntries(it,"backup",root.path+"/Backups")}.orEmpty()}.distinctBy{it.id}
    }
    data class Revision(val entry:SmartBackupEntry,val parents:List<String>)
    fun revisions():List<Revision>{
        return roots().flatMap{root->
        val data=sub(root,"Data",false)?:return@flatMap emptyList()
        archiveEntries(data,"sync",root.path+"/Data").map{entry->
            val meta=get(entry.id)
            require(entry.revision?.matches(Regex("[a-f0-9-]{36}"))==true&&entry.hash?.matches(Regex("[a-f0-9]{64}"))==true)
            Revision(entry,(listOf(prop(meta,"htParent"))+(2..16).map{prop(meta,"htParent"+it)}).filter{it.isNotBlank()})
        }}.distinctBy{it.entry.id}
    }
    private fun md5(file:File):String=file.inputStream().use{i->
        val digest=MessageDigest.getInstance("MD5");val buf=ByteArray(32768)
        while(true){val n=i.read(buf);if(n<0)break;digest.update(buf,0,n)}
        digest.digest().joinToString(""){"%02x".format(it.toInt() and 255)}
    }
    private fun checkUploaded(id:String,file:File):JSONObject{
        val f=get(id)
        check(!f.optBoolean("trashed")&&f.optString("size").toLongOrNull()==file.length()&&f.optString("md5Checksum")==md5(file)){"Drive checksum mismatch"}
        return f
    }
    private fun upload(parent:String,name:String,properties:JSONObject,file:File,mime:String="application/octet-stream"):JSONObject{
        // Caller serializes writes. A matching immutable file is checked before any create.
        val existing=one(list(q(parent)+" in parents and name = "+q(name)))
        if(existing!=null){return checkIdentity(existing,existing.getString("id"),parent,name,mime,properties)}
        val id=stableId(parent,name)
        return safe{
            // Recover a completed create by its reserved ID, including after lost responses or process death.
            val found=existingId(id)?:try{uploadReserved(id,parent,name,properties,file,mime)}catch(e:DriveServiceFailure){if(e.status==409)existingId(id)?:throw e else throw e}
            checkIdentity(found,id,parent,name,mime,properties)
        }
    }
    private fun uploadReserved(id:String,parent:String,name:String,properties:JSONObject,file:File,mime:String):JSONObject{
        val meta=JSONObject().put("id",id).put("name",name).put("parents",JSONArray().put(parent)).put("mimeType",mime).put("appProperties",properties)
        val init=connect(UPLOAD+"/files?uploadType=resumable&fields="+encode(FIELDS),"POST")
        val session:String
        try{
            val bytes=meta.toString().toByteArray(Charsets.UTF_8)
            init.doOutput=true;init.setRequestProperty("Content-Type","application/json; charset=UTF-8")
            init.setRequestProperty("X-Upload-Content-Type",mime);init.setRequestProperty("X-Upload-Content-Length",file.length().toString())
            init.setFixedLengthStreamingMode(bytes.size);init.outputStream.use{it.write(bytes)}
            requireSuccess(init)
            session=init.getHeaderField("Location")?:throw IOException("Drive upload session missing")
        }finally{init.disconnect()}
        val put=connect(session,"PUT")
        val result:JSONObject
        try{
            put.doOutput=true;put.setRequestProperty("Content-Type",mime);put.setFixedLengthStreamingMode(file.length())
            put.outputStream.use{o->file.inputStream().use{it.copyTo(o)}}
            result=response(put)
        }finally{put.disconnect()}
        check(result.getString("id")==id)
        return checkUploaded(id,file)
    }
    fun inspect(entry:SmartBackupEntry,password:String?):BackupArchive.Preview=safe{inspectOnce(entry,password)}
    private fun inspectOnce(entry:SmartBackupEntry,password:String?):BackupArchive.Preview{
        check(entry.cloud&&entry.ownerUid==account.uid)
        val meta=get(entry.id)
        check(!meta.optBoolean("trashed")&&meta.optString("size").toLongOrNull()?.let{it in 1..(610L*1024*1024)}==true)
        val tmp=File.createTempFile("ht-drive-", ".htb",c.cacheDir)
        val h=connect(API+"/files/"+encode(entry.id)+"?alt=media","GET")
        try{
            requireSuccess(h)
            h.inputStream.use{i->tmp.outputStream().use{o->SmartArchives.copyLimited(i,o)}}
            check(tmp.length()==meta.getString("size").toLong()&&md5(tmp)==meta.getString("md5Checksum"))
            val preview=SmartArchives.inspect(c,tmp,password)
            try{entry.hash?.let{check(SmartArchives.hash(preview.workspace)==it)};active();return preview}
            catch(e:Exception){preview.close();throw e}
        }finally{h.disconnect();tmp.delete()}
    }
    fun backup(w:Workspace,password:String,daily:Boolean):SmartBackupEntry{
        val root=ensureLayout()
        val parent=sub(root,"Backups",true)!!
        val hash=SmartArchives.hash(w)
        // Identical content on the same day reuses one archive, including manual retries.
        val stamp=LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd"))
        val generation=SmartStoragePrefs.backupGeneration(c)
        val name="HatchTracker-Backup-"+stamp+"-"+hash.take(24)+"-"+generation+".htb"
        val existing=one(list(q(parent)+" in parents and name = "+q(name)))
        if(existing!=null){
            val entry=SmartBackupEntry(existing.getString("id"),name,System.currentTimeMillis(),root.path+"/Backups",true,hash=hash,ownerUid=account.uid)
            val check=inspect(entry,password);check.close();return entry
        }
        val file=SmartArchives.create(c,w,password)
        try{
            val f=upload(parent,name,JSONObject().put("htKind","backup").put("htHash",hash),file)
            val entry=SmartBackupEntry(f.getString("id"),name,System.currentTimeMillis(),root.path+"/Backups",true,hash=hash,ownerUid=account.uid)
            inspect(entry,password).close()
            return entry
        }finally{file.delete()}
    }
    fun publish(w:Workspace,password:String,parentRevision:String?):Revision=publish(w,password,listOfNotNull(parentRevision))
    fun publish(w:Workspace,password:String,parents:List<String>):Revision{
        require(parents.size<=16&&parents.distinct().size==parents.size)
        val root=ensureLayout()
        val data=sub(root,"Data",true)!!
        val hash=SmartArchives.hash(w)
        val revision=DriveRecovery.revision(SmartStoragePrefs.deviceIdentity(c),hash,parents)
        val name="HatchTracker-Sync-"+revision+".htb"
        val meta=JSONObject().put("htKind","sync").put("htRev",revision).put("htHash",hash).put("htParent",parents.firstOrNull().orEmpty())
        parents.drop(1).forEachIndexed{i,parent->meta.put("htParent"+(i+2),parent)}
        val file=SmartArchives.create(c,w,password)
        try{
            val f=upload(data,name,meta,file)
            val entry=SmartBackupEntry(f.getString("id"),name,System.currentTimeMillis(),root.path+"/Data",true,revision,hash,account.uid)
            inspect(entry,password).close()
            return Revision(entry,parents)
        }finally{file.delete()}
    }
}
