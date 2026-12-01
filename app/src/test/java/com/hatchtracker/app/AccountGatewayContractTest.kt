package com.hatchtracker.app
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
class AccountGatewayContractTest {
    @Test fun minimalPayload(){
        val body=JSONObject(AccountGatewayContract.body(2,true))
        assertEquals(setOf("versionCode","consent"),body.keys().asSequence().toSet())
        assertEquals(2,body.getInt("versionCode"));assertTrue(body.getBoolean("consent"))
        assertFalse(JSONObject(AccountGatewayContract.body(2,false)).getBoolean("consent"))
        assertTrue(runCatching{AccountGatewayContract.body(0,true)}.isFailure)
    }
    @Test fun acceptsOnlyExplicitSuccess(){
        assertEquals(AccountGatewayResult.ACCEPTED,AccountGatewayContract.result(200,"{\"status\":\"registered\"}"))
        assertEquals(AccountGatewayResult.ACCEPTED,AccountGatewayContract.result(200,"{\"status\":\"already_registered\"}"))
        assertEquals(AccountGatewayResult.FRESH_CONSENT,AccountGatewayContract.result(409,"{\"status\":\"fresh_consent_required\"}"))
        assertEquals(AccountGatewayResult.DISABLED,AccountGatewayContract.result(503,"{\"status\":\"integration_disabled\"}"))
        assertEquals(AccountGatewayResult.REJECTED,AccountGatewayContract.result(401,"{\"status\":\"invalid_app_check\"}"))
        assertEquals(AccountGatewayResult.RETRY,AccountGatewayContract.result(429,"{}"))
        assertEquals(AccountGatewayResult.REJECTED,AccountGatewayContract.result(200,"{}"))
        assertEquals(AccountGatewayResult.REJECTED,AccountGatewayContract.result(302,"{}"))
    }
}
