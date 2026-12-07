package com.hatchtracker.app

import org.json.JSONObject

internal enum class AccountGatewayResult(val state:String){
    ACCEPTED("accepted"), FRESH_SIGN_IN("fresh_sign_in_required"), DISABLED("disabled"), REJECTED("rejected"), RETRY("pending")
}
internal object AccountGatewayContract{
    const val ENDPOINT="https://appcore-poc.dr-karimelshenawy.workers.dev/api/v1/apps/hatchtracker/registered-account"
    fun body(version:Int):String{
        require(version in 1..2100000000)
        return JSONObject().put("versionCode",version).put("registrationAction", "app-account-sign-in").toString()
    }
    fun result(code:Int,body:String):AccountGatewayResult{
        val status=runCatching{JSONObject(body).optString("status")}.getOrDefault("")
        return when{
            code==200&&status in setOf("registered","already_registered")->AccountGatewayResult.ACCEPTED
            code==409&&status in setOf("fresh_consent_required","fresh_sign_in_required")->AccountGatewayResult.FRESH_SIGN_IN
            code==403||code==503&&status=="integration_disabled"->AccountGatewayResult.DISABLED
            code==408||code==429||code>=500->AccountGatewayResult.RETRY
            else->AccountGatewayResult.REJECTED
        }
    }
}

