package com.hatchtracker.app

import org.json.JSONObject
import java.io.IOException

internal enum class DriveFailureKind { CONFIGURATION, QUOTA, THROTTLED, FORBIDDEN, NOT_FOUND, NETWORK, OTHER }
internal class DriveServiceFailure(val kind:DriveFailureKind,val status:Int=0):IOException("Drive "+kind.name)
internal class LegacyStorageLink:IOException("Previous storage link")
internal class DriveAccountMismatch:IOException("Drive account mismatch")
internal object StorageReliability {
    fun classify(status:Int,reasons:Set<String>):DriveFailureKind {
        val normalized=reasons.map{it.lowercase(java.util.Locale.ROOT)}.toSet()
        return when{
            normalized.any{it in setOf("accessnotconfigured","service_disabled","api_disabled","access_not_configured","developererror")}->DriveFailureKind.CONFIGURATION
            normalized.any{it in setOf("storagequotaexceeded","activeitemcreationlimitexceeded","teamdrivefilelimitexceeded")}->DriveFailureKind.QUOTA
            status==429||normalized.any{it in setOf("ratelimitexceeded","userratelimitexceeded","dailylimitexceeded","quotaexceeded","sharingratelimitexceeded","rate_limit_exceeded")}->DriveFailureKind.THROTTLED
            status==403->DriveFailureKind.FORBIDDEN
            status==404->DriveFailureKind.NOT_FOUND
            status in 500..599||status==408->DriveFailureKind.NETWORK
            else->DriveFailureKind.OTHER
        }
    }
    fun error(status:Int,json:String):IOException {
        val reasons:Set<String> =runCatching{
            val e=JSONObject(json).getJSONObject("error")
            val result=mutableSetOf<String>()
            for(key in listOf("errors","details")){
                val entries=e.optJSONArray(key)?:continue
                for(i in 0 until entries.length())entries.optJSONObject(i)?.optString("reason")?.takeIf{it.isNotBlank()}?.let{result.add(it)}
            }
            result
        }.getOrDefault(emptySet())
        if(status==401||status==403&&reasons.any{it.equals("insufficientPermissions",true)||it.equals("ACCESS_TOKEN_SCOPE_INSUFFICIENT",true)})return DriveConsentRequired()
        return DriveServiceFailure(classify(status,reasons),status)
    }
    fun canWriteFolder(canList:Boolean,canAdd:Boolean,trashed:Boolean)=canList&&canAdd&&!trashed
}
