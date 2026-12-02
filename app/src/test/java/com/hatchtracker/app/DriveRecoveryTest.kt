package com.hatchtracker.app
import org.junit.Assert.*
import org.junit.Test
class DriveRecoveryTest {
    @Test fun refreshesRejectedTokenOnce(){
        var calls=0;var renewals=0
        val result=DriveRecovery.execute({renewals++},{fail("Unexpected wait")}){if(calls++==0)throw DriveTokenExpired();42}
        assertEquals(42,result);assertEquals(2,calls);assertEquals(1,renewals)
    }
    @Test fun stopsAfterSecond401(){
        var calls=0;var renewals=0
        try{DriveRecovery.execute({renewals++},{}){calls++;throw DriveTokenExpired()};fail("Expected rejection")}
        catch(e:DriveAuthorizationFailure){assertEquals(401,e.status)}
        assertEquals(2,calls);assertEquals(1,renewals)
    }
    @Test fun boundedTemporaryRetry(){
        var calls=0;val waits=mutableListOf<Long>()
        try{DriveRecovery.execute({fail("Unexpected renewal")},{waits.add(it)}){calls++;throw DriveServiceFailure(DriveFailureKind.NETWORK,503)};fail("Expected failure")}
        catch(e:DriveServiceFailure){assertEquals(503,e.status)}
        assertEquals(3,calls);assertEquals(listOf(500L,1000L),waits)
    }
    @Test fun noRetryForConsentConfigurationOrConflict(){
        val failures=listOf(DriveConsentRequired(),DriveServiceFailure(DriveFailureKind.CONFIGURATION,403),SmartStorageConflict())
        failures.forEach{failure->var calls=0;try{DriveRecovery.execute({fail("Unexpected renewal")},{fail("Unexpected wait")}){calls++;throw failure};fail("Expected failure")}catch(e:Exception){assertSame(failure,e)};assertEquals(1,calls)}
    }
    @Test fun lostCreateResponseUsesSameReservationAndRecoversExistingObject(){
        var journal:String?=null
        var generated=0
        var creates=0
        var stored:String?=null
        fun attempt():String{
            val id=DriveRecovery.reserve({journal},{generated++;"drive-id"},{journal=it})
            return DriveRecovery.createOrRecover({stored},{
                creates++;stored=id
                throw java.net.SocketTimeoutException("lost response")
            })
        }
        assertEquals("drive-id",DriveRecovery.execute({fail("Unexpected renewal")},{}){attempt()})
        assertEquals(1,generated);assertEquals(1,creates)
        assertEquals("drive-id",attempt())
        assertEquals(1,creates)
    }
    @Test fun conflictAfterSuccessfulCreateReadsExistingById(){
        var reads=0;var creates=0
        val found=DriveRecovery.createOrRecover({if(reads++==0)null else "reserved-id"},{
            creates++;throw DriveServiceFailure(DriveFailureKind.OTHER,409)
        })
        assertEquals("reserved-id",found);assertEquals(1,creates);assertEquals(2,reads)
    }
    @Test fun reserveFailsBeforeMutationIfJournalCannotBeWritten(){
        var creates=0
        try{
            DriveRecovery.reserve({null},{"id"},{throw IllegalStateException("journal unavailable")})
            creates++;fail("Expected journal failure")
        }catch(e:IllegalStateException){assertEquals(0,creates)}
    }
    @Test fun stableKeysAndRevisionIdentity(){
        assertEquals(DriveRecovery.key("a","b"),DriveRecovery.key("a","b"))
        assertNotEquals(DriveRecovery.key("ab","c"),DriveRecovery.key("a","bc"))
        assertEquals(DriveRecovery.revision("device","hash",listOf("a","b")),DriveRecovery.revision("device","hash",listOf("b","a")))
        assertNotEquals(DriveRecovery.revision("device","hash",listOf("a")),DriveRecovery.revision("device","hash",listOf("b")))
        assertNotEquals(DriveRecovery.revision("device","hash",emptyList()),DriveRecovery.revision("other","hash",emptyList()))
    }
}
