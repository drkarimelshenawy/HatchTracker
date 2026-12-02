package com.hatchtracker.app
import org.junit.Test
import org.junit.Assert.*
class MaintenanceContractTest{
    private fun config(project:String="hatchtracker",expiry:Long=2000) = """{"schemaVersion":1,"projectId":"$project","platform":"android","revision":1,"expiresAt":$expiry,"maintenance":true,"flags":{}}"""
    @Test fun valid(){assertTrue(MaintenanceContract.parse(config(),1000).maintenance)}
    @Test(expected=IllegalArgumentException::class) fun foreign(){MaintenanceContract.parse(config("sona3"),1000)}
    @Test(expected=IllegalArgumentException::class) fun expired(){MaintenanceContract.parse(config(expiry=999),1000)}
}
