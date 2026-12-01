package com.hatchtracker.app
import org.junit.Test
import org.junit.Assert.*
class MaintenanceContractTest{
    private fun config(project:String="hatchtracker",expiry:Long=2000) = """{"schemaVersion":1,"projectId":"$project","platform":"android","revision":1,"expiresAt":$expiry,"maintenance":true,"flags":{}}"""
    @Test fun valid(){assertTrue(MaintenanceContract.parse(config(),1000).maintenance)}
    @Test(expected=IllegalArgumentException::class) fun foreign(){MaintenanceContract.parse(config("sona3"),1000)}
    @Test fun historicExpiryDoesNotClearOwnerDecision(){val value=MaintenanceContract.parse(config(expiry=999),1000);assertTrue(value.maintenance);assertEquals(0L,value.expiresAt)}
    @Test fun permanentMarker(){assertTrue(MaintenanceContract.parse(config(expiry=0),1000).maintenance)}
    @Test(expected=IllegalArgumentException::class) fun negativeExpiry(){MaintenanceContract.parse(config(expiry=-1),1000)}
}
